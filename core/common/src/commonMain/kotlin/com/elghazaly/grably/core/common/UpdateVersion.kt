package com.elghazaly.grably.core.common

/**
 * Version comparison for the in-app updater (Seal-style, GitHub Releases).
 * Tags look like `v1.4.0`, `1.4.0-beta.2`, `v2.0.0-rc1`. A pre-release of the
 * same base version is older than the final release; between pre-releases the
 * numeric suffix decides when both have one.
 */
object UpdateVersion {
    /** Parsed version: numeric parts + pre-release label (null = final). */
    data class Parsed(val parts: List<Int>, val pre: String?) : Comparable<Parsed> {
        override fun compareTo(other: Parsed): Int {
            val n = maxOf(parts.size, other.parts.size)
            for (i in 0 until n) {
                val a = parts.getOrElse(i) { 0 }
                val b = other.parts.getOrElse(i) { 0 }
                if (a != b) return a.compareTo(b)
            }
            // Same base: final > pre-release.
            if (pre == null && other.pre == null) return 0
            if (pre == null) return 1
            if (other.pre == null) return -1
            return comparePre(pre, other.pre)
        }
    }

    private fun comparePre(a: String, b: String): Int {
        val aParts = a.split('.', '-').filter { it.isNotEmpty() }
        val bParts = b.split('.', '-').filter { it.isNotEmpty() }
        val n = maxOf(aParts.size, bParts.size)
        for (i in 0 until n) {
            val x = aParts.getOrNull(i) ?: return -1
            val y = bParts.getOrNull(i) ?: return 1
            val xn = x.toIntOrNull()
            val yn = y.toIntOrNull()
            val c = if (xn != null && yn != null) xn.compareTo(yn) else x.compareTo(y)
            if (c != 0) return c
        }
        return 0
    }

    fun parse(raw: String?): Parsed? {
        val s = raw?.trim()?.removePrefix("v")?.removePrefix("V") ?: return null
        if (s.isEmpty()) return null
        val base = s.substringBefore('-').substringBefore('+')
        val pre = s.substringAfter('-', "").substringBefore('+').ifEmpty { null }
        val parts = base.split('.').map { it.toIntOrNull() ?: return null }
        if (parts.isEmpty()) return null
        return Parsed(parts, pre)
    }

    /** True when [candidate] (a release tag) is strictly newer than [current]. */
    fun isNewer(candidate: String?, current: String): Boolean {
        val c = parse(candidate) ?: return false
        val cur = parse(current) ?: return false
        return c > cur
    }

    /** Display form of a tag: `v1.4.0-beta` -> `1.4.0-beta`. */
    fun display(raw: String): String = raw.trim().removePrefix("v").removePrefix("V")
}
