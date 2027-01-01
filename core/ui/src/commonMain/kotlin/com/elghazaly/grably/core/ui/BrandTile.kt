package com.elghazaly.grably.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.elghazaly.grably.core.designsystem.icon.BrandIcons

class BrandSpec(val icon: ImageVector?, val background: Color, val tint: Color = Color.White)

/** Brand mark + colours for a site, looked up by name or URL. */
fun brandFor(nameOrUrl: String): BrandSpec? {
    val k = nameOrUrl.lowercase()
    return when {
        "youtube" in k || "youtu.be" in k -> BrandSpec(BrandIcons.YouTube, Color(0xFFFF0033))
        "instagram" in k -> BrandSpec(BrandIcons.Instagram, Color(0xFFD62976))
        "facebook" in k || "fb.watch" in k -> BrandSpec(BrandIcons.Facebook, Color(0xFF0866FF))
        "tiktok" in k -> BrandSpec(BrandIcons.TikTok, Color(0xFF111111))
        "twitter" in k || k == "x" || "x.com" in k || k.startsWith("twitter/x") -> BrandSpec(BrandIcons.X, Color(0xFF0F0F0F))
        "whatsapp" in k || "status" in k -> BrandSpec(BrandIcons.WhatsApp, Color(0xFF25D366))
        "dailymotion" in k -> BrandSpec(BrandIcons.Dailymotion, Color(0xFF0A0A0A))
        "vimeo" in k -> BrandSpec(BrandIcons.Vimeo, Color(0xFF17D5FF))
        // Bilibili's blue with its initial (no mark of its own here).
        "bilibili" in k || "b23.tv" in k -> BrandSpec(null, Color(0xFF00A1D6))
        "soundcloud" in k -> BrandSpec(BrandIcons.SoundCloud, Color(0xFFFF5500))
        "telegram" in k || "t.me" in k -> BrandSpec(BrandIcons.Telegram, Color(0xFF24A1DE))
        "github" in k -> BrandSpec(BrandIcons.GitHub, Color(0xFF181717))
        "google" in k -> BrandSpec(BrandIcons.Google, Color(0xFF4285F4))
        "website" in k -> BrandSpec(
            com.elghazaly.grably.core.designsystem.icon.GrablyIcons.Public,
            Color(0xFF6366F1),
        )
        else -> null
    }
}

/** Flat rounded tile: one solid brand colour with the site's real logo. */
@Composable
fun BrandTile(nameOrUrl: String, modifier: Modifier = Modifier, size: Dp = 52.dp, label: String = nameOrUrl) {
    val spec = brandFor(nameOrUrl)
    val shape = RoundedCornerShape(size * 0.30f)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(spec?.background ?: MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (spec?.icon != null) {
            Icon(spec.icon, null, tint = spec.tint, modifier = Modifier.size(size * 0.5f))
        } else {
            Text(
                label.trim().take(1).uppercase(),
                color = spec?.tint ?: MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}
