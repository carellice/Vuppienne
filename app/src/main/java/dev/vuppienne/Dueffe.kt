package dev.vuppienne

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Colours of the Dueffe design system (DS.md in the dueffe-home repository): near black, ivory and one gold accent. */
object DF {
    val Bg = Color(0xFF050505)
    val BgElevated = Color(0xFF0B0A08)
    val Surface = Color(0xFF11100D)
    val SurfaceHigh = Color(0xFF1A1711)
    val SurfaceHigher = Color(0xFF242016)
    val Text = Color(0xFFFFFAF0)
    val Muted = Color(0xFFB8AA8D)
    val Line = Color(0x29FFDC80)
    val LineStrong = Color(0x57FFD84D)
    val Primary = Color(0xFFFFD84D)
    val PrimaryStrong = Color(0xFFFFB800)
    val Secondary = Color(0xFFFFF0AD)
    val OnPrimary = Color(0xFF161006)
    val Success = Color(0xFFA8F0B0)
    val Error = Color(0xFFFF9B85)

    val Gold = Brush.linearGradient(listOf(Primary, PrimaryStrong))
    val Card = Brush.verticalGradient(listOf(SurfaceHigh, Surface))
}

object Motion {
    val Reveal = CubicBezierEasing(.22f, .78f, .16f, 1f)
    val Letter = CubicBezierEasing(.16f, .86f, .24f, 1f)
}

@OptIn(ExperimentalTextApi::class)
private fun variable(id: Int, vararg weights: Int) = FontFamily(
    // before Android 8 variable fonts stay at their default weight: declare only that, so Compose draws the bold itself
    if (Build.VERSION.SDK_INT < 26) listOf(Font(id))
    else weights.map { Font(id, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

private val Display = variable(R.font.bricolage, 600, 700)
private val Body = variable(R.font.inter, 400, 500, 600)

private fun style(family: FontFamily, weight: Int, size: Int, line: Int, spacing: Float = 0f) =
    TextStyle(fontFamily = family, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.em)

private val typography = Typography(
    displaySmall = style(Display, 700, 30, 34, -0.02f),
    headlineSmall = style(Display, 700, 22, 26, -0.01f),
    titleLarge = style(Display, 600, 20, 24),
    titleMedium = style(Display, 600, 16, 20),
    titleSmall = style(Body, 600, 14, 18),
    bodyLarge = style(Body, 400, 16, 24),
    bodyMedium = style(Body, 400, 14, 20),
    bodySmall = style(Body, 400, 12, 16),
    labelLarge = style(Body, 600, 14, 18),
    labelMedium = style(Body, 600, 12, 16),
    labelSmall = style(Body, 500, 11, 14, 0.04f),
)

@Composable
fun DueffeTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = DF.Primary, onPrimary = DF.OnPrimary, background = DF.Bg, onBackground = DF.Text,
        surface = DF.Surface, onSurface = DF.Text, onSurfaceVariant = DF.Muted, outline = DF.LineStrong, error = DF.Error,
    ),
    typography = typography,
    content = content,
)

/** Cascading entrance: fades in, rises and grows a little, later for higher indexes. */
fun Modifier.reveal(index: Int): Modifier = composed {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 55L)
        p.animateTo(1f, tween(620, easing = Motion.Letter))
    }
    graphicsLayer {
        alpha = p.value
        translationY = (1f - p.value) * 42.dp.toPx()
        scaleX = 0.94f + 0.06f * p.value
        scaleY = scaleX
    }
}

private class Dust(val x: Float, val y: Float, val speed: Int, val r: Float)

private fun seed(i: Int): Float = (sin(i * 12.9898f) * 43758.547f).let { it - floor(it) }

/** Golden nebulae drifting behind everything, with rising dust; they brighten when a VPN is on. */
@Composable
fun Aurora(on: () -> Float) {
    val a by rememberInfiniteTransition(label = "aurora")
        .animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(32_000, easing = LinearEasing)), label = "a")
    // whole speeds: every grain is back at its start when the loop restarts
    val dust = remember { List(34) { i -> Dust(seed(i * 3 + 1), seed(i * 7 + 2), 1 + i % 2, 0.6f + seed(i * 5 + 4) * 1.8f) } }
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val glow = 0.5f + 0.7f * on()
        blob(Offset(w * (0.18f + 0.14f * cos(a)), h * (0.06f + 0.03f * sin(a * 2))), w * 0.95f, DF.PrimaryStrong.copy(alpha = 0.22f * glow))
        blob(Offset(w * (0.95f + 0.08f * sin(a)), h * (0.38f + 0.05f * cos(a))), w * 0.75f, DF.Primary.copy(alpha = 0.14f * glow))
        blob(Offset(w * (0.35f + 0.2f * sin(a + 1.3f)), h * (0.92f + 0.04f * sin(a * 3))), w * 1.05f, Color(0xFF8A5A00).copy(alpha = 0.12f * glow))
        val phase = a / (2 * PI).toFloat()
        dust.forEach { d ->
            val y = (d.y - phase * d.speed + 2f) % 1f
            val twinkle = 0.5f + 0.5f * sin(a * 6 * d.speed + d.x * 20)
            // fades at both ends, so a grain never pops in or out
            val edge = (minOf(y, 1f - y) * 8f).coerceAtMost(1f)
            drawCircle(
                DF.Secondary.copy(alpha = (0.08f + 0.28f * twinkle * (1f - y * 0.6f)) * edge),
                d.r * density, Offset(w * d.x + 14f * sin(a * 2 + d.y * 9), h * y),
            )
        }
    }
}

private fun DrawScope.blob(center: Offset, radius: Float, color: Color) =
    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
