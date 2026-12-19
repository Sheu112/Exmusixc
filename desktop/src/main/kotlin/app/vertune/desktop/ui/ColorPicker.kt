package app.vertune.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.unit.dp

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
@Composable
fun ColorPickerDialog(initial: Color, onDismiss: () -> Unit, onDone: (Color) -> Unit) {
    val palette = LocalPalette.current
    val start = remember { initial.toHsv() }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    val color = Color.hsv(hue, sat, value)
    var hex by remember { mutableStateOf(color.toHex()) }
    fun set(c: Color) {
        val hsv = c.toHsv()
        hue = hsv[0]; sat = hsv[1]; value = hsv[2]
        hex = c.toHex()
    }

    DialogFrame(onDismiss) {
        BasicText("Custom color", style = Type.s.semiBold.color(palette.text), modifier = Modifier.padding(top = 8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PRESETS.forEach { p ->
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(p)
                        .let { if (p.toArgb() == color.toArgb()) it.border(2.dp, palette.text, CircleShape) else it }
                        .clickable { set(p) }
                )
            }
        }

        // Saturation left to right, brightness bottom to top.
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(8.dp))
                .pointerInput(Unit) {
                    fun pick(o: Offset) {
                        sat = (o.x / size.width).coerceIn(0f, 1f)
                        value = 1f - (o.y / size.height).coerceIn(0f, 1f)
                        hex = Color.hsv(hue, sat, value).toHex()
                    }
                    detectTapGestures { pick(it) }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        sat = (change.position.x / size.width).coerceIn(0f, 1f)
                        value = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                        hex = Color.hsv(hue, sat, value).toHex()
                    }
                }
        ) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val at = Offset(sat * size.width, (1 - value) * size.height)
            drawCircle(Color.White, 8.dp.toPx(), at, style = Stroke(2.dp.toPx()))
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(16.dp)
                .pointerInput(Unit) {
                    detectTapGestures { hue = (it.x / size.width).coerceIn(0f, 1f) * 360f; hex = Color.hsv(hue, sat, value).toHex() }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        hue = (change.position.x / size.width).coerceIn(0f, 1f) * 360f
                        hex = Color.hsv(hue, sat, value).toHex()
                    }
                }
        ) {
            drawRoundRect(
                Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }),
                cornerRadius = CornerRadius(size.height / 2)
            )
            drawCircle(Color.White, size.height / 2 + 2.dp.toPx(), Offset(hue / 360f * size.width, size.height / 2), style = Stroke(2.dp.toPx()))
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(color))
            Spacer(Modifier.width(12.dp))
            BasicTextField(
                value = hex,
                onValueChange = { text ->
                    hex = text.take(7)
                    parseHex(hex)?.let { c -> val hsv = c.toHsv(); hue = hsv[0]; sat = hsv[1]; value = hsv[2] }
                },
                textStyle = Type.xs.semiBold.color(palette.text),
                singleLine = true,
                cursorBrush = SolidColor(palette.text),
                modifier = Modifier
                    .width(120.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.background2)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
            DialogTextButton(str("cancel", "Cancel"), onDismiss)
            DialogTextButton(str("done", "Done"), { onDismiss(); onDone(color) }, primary = true)
        }
    }
}

private fun Color.toHsv(): FloatArray {
    val hsb = java.awt.Color.RGBtoHSB((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt(), null)
    return floatArrayOf(hsb[0] * 360f, hsb[1], hsb[2])
}

private fun Color.toHex() = "#%06X".format(toArgb() and 0xFFFFFF)

private fun parseHex(text: String): Color? {
    val digits = text.removePrefix("#")
    if (digits.length != 6) return null
    return digits.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
}
