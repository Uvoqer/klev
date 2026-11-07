package ru.klev.diary

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

@Composable
fun LakeHeader(title: String, subtitle: String) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val horizon = h * .62f
            val sun = Offset(w * .77f, h * .32f)
            drawRect(Brush.verticalGradient(listOf(Color(0xFF387E80), Color(0xFFFFCE92)), endY = horizon))
            drawCircle(Color(0xFFFFDA91), h * .18f, sun)
            fun ridge(points: List<Pair<Float, Float>>, color: Color) {
                val path = Path().apply {
                    moveTo(0f, horizon)
                    points.forEach { (x, y) -> lineTo(w * x, h * y) }
                    lineTo(w, horizon)
                    close()
                }
                drawPath(path, color)
            }
            ridge(listOf(0f to .1f, .32f to .44f, .57f to .27f, .72f to .48f,
                .83f to .39f, .89f to .42f, 1f to .22f), Color(0xFF538080))
            ridge(listOf(0f to .24f, .35f to .18f, .74f to .60f, .90f to .48f,
                1f to .30f), Color(0xFF235154))
            for (i in 0..27) {
                val x = w * (1f - i * .006f)
                val tree = h * (.52f - i * .016f) * (.8f + sin(i * 5f) * .2f)
                val p = Path().apply {
                    moveTo(x, horizon - tree)
                    lineTo(x + tree * .20f, horizon)
                    lineTo(x - tree * .20f, horizon)
                    close()
                }
                drawPath(p, Color(0xFF153C3F))
            }
            drawRect(Brush.verticalGradient(listOf(Color(0xFF428886), Color(0xFF123639)),
                startY = horizon), Offset(0f, horizon), Size(w, h - horizon))
            for (i in 0..13) {
                val y = horizon + h * (.012f + i * .025f)
                val x = sun.x + sin(i * 4f) * h * .04f
                val dx = h * (.14f - .008f * i)
                drawLine(Color(0xFFFFD195).copy(alpha = .8f - i * .05f),
                    Offset(x - dx, y), Offset(x + dx, y), 1.5.dp.toPx(), StrokeCap.Round)
            }
            drawRect(Brush.horizontalGradient(listOf(Color(0xFF102E30),
                Color(0xE6102E30), Color.Transparent), endX = w * .81f))
            val center = Offset(w * .635f, h * .81f)
            repeat(2) { i ->
                val r = h * (.12f + i * .065f)
                drawOval(Mint.copy(alpha = .65f - .27f * i), center - Offset(r, r * .19f),
                    Size(2 * r, .38f * r), style = Stroke(1.dp.toPx()))
            }
            rotate(14f, center) {
                drawLine(Foam, center, center - Offset(0f, h * .25f), 3.dp.toPx())
                drawLine(Orange, center - Offset(0f, h * .24f), center - Offset(0f, h * .34f),
                    3.dp.toPx(), StrokeCap.Round)
                drawOval(Color(0xFFFF7B42), center - Offset(h * .045f, h * .13f),
                    Size(h * .09f, h * .14f))
            }
        }
        Column(Modifier.widthIn(max = 300.dp).padding(20.dp).heightIn(min = 104.dp),
            verticalArrangement = Arrangement.Center) {
            Text("К Л Ё В", fontWeight = FontWeight.Bold, color = Mint, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Text(title, fontWeight = FontWeight.Bold, color = Foam, fontSize = 26.sp)
            Text(subtitle, color = Foam, fontSize = 14.sp)
        }
    }
}

@Composable
fun TabIcon(tab: Int, tint: Color) {
    Canvas(Modifier.size(24.dp)) {
        val d = size.width / 24
        val stroke = Stroke(width = 1.8f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun point(x: Int, y: Int) = Offset(x * d, y * d)
        when (tab) {
            0 -> {
                drawRoundRect(tint, point(4, 3), Size(16*d, 18*d), CornerRadius(3*d), stroke)
                drawLine(tint, point(9, 9), point(16, 9), 2*d, StrokeCap.Round)
                drawLine(tint, point(9, 14), point(13, 14), 2*d, StrokeCap.Round)
            }
            1 -> {
                val p = Path().apply {
                    moveTo(12*d, 22*d)
                    cubicTo(-13*d, -4*d, 37*d, -4*d, 12*d, 22*d)
                    close()
                }
                drawPath(p, tint, style = stroke)
                drawCircle(tint, 2.7f*d, point(12, 10), style = stroke)
            }
            3 -> {
                val fish = Path().apply {
                    moveTo(2*d, 12*d)
                    quadraticBezierTo(9*d, 2*d, 17*d, 12*d)
                    quadraticBezierTo(9*d, 22*d, 2*d, 12*d)
                    close()
                    moveTo(17*d, 12*d)
                    lineTo(22*d, 7*d)
                    lineTo(22*d, 17*d)
                    close()
                }
                drawPath(fish, tint, style = stroke)
                drawCircle(tint, 1.15f*d, point(7, 12))
            }
            else -> listOf(12, 5, 9).forEachIndexed { index, y ->
                drawLine(tint, point(5 + index*7, y), point(5 + index*7, 20), 3*d, StrokeCap.Round)
            }
        }
    }
}
