// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home.sections

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.ui.components.SkipiIcon
import app.skipi.ui.home.SkipiCountryFlagImage
import app.skipi.ui.home.rememberCountryFlagBitmap
import app.skipi.ui.theme.SkipiTheme
import org.jetbrains.compose.resources.decodeToImageBitmap

/** A section's icon: the provider's picture, a flag, a service logo, an app symbol, an emoji or the default folder. */
@Composable
internal fun SectionIcon(icon: String, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    val kind = remember(icon) { sectionIconKind(icon) }
    val box = modifier.size(size)
    when (kind) {
        is SectionIconKind.Picture -> {
            val bitmap = remember(icon) { runCatching { kind.bytes.decodeToImageBitmap() }.getOrNull() }
            if (bitmap != null) SectionPicture(bitmap, box) else GeneralIcon(Icons.Rounded.Folder, box)
        }
        is SectionIconKind.Flag -> {
            val bitmap = rememberCountryFlagBitmap(flagEmojiOf(kind.countryCode))
            if (bitmap != null) {
                SkipiCountryFlagImage(bitmap, box.clip(CircleShape))
            } else {
                GeneralIcon(Icons.Rounded.Public, box)
            }
        }
        is SectionIconKind.Brand -> {
            val brand = SectionBrandIcons.getValue(kind.name)
            val vector = remember(kind.name) { brand.toImageVector() }
            val brandColor = Color(brand.argb)
            // A near-black logo (X, Apple, GitHub) would vanish on a dark background: it takes the text colour.
            val tint = if (brandColor.luminance() < 0.08f) SkipiTheme.colors.onSurface else brandColor
            // A logo keeps its brand colour, so it is drawn as an image rather than a themed icon.
            Image(vector, contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = box)
        }
        is SectionIconKind.General -> GeneralIcon(generalIcon(kind.name), box)
        is SectionIconKind.Emoji -> Box(box, contentAlignment = Alignment.Center) {
            Text(text = kind.text, fontSize = (size.value * 0.8f).sp, maxLines = 1)
        }
        SectionIconKind.Default -> GeneralIcon(Icons.Rounded.Folder, box)
    }
}

@Composable
private fun SectionPicture(bitmap: ImageBitmap, modifier: Modifier) {
    Image(bitmap = bitmap, contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier)
}

@Composable
private fun GeneralIcon(vector: ImageVector, modifier: Modifier) {
    SkipiIcon(vector, contentDescription = null, tint = SkipiTheme.colors.onSurfaceVariant, modifier = modifier)
}

internal fun generalIcon(name: String): ImageVector = when (name) {
    "servers" -> Icons.Rounded.Dns
    "bank" -> Icons.Rounded.AccountBalance
    "games" -> Icons.Rounded.SportsEsports
    "torrent" -> Icons.Rounded.Download
    "movie" -> Icons.Rounded.Movie
    "music" -> Icons.Rounded.MusicNote
    "chat" -> Icons.AutoMirrored.Rounded.Chat
    "shield" -> Icons.Rounded.Shield
    "speed" -> Icons.Rounded.Speed
    "globe" -> Icons.Rounded.Public
    "star" -> Icons.Rounded.Star
    "home" -> Icons.Rounded.Home
    "work" -> Icons.Rounded.Work
    "school" -> Icons.Rounded.School
    "shopping" -> Icons.Rounded.ShoppingCart
    "news" -> Icons.Rounded.Newspaper
    "cloud" -> Icons.Rounded.Cloud
    "lock" -> Icons.Rounded.Lock
    "phone" -> Icons.Rounded.PhoneAndroid
    "ai" -> Icons.Rounded.AutoAwesome
    "video" -> Icons.Rounded.SmartDisplay
    "block" -> Icons.Rounded.Block
    "bolt" -> Icons.Rounded.Bolt
    "favorite" -> Icons.Rounded.Favorite
    else -> Icons.Rounded.Folder
}

private fun SectionBrandIcon.toImageVector(): ImageVector =
    ImageVector.Builder(name = title, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(pathData = addPathNodes(pathData), fill = SolidColor(Color.Black))
        .build()

private fun flagEmojiOf(countryCode: String): String = buildString {
    countryCode.uppercase().forEach { letter ->
        val codePoint = 0x1F1E6 + (letter - 'A')
        val offset = codePoint - 0x10000
        append(Char(0xD800 + (offset shr 10)))
        append(Char(0xDC00 + (offset and 0x3FF)))
    }
}
