package app.exmusic.exilonium.ui.components

import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.Shader
import android.net.Uri
import android.os.Build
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.currentStateAsState
import app.exmusic.exilonium.utils.DisposableListener
import app.exmusic.exilonium.utils.thumbnail
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

private const val PALETTE_THUMBNAIL_SIZE = 200
private const val NOISE_SIZE = 64
private const val NOISE_ALPHA = 0.02f
// Same look as the Mac: a lighter blur and smaller blobs keep separate patches of strong colour
private val BLUR_RADIUS = 90.dp
private const val SCRIM_ALPHA = 0.3f

// How far tilting the phone slides the blobs, as a share of the canvas, at a full 90° tilt
private const val TILT_SHIFT = 0.12f

// A full cycle of the drift takes over half a minute, so at display rate consecutive frames differ
// by a fraction of a pixel - each one paying for a fullscreen blur. Snapping the drivers to steps
// this coarse is invisible under a 120dp blur and caps the redraws at roughly 36 per second, which
// is what makes the aurora affordable to keep animating behind the player's sheets.
private const val DRIFT_STEP = 0.002f
private const val ROTATION_STEP = 0.25f
private const val AURORA_DOWNSCALE = 8f

private val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Slowly drifting, heavily blurred blobs tinted with the dominant colors of the currently playing
 * artwork. Colors cross-fade whenever the artwork changes.
 *
 * Below API 31 [RenderEffect] is unavailable, so the blobs are drawn as soft radial gradients
 * instead of hard circles.
 */
@Composable
fun AuroraBackground(
    artworkUri: Uri?,
    fallbackColor: Color,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    scrimAlpha: Float = SCRIM_ALPHA
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    var artSwatches by remember { mutableStateOf<List<Int>>(emptyList()) }

    LaunchedEffect(artworkUri) {
        if (artworkUri == null) {
            artSwatches = emptyList()
            return@LaunchedEffect
        }

        val request = ImageRequest.Builder(context)
            .data(artworkUri.thumbnail(PALETTE_THUMBNAIL_SIZE))
            .size(PALETTE_THUMBNAIL_SIZE)
            .allowHardware(false)
            .scale(Scale.FILL)
            .build()

        val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image
        val bitmap = image?.asDrawable(resources)?.toBitmap()

        if (bitmap != null) artSwatches = withContext(Dispatchers.Default) { artworkSwatches(bitmap) }
    }

    // "Aurora from theme color": shades of the accent (or Custom colour) instead of the artwork's
    val theme = if (app.exmusic.exilonium.preferences.AppearancePreferences.auroraColors ==
        app.exmusic.exilonium.preferences.AuroraColors.Custom
    ) themeSwatches(Color(app.exmusic.exilonium.preferences.AppearancePreferences.auroraColor)) else null

    val swatches = theme ?: artSwatches
    val dominant = swatches.getOrNull(0) ?: fallbackColor.toArgb()
    val secondary = swatches.getOrNull(1) ?: dominant
    val tertiary = swatches.getOrNull(2) ?: secondary
    val quaternary = swatches.getOrNull(3) ?: tertiary
    val tilt = rememberTilt(enabled = animate && app.exmusic.exilonium.preferences.AppearancePreferences.auroraTilt)

    val color1 by animateColorAsState(
        targetValue = Color(dominant),
        animationSpec = tween(durationMillis = 1000),
        label = "color1"
    )
    val color2 by animateColorAsState(
        targetValue = Color(secondary),
        animationSpec = tween(durationMillis = 1000),
        label = "color2"
    )
    val color3 by animateColorAsState(
        targetValue = Color(tertiary),
        animationSpec = tween(durationMillis = 1000),
        label = "color3"
    )
    val color4 by animateColorAsState(
        targetValue = Color(quaternary),
        animationSpec = tween(durationMillis = 1000),
        label = "color4"
    )

    val transition = if (animate) rememberInfiniteTransition(label = "aurora") else null

    val move1 = transition?.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 28000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "move1"
    )?.stepped(DRIFT_STEP) ?: remember { mutableFloatStateOf(0.2f) }
    val move2 = transition?.animateFloat(
        initialValue = 0.1f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 35000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "move2"
    )?.stepped(DRIFT_STEP) ?: remember { mutableFloatStateOf(0.1f) }
    val move3 = transition?.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 42000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "move3"
    )?.stepped(DRIFT_STEP) ?: remember { mutableFloatStateOf(0.3f) }
    val rotation = transition?.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 40000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )?.stepped(ROTATION_STEP) ?: remember { mutableFloatStateOf(0f) }

    // Built once: the layer block reruns on every step of the rotation, and rebuilding the blur
    // there allocated a new RenderEffect each time
    val density = LocalDensity.current
    val blur = remember(density) {
        if (blurSupported) with(density) {
            RenderEffect
                .createBlurEffect(
                    (BLUR_RADIUS / AURORA_DOWNSCALE).toPx(),
                    (BLUR_RADIUS / AURORA_DOWNSCALE).toPx(),
                    Shader.TileMode.MIRROR
                )
                .asComposeRenderEffect()
        } else null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(fallbackColor)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize(1f / AURORA_DOWNSCALE)
                .align(Alignment.Center)
                .graphicsLayer {
                    renderEffect = blur
                    rotationZ = rotation.value
                    scaleX = AURORA_DOWNSCALE * 1.4f
                    scaleY = AURORA_DOWNSCALE * 1.4f
                    // Tilting the phone slides the whole glow; moving a finished layer doesn't redo the blur
                    translationX = tilt.x * size.width * AURORA_DOWNSCALE * TILT_SHIFT
                    translationY = tilt.y * size.height * AURORA_DOWNSCALE * TILT_SHIFT
                }
        ) {
            val width = size.width
            val height = size.height

            drawRect(color = color1.copy(alpha = 0.5f))

            drawBlob(
                color = color2,
                radius = width * 0.42f,
                center = Offset(x = width * move1.value, y = height * move2.value),
                alpha = 0.7f
            )
            drawBlob(
                color = color3,
                radius = width * 0.48f,
                center = Offset(x = width * (1 - move2.value), y = height * move3.value),
                alpha = 0.6f
            )
            drawBlob(
                color = color4,
                radius = width * 0.36f,
                center = Offset(x = width * move3.value, y = height * (1 - move1.value)),
                alpha = 0.7f
            )
            drawBlob(
                color = color1,
                radius = width * 0.5f,
                center = Offset(x = width * 0.2f, y = height * 0.8f),
                alpha = 0.6f
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(fallbackColor.copy(alpha = scrimAlpha))
        )

        // Dithers the blurred gradients, which would otherwise band on 8-bit displays
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(brush = rememberNoiseBrush(), alpha = NOISE_ALPHA)
        )
    }
}

/**
 * Rounds this to multiples of [step]. Kept as a [State] so it is read in the draw and layer phases:
 * the aurora then only redraws when a blob has moved far enough to see, not on every frame.
 */
@Composable
private fun State<Float>.stepped(step: Float): State<Float> {
    val source = this

    return remember(source, step) {
        derivedStateOf { (source.value / step).toInt() * step }
    }
}

@Composable
private fun rememberNoiseBrush(): Brush {
    val noise = remember {
        val random = Random(seed = 0)
        val pixels = IntArray(NOISE_SIZE * NOISE_SIZE) {
            val luminance = random.nextInt(from = 0, until = 256)
            (0xff shl 24) or (luminance shl 16) or (luminance shl 8) or luminance
        }

        Bitmap
            .createBitmap(pixels, NOISE_SIZE, NOISE_SIZE, Bitmap.Config.ARGB_8888)
            .asImageBitmap()
    }

    return remember(noise) {
        ShaderBrush(
            ImageShader(
                image = noise,
                tileModeX = TileMode.Repeated,
                tileModeY = TileMode.Repeated
            )
        )
    }
}

private fun DrawScope.drawBlob(
    color: Color,
    radius: Float,
    center: Offset,
    alpha: Float
) = if (blurSupported) drawCircle(
    color = color,
    radius = radius,
    center = center,
    alpha = alpha
) else drawCircle(
    brush = Brush.radialGradient(
        colors = listOf(color, color.copy(alpha = 0f)),
        center = center,
        radius = radius
    ),
    radius = radius,
    center = center,
    alpha = alpha
)

/** Four shades of [accent] for the theme-coloured aurora: itself, a deeper and a lighter one, and a neighbouring hue. */
private fun themeSwatches(accent: Color): List<Int> {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
    val (h, s, v) = Triple(hsv[0], hsv[1], hsv[2])
    return listOf(
        accent.toArgb(),
        android.graphics.Color.HSVToColor(floatArrayOf(h, (s * 1.1f).coerceAtMost(1f), v * 0.55f)),
        android.graphics.Color.HSVToColor(floatArrayOf((h + 25f) % 360f, s * 0.8f, (v * 1.1f).coerceAtMost(1f))),
        android.graphics.Color.HSVToColor(floatArrayOf((h + 335f) % 360f, s, v * 0.8f))
    )
}

/**
 * The artwork's most common colours, most common first, like the Mac: pixels are sorted into 64
 * rough colour boxes and the 4 fullest boxes' averages are kept. Stronger than Palette's swatches,
 * which blend similar colours into more muted ones.
 */
private fun artworkSwatches(bitmap: Bitmap): List<Int> {
    class Bucket(var count: Int = 0, var r: Long = 0, var g: Long = 0, var b: Long = 0)
    val buckets = HashMap<Int, Bucket>()
    val step = maxOf(1, minOf(bitmap.width, bitmap.height) / 64)
    for (y in 0 until bitmap.height step step) for (x in 0 until bitmap.width step step) {
        val rgb = bitmap.getPixel(x, y)
        val r = (rgb shr 16) and 0xff
        val g = (rgb shr 8) and 0xff
        val b = rgb and 0xff
        val bucket = buckets.getOrPut((r / 64) * 16 + (g / 64) * 4 + (b / 64)) { Bucket() }
        bucket.count++
        bucket.r += r
        bucket.g += g
        bucket.b += b
    }
    return buckets.values.sortedByDescending { it.count }.take(4).map {
        android.graphics.Color.rgb((it.r / it.count).toInt(), (it.g / it.count).toInt(), (it.b / it.count).toInt())
    }
}

/**
 * How far the phone is tilted, -1..1 on each axis, from the gravity sensor (the accelerometer on
 * phones without one), eased with a soft spring so the glow lags and settles like it has weight.
 * The sensor is only listened to while [enabled].
 */
@Composable
private fun rememberTilt(enabled: Boolean): Offset {
    val context = LocalContext.current
    var target by remember { mutableStateOf(Offset.Zero) }
    androidx.compose.runtime.DisposableEffect(enabled) {
        val manager = context.getSystemService(android.content.Context.SENSOR_SERVICE) as? android.hardware.SensorManager
        val sensor = manager?.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY)
            ?: manager?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
        val listener = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(event: android.hardware.SensorEvent) {
                val g = android.hardware.SensorManager.GRAVITY_EARTH
                // Rounded to 1% steps so tiny jitters don't redraw anything
                val x = (-event.values[0] / g).coerceIn(-1f, 1f)
                val y = ((event.values[1] / g) - 0.6f).coerceIn(-1f, 1f) // 0.6: a phone held at a normal angle
                val next = Offset((x * 100).toInt() / 100f, (y * 100).toInt() / 100f)
                if (next != target) target = next
            }

            override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) = Unit
        }
        if (enabled && sensor != null) manager?.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_UI)
        else target = Offset.Zero
        onDispose { manager?.unregisterListener(listener) }
    }
    val spec = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.7f, stiffness = 40f)
    val x by androidx.compose.animation.core.animateFloatAsState(target.x, spec, label = "tiltX")
    val y by androidx.compose.animation.core.animateFloatAsState(target.y, spec, label = "tiltY")
    return Offset(x, y)
}

/**
 * The moving aurora behind every page (home, library, search...), like the Mac: made from the
 * playing song's artwork, with a heavier wash so text stays easy to read. It stops moving while
 * the app isn't in the foreground.
 */
@Composable
fun PagesAuroraBackground(
    player: androidx.media3.common.Player?,
    fallbackColor: Color,
    modifier: Modifier = Modifier
) {
    var artworkUri by remember { mutableStateOf<Uri?>(null) }
    player.DisposableListener {
        object : androidx.media3.common.Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                artworkUri = mediaItem?.mediaMetadata?.artworkUri
            }

            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                artworkUri = mediaMetadata.artworkUri ?: artworkUri
            }
        }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateAsState()
    AuroraBackground(
        artworkUri = artworkUri,
        fallbackColor = fallbackColor,
        modifier = modifier,
        animate = state.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED),
        scrimAlpha = PAGES_SCRIM_ALPHA
    )
}

private const val PAGES_SCRIM_ALPHA = 0.6f
