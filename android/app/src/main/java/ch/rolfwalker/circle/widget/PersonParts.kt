package ch.rolfwalker.circle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.layout.ContentScale
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import ch.rolfwalker.circle.core.Freshness
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.PersonLines
import ch.rolfwalker.circle.ui.Brand
import ch.rolfwalker.circle.ui.personMarker

/** The person large, with a ring saying how current the position is. */
@Composable
fun WidgetAvatar(context: Context, member: Member, lines: PersonLines, size: Dp) {
    val ring = when (lines.freshness) {
        Freshness.LIVE -> Brand.good
        Freshness.DELAYED -> Brand.amber
        else -> androidx.compose.ui.graphics.Color(0xFF9AA8A2)
    }.toArgb()
    val bitmap = remember(member, ring, size) { personMarker(context, member, size.value.toInt(), ring) }
    Image(ImageProvider(bitmap), contentDescription = member.name, modifier = GlanceModifier.size(size))
}

/** The map behind a person, or nothing. [version] changes when new pictures have been rendered. */
@Composable
fun PersonBackground(context: Context, id: Int, version: Long, modifier: GlanceModifier) {
    val map = remember(id, version) { PersonMaps.read(context, id) } ?: return
    Image(ImageProvider(map), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}

@Composable
fun Line(text: String, size: Int = 12, strong: Boolean = false, quiet: Boolean = false, modifier: GlanceModifier = GlanceModifier) {
    Text(
        text,
        modifier = modifier,
        maxLines = 1,
        style = TextStyle(
            color = if (quiet) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
            fontSize = size.sp,
            fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal,
        ),
    )
}

@Composable
fun StatusLine(text: String, freshness: Freshness?, size: Int = 12) {
    val color = when (freshness) {
        Freshness.LIVE -> GlanceTheme.colors.primary
        Freshness.DELAYED -> GlanceTheme.colors.tertiary
        else -> GlanceTheme.colors.onSurfaceVariant
    }
    Text(
        if (freshness == null) text else "● $text",
        maxLines = 1,
        style = TextStyle(color = color, fontSize = size.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
fun BatteryLine(text: String, low: Boolean, size: Int = 12) {
    Text(
        text,
        maxLines = 1,
        style = TextStyle(
            color = if (low) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant,
            fontSize = size.sp,
            fontWeight = FontWeight.Medium,
        ),
    )
}
