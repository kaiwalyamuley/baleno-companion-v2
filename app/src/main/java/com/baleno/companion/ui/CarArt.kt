package com.baleno.companion.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.util.Fmt
import kotlinx.coroutines.delay
import kotlin.math.min

/** Baleno paint colours (approximations) for the illustration. */
val BalenoColors: List<Pair<String, Long>> = listOf(
    "Nexa Blue" to 0xFF1F4BA5,
    "Opulent Red" to 0xFF9E1B22,
    "Splendid Silver" to 0xFFB8BEC6,
    "Arctic White" to 0xFFE9ECEF,
    "Grandeur Grey" to 0xFF5A5F66,
    "Luxe Beige" to 0xFF9C8B74,
    "Bluish Black" to 0xFF1C2230,
)

/**
 * Original side-profile illustration of a modern premium hatchback (drawn in code, facing right).
 * Designed on a 400 × 160 grid and scaled to fit.
 */
@Composable
fun CarIllustration(
    bodyColor: Color,
    modifier: Modifier = Modifier,
    wheelAngle: () -> Float = { 0f },
    headlights: () -> Float = { 0.3f },
) {
    Canvas(modifier) {
        val s = min(size.width / 400f, size.height / 160f)
        val dx = (size.width - 400f * s) / 2f
        val dy = (size.height - 160f * s) / 2f
        translate(dx, dy) {
            scale(s, pivot = Offset.Zero) {
                drawCar(bodyColor, wheelAngle(), headlights())
            }
        }
    }
}

private fun DrawScope.drawCar(body: Color, wheelAngle: Float, lights: Float) {
    val frontWheel = Offset(306f, 120f)
    val rearWheel = Offset(98f, 120f)

    // Ground shadow
    drawOval(
        Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent), center = Offset(205f, 148f), radius = 185f),
        topLeft = Offset(22f, 140f),
        size = Size(366f, 16f),
    )

    // Headlight beam
    if (lights > 0.05f) {
        val beam = Path().apply {
            moveTo(372f, 89f); lineTo(400f, 70f); lineTo(400f, 120f); close()
        }
        drawPath(beam, Brush.horizontalGradient(listOf(Color(0xFFEAF4FF).copy(alpha = 0.35f * lights), Color.Transparent), startX = 372f, endX = 400f))
    }

    // Body
    val bodyPath = Path().apply {
        moveTo(30f, 118f)
        lineTo(24f, 104f)
        cubicTo(20f, 92f, 22f, 82f, 30f, 74f)
        cubicTo(40f, 62f, 58f, 52f, 84f, 47f)
        cubicTo(120f, 40f, 190f, 38f, 228f, 42f)
        cubicTo(248f, 44f, 262f, 52f, 284f, 68f)
        cubicTo(310f, 74f, 340f, 78f, 362f, 84f)
        cubicTo(374f, 88f, 380f, 96f, 381f, 104f)
        lineTo(380f, 114f)
        cubicTo(379f, 118f, 375f, 120f, 368f, 120f)
        lineTo(342f, 120f)
        arcTo(Rect(270f, 84f, 342f, 156f), 0f, -180f, false)
        lineTo(134f, 120f)
        arcTo(Rect(62f, 84f, 134f, 156f), 0f, -180f, false)
        lineTo(30f, 118f)
        close()
    }
    val light = lerp(body, Color.White, 0.38f)
    val dark = lerp(body, Color.Black, 0.6f)
    drawPath(bodyPath, Brush.verticalGradient(0f to light, 0.42f to body, 1f to dark, startY = 40f, endY = 124f))

    // Sill shadow and shoulder highlight
    drawRect(Color.Black.copy(alpha = 0.35f), topLeft = Offset(134f, 111f), size = Size(136f, 8f))
    val shoulder = Path().apply { moveTo(40f, 93f); cubicTo(140f, 88f, 260f, 87f, 368f, 90f) }
    drawPath(shoulder, Color.White.copy(alpha = 0.32f), style = Stroke(1.6f))

    // Glasshouse
    val glass = Path().apply {
        moveTo(58f, 76f)
        cubicTo(66f, 63f, 80f, 56f, 100f, 52f)
        cubicTo(134f, 47f, 190f, 46f, 224f, 49f)
        cubicTo(240f, 51f, 254f, 59f, 272f, 74f)
        lineTo(272f, 76f)
        close()
    }
    drawPath(glass, Brush.verticalGradient(listOf(Color(0xFF2C3746), Color(0xFF0A0E14)), startY = 48f, endY = 76f))
    val glare = Path().apply { moveTo(124f, 50f); lineTo(152f, 49f); lineTo(132f, 76f); lineTo(104f, 76f); close() }
    drawPath(glare, Color.White.copy(alpha = 0.07f))
    // Blacked-out pillars ("floating roof")
    drawRect(Color(0xFF07090C), topLeft = Offset(170f, 47f), size = Size(8f, 30f))
    drawRect(Color(0xFF07090C), topLeft = Offset(96f, 52f), size = Size(7f, 25f))
    // Roof highlight and chrome beltline
    val roof = Path().apply { moveTo(90f, 47f); cubicTo(130f, 41f, 190f, 40f, 226f, 43f) }
    drawPath(roof, Color.White.copy(alpha = 0.45f), style = Stroke(1.3f))
    drawLine(Color(0xFFD7DCE2).copy(alpha = 0.75f), Offset(58f, 77f), Offset(272f, 76f), strokeWidth = 1.4f)

    // Door shut lines and handles
    val seam = Color.Black.copy(alpha = 0.38f)
    drawLine(seam, Offset(176f, 78f), Offset(178f, 118f), strokeWidth = 1.2f)
    drawLine(seam, Offset(266f, 78f), Offset(268f, 112f), strokeWidth = 1.2f)
    drawLine(seam, Offset(108f, 79f), Offset(112f, 110f), strokeWidth = 1.2f)
    val handle = Color(0xFFE2E6EB).copy(alpha = 0.8f)
    drawRoundRect(handle, topLeft = Offset(146f, 86f), size = Size(16f, 3.5f), cornerRadius = CornerRadius(2f))
    drawRoundRect(handle, topLeft = Offset(236f, 85f), size = Size(16f, 3.5f), cornerRadius = CornerRadius(2f))

    // Mirror
    val mirror = Path().apply { moveTo(262f, 69f); lineTo(277f, 66f); lineTo(282f, 72f); lineTo(266f, 75f); close() }
    drawPath(mirror, dark)

    // Front bumper intake
    drawRoundRect(Color(0xFF0A0D11), topLeft = Offset(352f, 104f), size = Size(26f, 8f), cornerRadius = CornerRadius(3f))

    // Headlamp with LED signature
    val lamp = Path().apply {
        moveTo(334f, 80f)
        cubicTo(350f, 82f, 366f, 85f, 374f, 89f)
        lineTo(376f, 94f)
        cubicTo(364f, 95f, 348f, 93f, 338f, 88f)
        close()
    }
    drawPath(lamp, Color(0xFFD6E2EF))
    drawLine(Color(0xFFBFF3FF), Offset(338f, 82f), Offset(372f, 89f), strokeWidth = 2f, cap = StrokeCap.Round)
    drawCircle(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f * lights), Color.Transparent), center = Offset(370f, 90f), radius = 36f),
        radius = 36f, center = Offset(370f, 90f),
    )

    // Tail lamp
    val tail = Path().apply { moveTo(22f, 84f); lineTo(34f, 78f); lineTo(37f, 90f); lineTo(25f, 96f); close() }
    drawPath(tail, Color(0xFFC0121E))
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFFFF2A3A).copy(alpha = 0.3f + 0.4f * lights), Color.Transparent), center = Offset(28f, 88f), radius = 26f),
        radius = 26f, center = Offset(28f, 88f),
    )

    // Wheel arches and wheels
    for (c in listOf(rearWheel, frontWheel)) {
        clipRect(bottom = 120f) { drawCircle(Color(0xFF040506), 34f, c) }
        drawWheel(c, wheelAngle)
    }
}

private fun DrawScope.drawWheel(c: Offset, angle: Float) {
    drawCircle(Color(0xFF0B0C0E), 28f, c)                                   // tyre
    drawCircle(Color(0xFF22262B), 24.5f, c, style = Stroke(2f))             // sidewall
    drawCircle(Color(0xFF1B1F24), 19f, c)                                   // rim well
    rotate(angle, pivot = c) {
        for (i in 0 until 5) {
            rotate(i * 72f, pivot = c) {
                drawLine(Color(0xFFD9DEE4), c, Offset(c.x, c.y - 17.5f), strokeWidth = 6f, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.7f), Offset(c.x - 1.4f, c.y - 5f), Offset(c.x - 1.4f, c.y - 16f), strokeWidth = 1.3f)
            }
        }
    }
    drawCircle(Color(0xFFC8CED6), 18.5f, c, style = Stroke(2.4f))           // rim lip
    drawCircle(Color(0xFF2B3036), 5f, c)
    drawCircle(Color(0xFFCFD5DC), 2.2f, c)
}

/** Compact "Good evening" strip: greeting + name on the left, your car on a moving road on the right. */
@Composable
fun CarHero(
    speedKmh: Double,
    greeting: String,
    odoKm: Double,
    photo: ImageBitmap?,
    bodyColor: Color,
    night: Boolean,
    modifier: Modifier = Modifier,
) {
    val speed by rememberUpdatedState(speedKmh.toFloat())
    var wheel by remember { mutableFloatStateOf(0f) }
    var road by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            if (speed < 0.5f) {
                last = 0L
                delay(200)
                continue
            }
            withFrameNanos { t ->
                if (last != 0L) {
                    val dt = (t - last) / 1e9f
                    wheel = (wheel + speed * 45f * dt) % 360f
                    road = (road + speed * 0.008f * dt) % 1f
                }
                last = t
            }
        }
    }
    val idle = rememberInfiniteTransition(label = "idle")
    val bob by idle.animateFloat(-1.5f, 1.5f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Reverse), label = "bob")
    val lights by animateFloatAsState(if (night) 1f else 0.25f, tween(1500), label = "lights")
    val palette = LocalPalette.current

    Panel(modifier, padding = 0.dp) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.62f).align(Alignment.CenterEnd)) {
                if (photo != null) {
                    // Your photo on the moving road: the photo's own wheels spin and the edges
                    // fade into the board so the photo's background blends in.
                    Canvas(
                        Modifier.fillMaxSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    ) {
                        drawRoad(road, speed, palette.dark)
                        drawPhotoCar(photo, wheel, if (speed >= 0.5f) bob.dp.toPx() * 0.6f else 0f)
                        // Soft vignette mask (left/right/top fade).
                        drawRect(
                            Brush.horizontalGradient(0f to Color.Transparent, 0.14f to Color.Black, 0.88f to Color.Black, 1f to Color.Transparent),
                            blendMode = BlendMode.DstIn,
                        )
                        drawRect(
                            Brush.verticalGradient(0f to Color.Transparent, 0.18f to Color.Black, 1f to Color.Black),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                } else {
                    Canvas(Modifier.fillMaxSize()) { drawRoad(road, speed, palette.dark) }
                    CarIllustration(
                        bodyColor,
                        Modifier
                            .fillMaxWidth(0.96f)
                            .fillMaxHeight(0.8f)
                            .align(Alignment.BottomCenter)
                            .graphicsLayer { translationY = bob.dp.toPx() },
                        wheelAngle = { wheel },
                        headlights = { lights },
                    )
                }
            }
            Column(Modifier.align(Alignment.CenterStart).padding(start = 18.dp)) {
                Text(greeting.uppercase(), style = MaterialTheme.typography.labelMedium, color = Muted, letterSpacing = 2.sp)
                Text("BALENO", fontFamily = Orbitron, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 6.sp, color = palette.text)
                Text(Fmt.kmValue(odoKm), style = MaterialTheme.typography.labelLarge, color = Muted)
            }
        }
    }
}

/**
 * Wheel centres and radius as fractions of the photo, for a side-profile shot facing right
 * (matches the standard Baleno press-style side view; most side photos are close to this).
 */
private val PHOTO_WHEELS = listOf(Offset(0.208f, 0.777f), Offset(0.787f, 0.777f))
private const val PHOTO_WHEEL_R = 0.071f

/** Draws the photo sitting on the road, then re-draws each wheel disc rotated by [wheelAngle]. */
private fun DrawScope.drawPhotoCar(photo: ImageBitmap, wheelAngle: Float, lift: Float) {
    val iw = photo.width.toFloat()
    val ih = photo.height.toFloat()
    val s = min(size.width * 0.98f / iw, size.height * 0.98f / ih)
    val dw = iw * s
    val dh = ih * s
    val left = (size.width - dw) / 2f
    val top = size.height - dh + lift
    val dstOffset = IntOffset(left.roundToInt(), top.roundToInt())
    val dstSize = IntSize(dw.roundToInt(), dh.roundToInt())
    drawImage(photo, dstOffset = dstOffset, dstSize = dstSize, filterQuality = FilterQuality.Medium)
    if (wheelAngle == 0f) return
    val r = PHOTO_WHEEL_R * dw
    for (w in PHOTO_WHEELS) {
        val c = Offset(dstOffset.x + w.x * dw, dstOffset.y + w.y * dh)
        val disc = Path().apply { addOval(Rect(c, r)) }
        clipPath(disc) {
            rotate(wheelAngle, pivot = c) {
                drawImage(photo, dstOffset = dstOffset, dstSize = dstSize, filterQuality = FilterQuality.Medium)
            }
        }
    }
}

private fun DrawScope.drawRoad(offset: Float, speed: Float, dark: Boolean) {
    val ink = if (dark) Color.White else Color(0xFF0F1620)
    val y = size.height * 0.9f
    drawRect(
        Brush.verticalGradient(listOf(Color.Transparent, ink.copy(alpha = 0.08f)), startY = y - 30f, endY = size.height),
        topLeft = Offset(0f, y - 30f),
        size = Size(size.width, size.height - y + 30f),
    )
    drawLine(
        Brush.horizontalGradient(listOf(Color.Transparent, ink.copy(alpha = 0.35f), Color.Transparent)),
        Offset(0f, y - 4f), Offset(size.width, y - 4f), strokeWidth = 1.5f,
    )
    val period = size.width / 4f
    val dashW = period * 0.45f
    val shift = offset * period * 5f % period
    for (i in -1..5) {
        val x0 = i * period - shift
        drawLine(ink.copy(alpha = 0.3f), Offset(x0, y + 5f), Offset(x0 + dashW, y + 5f), strokeWidth = 3f, cap = StrokeCap.Round)
    }
    if (speed > 15f) {
        val a = ((speed - 15f) / 60f).coerceIn(0f, 0.45f)
        val len = size.width * 0.25f
        for (k in 0 until 5) {
            val f = ((k * 0.37f - offset * 6f) % 1f + 1f) % 1f
            val sx = f * (size.width + len) - len
            val sy = size.height * (0.3f + k * 0.1f)
            drawLine(
                Brush.horizontalGradient(listOf(ink.copy(alpha = a), Color.Transparent), startX = sx, endX = sx + len),
                Offset(sx, sy), Offset(sx + len, sy), strokeWidth = 1.5f,
            )
        }
    }
}
