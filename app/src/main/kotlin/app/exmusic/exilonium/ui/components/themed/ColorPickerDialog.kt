package app.exmusic.exilonium.ui.components.themed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.exmusic.core.ui.LocalAppearance
import app.exmusic.exilonium.utils.semiBold
import app.exmusic.exilonium.R

/** Ready-made highlight colours, Dusk purple first. */
private val PRESETS = listOf(
    0xFF8C52FF, 0xFF3E44CE, 0xFF2F9BFF, 0xFF00B8A9, 0xFF3CC46A,
    0xFFF5C518, 0xFFFF8A3D, 0xFFFF4D5E, 0xFFFF5FA2, 0xFFB8B8C8
).map { Color(it) }

/**
 * The Custom colour picker: presets, a saturation/brightness square with a hue bar, and a hex
 * field. The colour becomes the accent (buttons, switches, seek bar, lyrics glow) and tints the
 * backgrounds.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(
    initial: Color,
    onDismiss: () -> Unit,
    onDone: (Color) -> Unit,
    modifier: Modifier = Modifier
) = DefaultDialog(onDismiss = onDismiss, modifier = modifier, horizontalAlignment = Alignment.Start) {
    val (colorPalette, typography) = LocalAppearance.current
    val start = remember { initial.toHsv() }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    val color = Color.hsv(hue, sat, value)
    var hex by remember { mutableStateOf(color.toHex()) }
    fun set(c: Color) {
        val hsv = c.toHsv()
        hue = hsv[0]
        sat = hsv[1]
        value = hsv[2]
        hex = c.toHex()
    }
    fun pickSquare(o: Offset, width: Int, height: Int) {
        sat = (o.x / width).coerceIn(0f, 1f)
        value = 1f - (o.y / height).coerceIn(0f, 1f)
        hex = Color.hsv(hue, sat, value).toHex()
    }
    fun pickHue(x: Float, width: Int) {
        hue = (x / width).coerceIn(0f, 1f) * 360f
        hex = Color.hsv(hue, sat, value).toHex()
    }

    BasicText(
        text = stringResource(R.string.custom_color),
        style = typography.s.semiBold,
        modifier = Modifier.padding(vertical = 8.dp)
    )

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
    ) {
        PRESETS.forEach { preset ->
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(preset)
                    .let {
                        if (preset.toArgb() == color.toArgb()) it.border(2.dp, colorPalette.text, CircleShape)
                        else it
                    }
                    .clickable { set(preset) }
            )
        }
    }

    // Saturation left to right, brightness bottom to top
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp)
            .clip(RoundedCornerShape(8.dp))
            .pointerInput(Unit) { detectTapGestures { pickSquare(it, size.width, size.height) } }
            .pointerInput(Unit) {
                detectDragGestures { change, _ -> pickSquare(change.position, size.width, size.height) }
            }
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        drawCircle(
            color = Color.White,
            radius = 8.dp.toPx(),
            center = Offset(sat * size.width, (1 - value) * size.height),
            style = Stroke(2.dp.toPx())
        )
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp)
            .height(16.dp)
            .pointerInput(Unit) { detectTapGestures { pickHue(it.x, size.width) } }
            .pointerInput(Unit) { detectDragGestures { change, _ -> pickHue(change.position.x, size.width) } }
    ) {
        drawRoundRect(
            brush = Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }),
            cornerRadius = CornerRadius(size.height / 2)
        )
        drawCircle(
            color = Color.White,
            radius = size.height / 2 + 2.dp.toPx(),
            center = Offset(hue / 360f * size.width, size.height / 2),
            style = Stroke(2.dp.toPx())
        )
    }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(color)
        )
        Spacer(modifier = Modifier.width(12.dp))
        BasicTextField(
            value = hex,
            onValueChange = { text ->
                hex = text.take(7)
                parseHex(hex)?.let { c ->
                    val hsv = c.toHsv()
                    hue = hsv[0]
                    sat = hsv[1]
                    value = hsv[2]
                }
            },
            textStyle = typography.xs.semiBold,
            singleLine = true,
            cursorBrush = SolidColor(colorPalette.text),
            modifier = Modifier
                .width(120.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colorPalette.background2)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }

    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
    ) {
        DialogTextButton(text = stringResource(R.string.cancel), onClick = onDismiss)
        DialogTextButton(
            text = stringResource(R.string.done),
            primary = true,
            onClick = {
                onDismiss()
                onDone(color)
            }
        )
    }
}

private fun Color.toHsv(): FloatArray {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    return hsv
}

private fun Color.toHex() = "#%06X".format(toArgb() and 0xFFFFFF)

private fun parseHex(text: String): Color? {
    val digits = text.removePrefix("#")
    if (digits.length != 6) return null
    return digits.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
}
