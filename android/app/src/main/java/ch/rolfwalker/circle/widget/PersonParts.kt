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
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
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

/** Where somebody is heading, in the accent colour of trips. */
@Composable
fun TripChip(text: String, modifier: GlanceModifier = GlanceModifier) {
    Box(
        modifier.fillMaxWidth().cornerRadius(14.dp).background(GlanceTheme.colors.tertiaryContainer)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text,
            maxLines = 1,
            style = TextStyle(color = GlanceTheme.colors.onTertiaryContainer, fontSize = 12.sp, fontWeight = FontWeight.Medium),
        )
    }
}

/** "→ Zuhause · 23:07": short enough for a list row, which has less room than the card in the app. */
fun tripShort(trip: ch.rolfwalker.circle.core.Trip): String =
    "→ ${trip.to} · " + ch.rolfwalker.circle.core.Format.time(ch.rolfwalker.circle.core.Format.parse(trip.eta))

/** A trip as one quiet line of a list. */
@Composable
fun TripLine(text: String, size: Int = 12) {
    Text(
        text,
        maxLines = 1,
        style = TextStyle(color = GlanceTheme.colors.tertiary, fontSize = size.sp, fontWeight = FontWeight.Medium),
    )
}

@Composable
fun Line(text: String, size: Int = 12, strong: Boolean = false, quiet: Boolean = false, modifier: GlanceModifier = GlanceModifier, maxLines: Int = 1) {
    Text(
        text,
        modifier = modifier,
        maxLines = maxLines,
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
