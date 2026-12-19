package app.vertune.desktop.ui

import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.vertune.desktop.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO

/*
 * Dusk's "aurora" look, from the phone (ui/components/AuroraBackground.kt and ui/modifiers/Aurora.kt):
 * the player sits on slowly drifting, heavily blurred blobs in the album art's colours, and the
 * rest of the app gets two soft accent glows bleeding in from the corners.
 */

private val BLUR_RADIUS = 90.dp
private const val DOWNSCALE = 8f

/** The animated, blurred backdrop of the player and the full-screen lyrics. */
@Composable
fun AuroraBackground(artworkUrl: String?, fallbackColor: Color, modifier: Modifier = Modifier, animate: Boolean = true, scrim: Float = 0.3f) {
    var artSwatches by remember { mutableStateOf<List<Color>>(emptyList()) }
    val auroraColors by Settings.auroraColors.flow.collectAsState()
    val auroraColor by Settings.auroraColor.flow.collectAsState()
    val fromTheme = auroraColors == Settings.AuroraColors.Custom
    LaunchedEffect(artworkUrl, fromTheme) {
        artSwatches = if (artworkUrl == null || fromTheme) emptyList()
        else withContext(Dispatchers.IO) { runCatching { artworkSwatches(artworkUrl) }.getOrDefault(emptyList()) }
    }
    val accent = LocalPalette.current.accent
    val swatches = when {
        fromTheme -> themeSwatches(Color(auroraColor))
        artworkUrl == null -> themeSwatches(accent)
        else -> artSwatches
    }

    val anim = tween<Color>(durationMillis = 1000)
    val dominant = swatches.getOrNull(0) ?: fallbackColor
    val color1 by animateColorAsState(dominant, anim)
    val color2 by animateColorAsState(swatches.getOrNull(1) ?: dominant, anim)
    val color3 by animateColorAsState(swatches.getOrNull(2) ?: swatches.getOrNull(1) ?: dominant, anim)
    val color4 by animateColorAsState(swatches.getOrNull(3) ?: swatches.getOrNull(2) ?: dominant, anim)

    val transition = rememberInfiniteTransition()
    @Composable
    fun drift(from: Float, to: Float, ms: Int, repeat: RepeatMode = RepeatMode.Reverse): State<Float> =
        if (animate) transition.animateFloat(from, to, infiniteRepeatable(tween(ms, easing = LinearEasing), repeat))
        else remember { mutableStateOf(from) }
    val move1 = drift(0.2f, 0.8f, 28_000).stepped(0.002f)
    val move2 = drift(0.1f, 0.9f, 35_000).stepped(0.002f)
    val move3 = drift(0.3f, 0.7f, 42_000).stepped(0.002f)
    val rotation = drift(0f, 360f, 40_000, RepeatMode.Restart).stepped(0.25f)

    val density = LocalDensity.current
    val blur = remember(density) {
        with(density) { (BLUR_RADIUS / DOWNSCALE).toPx() }.let { BlurEffect(it, it, TileMode.Mirror) }
    }

    Box(modifier.fillMaxSize().clipToBounds().background(fallbackColor)) {
        Canvas(
            Modifier
                .fillMaxSize(1f / DOWNSCALE)
                .align(Alignment.Center)
                .graphicsLayer {
                    renderEffect = blur
                    rotationZ = rotation.value
                    scaleX = DOWNSCALE * 1.4f
                    scaleY = DOWNSCALE * 1.4f
                }
        ) {
            val w = size.width
            val h = size.height
            drawRect(color1.copy(alpha = 0.5f))
            drawCircle(color2, w * 0.42f, Offset(w * move1.value, h * move2.value), alpha = 0.7f)
            drawCircle(color3, w * 0.48f, Offset(w * (1 - move2.value), h * move3.value), alpha = 0.6f)
            drawCircle(color4, w * 0.36f, Offset(w * move3.value, h * (1 - move1.value)), alpha = 0.7f)
            drawCircle(color1, w * 0.5f, Offset(w * 0.2f, h * 0.8f), alpha = 0.6f)
        }
        Box(Modifier.fillMaxSize().background(fallbackColor.copy(alpha = scrim)))
    }
}

/** Rounds to multiples of [step], so the blur only redraws when a blob has moved far enough to see. */
@Composable
private fun State<Float>.stepped(step: Float): State<Float> {
    val source = this
    return remember(source, step) { derivedStateOf { (source.value / step).toInt() * step } }
}

/**
 * The app's background: [Palette.background0] with, while aurora is on, two soft accent glows
 * from the window's top-right and bottom-left corners (static: it sits behind every page). The glows
 * are placed by the window, not the element, so pages drawn over the main background line up with it.
 */
fun Modifier.auroraGlow(palette: Palette, enabled: Boolean, frame: Boolean = false) = composed {
    var origin by remember { mutableStateOf(Offset.Zero) }
    onGloballyPositioned {
        origin = it.positionInRoot()
        if (frame) {
            GlowFrame.origin = origin
            GlowFrame.size = it.size.toSize()
        }
    }.drawWithCache {
        // Glows are laid out over the main background's area (the "frame"), so a page drawn on top lines up with it.
        val area = if (GlowFrame.size == Size.Zero) size else GlowFrame.size
        val shift = origin - GlowFrame.origin
        val alpha = if (palette.isDark) 0.25f else 0.12f
        val radius = area.maxDimension * 0.85f
        val primaryCenter = Offset(area.width, 0f) - shift
        val secondaryCenter = Offset(0f, area.height) - shift
        val secondaryRadius = radius * 0.7f
        val primary = Brush.radialGradient(listOf(palette.accent.copy(alpha = alpha), Color.Transparent), primaryCenter, radius)
        val secondary = Brush.radialGradient(listOf(palette.accent.copy(alpha = alpha * 0.6f), Color.Transparent), secondaryCenter, secondaryRadius)
        onDrawBehind {
            drawRect(palette.background0)
            if (enabled) {
                // Rects, not circles: a circle centred off this element would paint outside its bounds.
                drawRect(primary)
                drawRect(secondary)
            }
        }
    }
}

private object GlowFrame {
    var origin by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(Size.Zero)
}

/** Whether the aurora look is on (Settings → Appearance), the phone's default being on. */
@Composable
fun auroraEnabled(): Boolean = Settings.aurora.flow.collectAsState().value

private val swatchCache = ConcurrentHashMap<String, List<Color>>()

/** The artwork's most common colours, most common first (like the phone's Palette swatches). */
private fun artworkSwatches(url: String): List<Color> = swatchCache.getOrPut(url) {
    val image = URI(url).toURL().openStream().use(ImageIO::read) ?: return emptyList()
    data class Bucket(var count: Int = 0, var r: Long = 0, var g: Long = 0, var b: Long = 0)
    val buckets = HashMap<Int, Bucket>()
    val step = maxOf(1, minOf(image.width, image.height) / 64)
    for (y in 0 until image.height step step) for (x in 0 until image.width step step) {
        val rgb = image.getRGB(x, y)
        val r = (rgb shr 16) and 0xff
        val g = (rgb shr 8) and 0xff
        val b = rgb and 0xff
        // 4 levels per channel: 64 colour boxes, close to what Palette's quantizer ends up with
        val key = (r / 64) * 16 + (g / 64) * 4 + (b / 64)
        val bucket = buckets.getOrPut(key) { Bucket() }
        bucket.count++
        bucket.r += r
        bucket.g += g
        bucket.b += b
    }
    buckets.values.sortedByDescending { it.count }.take(4).map {
        Color((it.r / it.count).toInt(), (it.g / it.count).toInt(), (it.b / it.count).toInt())
    }
}

/** Four shades of [accent] for the theme-coloured aurora: itself, a deeper and a lighter one, and a neighbouring hue. */
private fun themeSwatches(accent: Color): List<Color> {
    val hsb = java.awt.Color.RGBtoHSB((accent.red * 255).toInt(), (accent.green * 255).toInt(), (accent.blue * 255).toInt(), null)
    val h = hsb[0] * 360f
    val s = hsb[1]
    val v = hsb[2]
    return listOf(
        accent,
        Color.hsv(h, (s * 1.1f).coerceAtMost(1f), v * 0.55f),
        Color.hsv((h + 25f) % 360f, s * 0.8f, (v * 1.1f).coerceAtMost(1f)),
        Color.hsv((h + 335f) % 360f, s, v * 0.8f)
    )
}
