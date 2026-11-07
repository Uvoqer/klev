package ru.klev.diary

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private data class FishStyle(
    val back: Color, val flank: Color, val fin: Color,
    val height: Float, val bands: Int = 0
)

private fun fishStyle(name: String) = when (name) {
    "Щука" -> FishStyle(Color(0xFF355D45), Color(0xFFB7C868), Color(0xFFA8A74E), .73f)
    "Окунь" -> FishStyle(Color(0xFF345D42), Color(0xFFCAD975), Color(0xFFF17842), 1f, 6)
    "Карась" -> FishStyle(Color(0xFF845138), Color(0xFFF4BB5F), Color(0xFFE18E3D), 1.18f)
    "Лещ" -> FishStyle(Color(0xFF436068), Color(0xFFCAB986), Color(0xFF758A8B), 1.23f)
    "Плотва" -> FishStyle(Color(0xFF426C7B), Color(0xFFB5D9D5), Color(0xFFFC7243), .87f)
    "Судак" -> FishStyle(Color(0xFF394E59), Color(0xFFA5C2B2), Color(0xFF8AABB0), .88f, 9)
    else -> FishStyle(Color(0xFF266D73), Mint, Color(0xFF54B7BC), .93f)
}

private fun path(svg: String) = PathParser().parsePathString(svg).toPath()

@Composable
fun FishArt(name: String, caught: Boolean, modifier: Modifier = Modifier) {
    val style = remember(name) { fishStyle(name) }
    val pike = name == "Щука"
    val body = remember(name) {
        path(if (pike) "M5 46 L25 42 Q33 29 70 29 Q109 30 134 40 L135 50 Q67 72 26 56 L6 53 Z"
            else "M10 46 Q38 14 74 22 C96 24 117 39 134 40 L134 50 C105 52 89 68 60 66 Q31 64 10 46 Z")
    }
    val dorsal = remember(name) {
        path(when {
            pike -> "M93 35 Q116 5 122 39 Z"
            style.bands > 0 -> "M37 29 L44 14 L47 19 L54 9 L57 16 L65 8 L67 16 L75 10 L79 18 L86 13 L92 29 Q105 12 113 37 Z"
            else -> "M47 25 Q61 9 78 9 Q78 20 97 30 Z"
        })
    }
    val tail = remember { path("M126 42 Q150 24 163 22 L155 45 L163 68 Q146 62 126 48 Z") }
    val fins = remember { path("M57 60 Q68 78 79 75 L74 61 M92 56 Q104 69 118 65 L107 51 Z") }
    val side = remember { path("M50 46 Q64 43 75 55 Q60 58 50 46 Z") }
    val gill = remember { path("M41 34 Q50 48 39 57") }
    val mouth = remember(name) { path(if (pike) "M6 48 L29 46" else "M10 46 L23 47") }
    Canvas(modifier.fillMaxWidth().height(88.dp)) {
        val factor = minOf(size.width / 172f, size.height / 96f)
        val shadow = Color(0xFF3B5557)
        val fin = if (caught) style.fin else shadow
        translate(size.width / 2f - 85 * factor, size.height / 2f - 45 * factor) {
            scale(factor, factor, Offset.Zero) {
                scale(1f, style.height, Offset(85f, 45f)) {
                    drawPath(dorsal, if (caught) style.back.copy(alpha = .92f) else shadow)
                    drawPath(tail, fin)
                    drawPath(fins, fin)
                    if (caught) {
                        drawPath(body, Brush.verticalGradient(listOf(style.back, style.flank,
                            Color(0xFFFFF2CA)), 24f, 66f))
                        clipPath(body) {
                            if (style.bands != 0) repeat(style.bands) { i ->
                                val x = 48f + i * (77f / style.bands)
                                val length = if (i % 2 == 0) 56f else 49f
                                val stripe = Path().apply {
                                    moveTo(x, 21f)
                                    lineTo(x + 9f, 21f)
                                    lineTo(x + 7f, length)
                                    close()
                                }
                                drawPath(stripe, style.back.copy(alpha = .78f))
                            } else repeat(5) { row ->
                                repeat(9) { col ->
                                    val p = Offset(49f + col * 9f + row%2 * 4f, 33f + row * 6f)
                                    drawCircle(Color(0xFFFFF2C2).copy(alpha = if (pike) .76f else .38f),
                                        if (pike) 2f else 1.2f, p)
                                }
                            }
                            drawLine(Color.White.copy(alpha = .35f), Offset(47f, 45f), Offset(125f, 45f), .95f)
                        }
                        drawPath(side, fin.copy(alpha = .9f))
                        drawPath(gill, style.back, style = Stroke(1.45f))
                        drawPath(mouth, style.back, style = Stroke(1.5f))
                        val eye = Offset(if (pike) 33f else 29f, 40f)
                        drawCircle(if (name == "Плотва") Orange else Color(0xFFFFE498), 5f, eye)
                        drawCircle(Ink, 3.2f, eye)
                        drawCircle(Foam, 1.1f, eye - Offset(1f, 1f))
                        for (i in -2..2) drawLine(style.back.copy(alpha = .52f),
                            Offset(137f, 45f), Offset(153f, 45f + i*6f), 1f)
                    } else {
                        drawPath(body, shadow)
                        drawCircle(Panel, 3f, Offset(31f, 41f))
                    }
                }
            }
        }
    }
}
