package ch.rolfwalker.circle.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import ch.rolfwalker.circle.R
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.Member
import java.time.Instant

/** The avatars a person can choose from: key (stored on the server) to bundled picture. */
val avatars: Map<String, Int> = linkedMapOf(
    "f1" to R.drawable.avatar_f1, "m1" to R.drawable.avatar_m1, "f2" to R.drawable.avatar_f2,
    "m2" to R.drawable.avatar_m2, "f3" to R.drawable.avatar_f3, "m3" to R.drawable.avatar_m3,
    "f4" to R.drawable.avatar_f4, "m4" to R.drawable.avatar_m4, "f5" to R.drawable.avatar_f5,
    "m5" to R.drawable.avatar_m5, "f6" to R.drawable.avatar_f6, "m6" to R.drawable.avatar_m6,
)

data class PlaceKind(val label: String, val icon: Int)

val placeKinds: Map<String, PlaceKind> = linkedMapOf(
    "home" to PlaceKind("Zuhause", R.drawable.place_home),
    "work" to PlaceKind("Arbeit", R.drawable.place_work),
    "school" to PlaceKind("Schule", R.drawable.place_school),
    "sport" to PlaceKind("Sport", R.drawable.place_sport),
    "shop" to PlaceKind("Einkauf", R.drawable.place_shop),
    "family" to PlaceKind("Familie", R.drawable.place_family),
    "star" to PlaceKind("Sonstiges", R.drawable.place_star),
)

fun placeIcon(key: String): Int = placeKinds[key]?.icon ?: R.drawable.place_star

private val initialColors = listOf(Color(0xFF1F6F5C), Color(0xFF3559A8), Color(0xFF9C3D6B), Color(0xFF9A5518), Color(0xFF5E4B8B))

fun memberColor(id: Int): Color = initialColors[Math.floorMod(id, initialColors.size)]

/** Positions older than this are shown in grey. */
fun isStale(member: Member): Boolean =
    member.position?.let { Instant.now().epochSecond - Format.parse(it.time).epochSecond > 30 * 60 } ?: true

fun batteryColor(level: Int): Color = when {
    level <= 15 -> Brand.coral
    level <= 35 -> Brand.amber
    else -> Brand.good
}

private val grey = ColorMatrix().apply { setSaturation(0f) }

/** A person as a circle: the picture in the middle, the ring around it shows the battery. */
@Composable
fun PersonBadge(member: Member, size: Dp = 52.dp, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val stale = isStale(member)
    val battery = member.position?.battery
    val track = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier.size(size).drawBehind {
            val width = 3.dp.toPx()
            val arc = Size(this.size.width - width, this.size.height - width)
            val corner = Offset(width / 2, width / 2)
            drawArc(track, 0f, 360f, false, corner, arc, style = Stroke(width))
            if (battery != null && !stale) {
                drawArc(batteryColor(battery), -90f, battery * 3.6f, false, corner, arc, style = Stroke(width, cap = StrokeCap.Round))
            }
        }.padding(5.dp),
        contentAlignment = Alignment.Center,
    ) {
        val picture = avatars[member.avatar]
        val photo = androidx.compose.runtime.remember(member.id, member.avatar) {
            AvatarCache.bitmap(context, member)?.asImageBitmap()
        }
        if (photo != null) {
            Image(
                photo,
                contentDescription = null,
                modifier = Modifier.size(size - 10.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
                colorFilter = if (stale) ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }) else null,
            )
        } else if (picture != null) {
            Image(
                painterResource(picture),
                contentDescription = null,
                modifier = Modifier.size(size - 10.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
                colorFilter = if (stale) ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }) else null,
            )
        } else {
            Box(
                Modifier.size(size - 10.dp).background(if (stale) Color.Gray else memberColor(member.id), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(Format.initials(member.name), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value / 3.4f).sp)
            }
        }
    }
}

/**
 * The same badge as a bitmap, [diameter] in dp. The ring shows the battery, or is one full circle in
 * [ringColor] if given.
 */
fun personMarker(context: Context, member: Member, diameter: Int = 56, ringColor: Int? = null): Bitmap {
    val size = (diameter * context.resources.displayMetrics.density).toInt()
    // Everything is drawn for 56 dp and scales with the size.
    val density = size / 56f
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = size / 2f
    val stale = isStale(member)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(center, center, center, paint)

    val radius = center - 8 * density
    val picture = avatars[member.avatar]
    val source = AvatarCache.bitmap(context, member) ?: picture?.let { BitmapFactory.decodeResource(context.resources, it) }
    if (source != null) {
        val photo = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        photo.shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(2 * radius / source.width, 2 * radius / source.height)
                postTranslate(center - radius, center - radius)
            })
        }
        if (stale) photo.colorFilter = ColorMatrixColorFilter(grey)
        canvas.drawCircle(center, center, radius, photo)
    } else {
        paint.color = if (stale) android.graphics.Color.GRAY else memberColor(member.id).toArgb()
        canvas.drawCircle(center, center, radius, paint)
        paint.color = android.graphics.Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 17 * density
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(Format.initials(member.name), center, center - (paint.ascent() + paint.descent()) / 2, paint)
    }

    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4 * density
        strokeCap = Paint.Cap.ROUND
        color = 0xFFD5DEDB.toInt()
    }
    val inset = 4 * density
    val oval = RectF(inset, inset, size - inset, size - inset)
    canvas.drawArc(oval, 0f, 360f, false, ring)
    val battery = member.position?.battery
    if (ringColor != null) {
        ring.color = ringColor
        canvas.drawArc(oval, 0f, 360f, false, ring)
    } else if (battery != null && !stale) {
        ring.color = batteryColor(battery).toArgb()
        canvas.drawArc(oval, -90f, battery * 3.6f, false, ring)
    }
    return bitmap
}

/**
 * The badge with a pointed tail underneath: the tip (bottom centre) is the exact position, which the round badge
 * alone could not tell. The bitmap is taller than wide; draw it so that its bottom centre lies on the position.
 */
fun personPin(context: Context, member: Member, diameter: Int = 56): Bitmap {
    val badge = personMarker(context, member, diameter)
    val density = context.resources.displayMetrics.density
    val tail = (12 * density * diameter / 56f).toInt()
    val bitmap = Bitmap.createBitmap(badge.width, badge.height + tail, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val half = badge.width / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    val overlap = badge.height - 3 * density
    val path = android.graphics.Path().apply {
        moveTo(half - 9 * density, overlap)
        lineTo(half + 9 * density, overlap)
        lineTo(half, bitmap.height.toFloat())
        close()
    }
    canvas.drawPath(path, paint)
    canvas.drawBitmap(badge, 0f, 0f, null)
    return bitmap
}

fun placeMarker(context: Context, icon: String): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = (34 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
    paint.color = Brand.pine.toArgb()
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 2 * density, paint)
    val drawable = ContextCompat.getDrawable(context, placeIcon(icon))!!
    val pad = (8 * density).toInt()
    drawable.setBounds(pad, pad, size - pad, size - pad)
    drawable.draw(canvas)
    return bitmap
}
