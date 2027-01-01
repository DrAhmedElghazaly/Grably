package com.elghazaly.grably.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.elghazaly.grably.BuildConfig
import com.elghazaly.grably.core.common.UpdateVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Seal-style in-app updater: check GitHub Releases on startup (throttled to
 * once a day), show the new version + release notes, download the APK with
 * progress, then hand it to Android's installer. Same signing key, so the
 * update installs over the old version and keeps downloads/settings.
 *
 * Safety: before the installer ever sees the file we verify its SHA-256
 * (when GitHub provides a digest), that its package is Grably's, that its
 * signing certificate matches the installed app, and that its versionCode is
 * higher. A tampered or wrong APK never reaches the installer.
 */
object Updater {
    private const val REPO = "DrAhmedElghazaly/Grably"
    private const val PREFS = "grably_updater"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_SKIPPED = "skipped_version"
    private const val THROTTLE_MS = 24L * 60 * 60 * 1000

    /**
     * Test-only endpoint override (E2E against a fake release): debug builds
     * only, accepted only for loopback URLs (adb reverse), never persisted,
     * and the downloaded APK still has to pass the checks above.
     */
    @Volatile var testApiUrl: String? = null
        set(value) {
            field = if (!BuildConfig.DEBUG) {
                null
            } else {
                value?.takeIf {
                    it.startsWith("http://127.0.0.1") || it.startsWith("http://localhost")
                }
            }
        }

    data class UpdateInfo(
        val version: String,
        val notes: String,
        val apkUrl: String,
        val sizeBytes: Long,
        val sha256: String?,
    )

    sealed interface CheckResult {
        data class Available(val info: UpdateInfo) : CheckResult
        data object UpToDate : CheckResult
        data object Skipped : CheckResult // throttled or user skipped this version
        data class Failed(val message: String) : CheckResult
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Startup check: throttled daily, silent on failure. Manual check passes [force]. */
    suspend fun check(context: Context, force: Boolean = false): CheckResult = withContext(Dispatchers.IO) {
        val p = prefs(context)
        val now = System.currentTimeMillis()
        if (!force &&
            testApiUrl == null &&
            now - p.getLong(KEY_LAST_CHECK, 0L) < THROTTLE_MS
        ) {
            return@withContext CheckResult.Skipped
        }
        try {
            val url = testApiUrl
                ?: "https://api.github.com/repos/$REPO/releases?per_page=10"
            val request = Request.Builder().url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Grably/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext CheckResult.Failed("HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                p.edit().putLong(KEY_LAST_CHECK, now).apply()
                val info = pickUpdate(body)
                    ?: return@withContext CheckResult.UpToDate
                if (!force && info.version == p.getString(KEY_SKIPPED, null)) {
                    return@withContext CheckResult.Skipped
                }
                CheckResult.Available(info)
            }
        } catch (e: Exception) {
            CheckResult.Failed(e.message ?: "network")
        }
    }

    fun skipVersion(context: Context, version: String) {
        prefs(context).edit().putString(KEY_SKIPPED, version).apply()
    }

    /** Newest release (pre-releases included during beta) newer than this build, with an APK asset. */
    private fun pickUpdate(json: String): UpdateInfo? {
        val releases = JSONArray(json)
        var best: UpdateInfo? = null
        var bestParsed: UpdateVersion.Parsed? = null
        for (i in 0 until releases.length()) {
            val rel = releases.optJSONObject(i) ?: continue
            if (rel.optBoolean("draft")) continue
            val tag = rel.optString("tag_name")
            if (!UpdateVersion.isNewer(tag, BuildConfig.VERSION_NAME)) continue
            val parsed = UpdateVersion.parse(tag) ?: continue
            if (bestParsed != null && parsed <= bestParsed) continue
            val assets = rel.optJSONArray("assets") ?: continue
            val asset = pickAsset(assets) ?: continue
            bestParsed = parsed
            best = UpdateInfo(
                version = UpdateVersion.display(tag),
                notes = rel.optString("body").trim(),
                apkUrl = asset.optString("browser_download_url"),
                sizeBytes = asset.optLong("size"),
                sha256 = asset.optString("digest")
                    .removePrefix("sha256:").takeIf { it.length == 64 },
            )
        }
        return best
    }

    /** Prefer the APK matching this device's ABI, then universal, then any APK. */
    private fun pickAsset(assets: JSONArray): org.json.JSONObject? {
        val apks = (0 until assets.length())
            .mapNotNull { assets.optJSONObject(it) }
            .filter { it.optString("name").endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) return null
        for (abi in Build.SUPPORTED_ABIS) {
            apks.firstOrNull { it.optString("name").contains(abi) }?.let { return it }
        }
        return apks.firstOrNull { it.optString("name").contains("universal", ignoreCase = true) }
            ?: apks.first()
    }

    /** Download the update APK to cache, reporting 0f..1f progress. Returns the verified file. */
    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "Grably_v${info.version}.apk")
        val part = File(dir, target.name + ".part")
        val request = Request.Builder().url(info.apkUrl)
            .header("User-Agent", "Grably/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            val body = resp.body ?: throw IllegalStateException("empty")
            val total = if (info.sizeBytes > 0) info.sizeBytes else body.contentLength()
            body.byteStream().use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        }
        if (info.sha256 != null && sha256(part) != info.sha256.lowercase()) {
            part.delete()
            throw IllegalStateException("checksum mismatch")
        }
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        verifyApk(context, target)
        target
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Package, signer and versionCode must all match/be newer than the installed app. */
    private fun verifyApk(context: Context, file: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw IllegalStateException("not an APK")
        if (archive.packageName != context.packageName) {
            throw IllegalStateException("wrong package")
        }
        val archiveCode = if (Build.VERSION.SDK_INT >= 28) {
            archive.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            archive.versionCode.toLong()
        }
        if (archiveCode <= BuildConfig.VERSION_CODE) {
            throw IllegalStateException("not newer")
        }
        val installed = pm.getPackageInfo(context.packageName, flags)
        if (signerHashes(archive) != signerHashes(installed)) {
            throw IllegalStateException("signer mismatch")
        }
    }

    private fun signerHashes(info: android.content.pm.PackageInfo): Set<String> {
        val certs: List<ByteArray> = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners?.map { it.toByteArray() } ?: emptyList()
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.map { it.toByteArray() }
                ?: emptyList()
        }
        return certs.map { cert ->
            MessageDigest.getInstance("SHA-256").digest(cert)
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    fun canInstall(context: Context): Boolean = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /** Open Grably's page in Android's install-permission settings (one toggle). */
    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /** Hand the verified APK to Android's installer; user confirms there. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
