package ru.klev.diary

import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview

private val colors = listOf(-1, 0xFFFF873D.toInt(), 0xFFD8F34B.toInt(),
    0xFF40B99B.toInt(), 0xFF7EABFB.toInt(), 0xFFC665EF.toInt())

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ColorPicker(color: Int, customLabel: String = "Свой цвет", onColor: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val spectrum = remember { (0..6).map { Color.hsv(it * 60f, 1f, 1f) } }
    FlowRow(Modifier.fillMaxWidth()) {
        (colors + listOf<Int?>(null)).forEachIndexed { index, value ->
            val custom = value == null
            val checked = if (custom) color !in colors else color == value
            val brush = if (custom && !checked) Brush.sweepGradient(spectrum) else SolidColor(Color(value ?: color))
            Box(Modifier.size(48.dp).semantics {
                contentDescription = if (custom) customLabel else "Цвет ${index + 1}"
                selected = checked
            }.combinedClickable(onClick = { if (value == null) open = true else onColor(value) },
                onLongClick = { open = true }), contentAlignment = Alignment.Center) {
                val shape = RoundedCornerShape(8.dp)
                Box(Modifier.size(34.dp).background(brush, shape).border(1.dp, Color.Black, shape),
                    contentAlignment = Alignment.Center) {
                    if (checked) Text("✓", color = if (Color(color).luminance() > .35f) Ink else Foam)
                    else if (custom) Text("＋", color = Ink)
                }
            }
        }
    }
    if (open) {
        val hsv = remember { FloatArray(3).also { AndroidColor.colorToHSV(color, it) } }
        var hue by rememberSaveable { mutableFloatStateOf(hsv[0]) }
        var saturation by rememberSaveable { mutableFloatStateOf(hsv[1]) }
        var brightness by rememberSaveable { mutableFloatStateOf(hsv[2]) }
        val pick = Color.hsv(hue, saturation, brightness)
        // Разворот от правого нижнего угла с пружинным отскоком.
        val reveal = remember { Animatable(0f) }
        LaunchedEffect(reveal) {
            reveal.animateTo(1f, spring(dampingRatio = .58f, stiffness = 145f))
        }
        AlertDialog(onDismissRequest = { open = false },
            modifier = Modifier.graphicsLayer {
                val progress = reveal.value
                transformOrigin = TransformOrigin(.85f, .9f)
                scaleX = .2f + .8f * progress
                scaleY = scaleX
                rotationZ = (progress - 1f) * 32f
                alpha = (progress * 2f).coerceIn(0f, 1f)
            }, title = { Text("Выбор цвета") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(38.dp).background(pick, RoundedCornerShape(10.dp)))
                        Spacer(Modifier.width(10.dp))
                        Text("Яркость")
                    }
                    Slider(brightness, { brightness = it })
                    Canvas(Modifier.fillMaxWidth().height(180.dp).pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            fun update(p: Offset) {
                                hue = (360f * p.x / size.width).coerceIn(0f, 360f)
                                saturation = (p.y / size.height).coerceIn(0f, 1f)
                            }
                            update(down.position)
                            down.consume()
                            drag(down.id) { update(it.position); it.consume() }
                        }
                    }) {
                        drawRect(Brush.horizontalGradient(spectrum))
                        drawRect(Brush.verticalGradient(listOf(Color.White, Color.Transparent)))
                        drawRect(Color.Black.copy(alpha = 1f - brightness))
                        val p = Offset(size.width * hue / 360f, size.height * saturation)
                        drawCircle(pick, 10.dp.toPx(), p)
                        drawCircle(Color.Black, 11.dp.toPx(), p, style = Stroke(3.dp.toPx()))
                        drawCircle(Color.White, 10.dp.toPx(), p, style = Stroke(2.dp.toPx()))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onColor(pick.toArgb()); open = false }) { Text("Готово") } },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Отмена") } }
        )
    }
}

@Preview(widthDp = 360, locale = "ru")
@Composable
private fun PreviewColors() {
    var color by rememberSaveable { mutableIntStateOf(0xFF0899CA.toInt()) }
    KlevTheme { ColorPicker(color) { color = it } }
}
