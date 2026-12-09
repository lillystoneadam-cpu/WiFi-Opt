package com.lillystone.under30.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/** Illustrated postcard scene, shown while a destination photo loads or when there is none. */
@Composable
fun Postcard(scene: String, hue: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val h0 = ((hue % 360f) + 360f) % 360f
        drawRect(Brush.verticalGradient(listOf(Color.hsv(h0, 0.6f, 0.85f), Color.hsv((h0 + 30f) % 360f, 0.2f, 1f))))
        val sun = Offset(size.width * 0.8f, size.height * 0.28f)
        drawCircle(Color(0x40FFF6C9), size.height * 0.2f, sun)
        drawCircle(Color(0xFFFFF6C9), size.height * 0.12f, sun)
        cloud(0.22f, 0.22f, 1f)
        cloud(0.52f, 0.13f, 0.7f)
        when (scene) {
            "beach" -> beach(h0)
            "mountains" -> mountains(h0)
            "canals" -> canals(h0)
            "oldtown" -> oldtown(h0)
            "harbour" -> harbour(h0)
            else -> city(h0)
        }
    }
}

private fun DrawScope.x(f: Float) = size.width * f
private fun DrawScope.y(f: Float) = size.height * f

/** Filled polygon from x,y pairs given as fractions of the box. */
private fun DrawScope.poly(color: Color, vararg p: Float) {
    val path = Path()
    path.moveTo(x(p[0]), y(p[1]))
    var i = 2
    while (i + 1 < p.size) { path.lineTo(x(p[i]), y(p[i + 1])); i += 2 }
    path.close()
    drawPath(path, color)
}

private fun DrawScope.cloud(cx: Float, cy: Float, s: Float) {
    val c = Color.White.copy(alpha = 0.85f)
    val r = size.height * 0.06f * s
    drawOval(c, Offset(x(cx) - r * 2.8f, y(cy) - r), Size(r * 5.6f, r * 2f))
    drawCircle(c, r * 1.2f, Offset(x(cx) - r, y(cy) - r * 0.6f))
    drawCircle(c, r * 1.4f, Offset(x(cx) + r * 0.8f, y(cy) - r * 0.8f))
}

private fun DrawScope.water(top: Float, hue: Float) {
    drawRect(Brush.verticalGradient(listOf(Color.hsv(hue, 0.7f, 0.62f), Color.hsv(hue, 0.8f, 0.42f)), startY = y(top), endY = size.height),
        topLeft = Offset(0f, y(top)), size = Size(size.width, size.height - y(top)))
    val wave = Path()
    wave.moveTo(0f, y(top + 0.05f))
    var px = 0f
    val step = size.width / 8f
    while (px < size.width) {
        wave.quadraticBezierTo(px + step / 2f, y(top + 0.02f), px + step, y(top + 0.05f))
        px += step
    }
    drawPath(wave, Color.White.copy(alpha = 0.45f), style = Stroke(width = size.height * 0.008f))
}

private fun DrawScope.beach(h: Float) {
    water(0.6f, h)
    val sand = Path().apply {
        moveTo(0f, y(0.8f)); quadraticBezierTo(x(0.45f), y(0.68f), x(1f), y(0.78f)); lineTo(x(1f), y(1f)); lineTo(0f, y(1f)); close()
    }
    drawPath(sand, Color(0xFFF1D9A3))
    drawRect(Color(0xFFE7C784), Offset(0f, y(0.9f)), Size(size.width, y(0.1f)))
    val trunk = Path().apply { moveTo(x(0.24f), y(0.84f)); quadraticBezierTo(x(0.26f), y(0.6f), x(0.22f), y(0.42f)) }
    drawPath(trunk, Color(0xFF6B4A2B), style = Stroke(width = size.width * 0.018f, cap = StrokeCap.Round))
    val top = Offset(x(0.22f), y(0.42f))
    listOf(-0.11f to 0.05f, -0.09f to 0.12f, 0.1f to 0.04f, 0.09f to 0.12f, 0f to -0.07f).forEach { (dx, dy) ->
        val leaf = Path().apply {
            moveTo(top.x, top.y)
            quadraticBezierTo(top.x + x(dx) * 0.5f, top.y + y(dy) - y(0.06f), top.x + x(dx), top.y + y(dy))
        }
        drawPath(leaf, Color(0xFF2F7D3A), style = Stroke(width = size.width * 0.022f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.mountains(h: Float) {
    poly(Color.hsv(h, 0.25f, 0.45f), 0f, 0.85f, 0.22f, 0.35f, 0.37f, 0.6f, 0.55f, 0.18f, 0.78f, 0.65f, 1f, 0.4f, 1f, 1f, 0f, 1f)
    poly(Color.White, 0.55f, 0.18f, 0.48f, 0.32f, 0.53f, 0.3f, 0.56f, 0.34f, 0.6f, 0.29f, 0.62f, 0.31f)
    poly(Color.White, 0.22f, 0.35f, 0.17f, 0.45f, 0.21f, 0.43f, 0.23f, 0.46f, 0.26f, 0.42f)
    val hill = Path().apply {
        moveTo(0f, y(0.86f)); quadraticBezierTo(x(0.3f), y(0.74f), x(0.55f), y(0.86f)); quadraticBezierTo(x(0.8f), y(0.95f), x(1f), y(0.82f))
        lineTo(x(1f), y(1f)); lineTo(0f, y(1f)); close()
    }
    drawPath(hill, Color.hsv(130f, 0.45f, 0.42f))
}

private fun DrawScope.canals(h: Float) {
    val cols = listOf(0xFFC0392B, 0xFF7A4B2A, 0xFF2C5D8A, 0xFF8E6B3A, 0xFF3F6B4A, 0xFFA5512E, 0xFF5A3F6B)
    val w = 1f / cols.size
    cols.forEachIndexed { i, c ->
        val left = i * w + 0.01f
        val right = left + w - 0.02f
        val top = 0.3f + (i % 3) * 0.06f
        poly(Color(c), left, 0.72f, left, top + 0.08f, (left + right) / 2f, top, right, top + 0.08f, right, 0.72f)
        for (r in 0..2) for (k in 0..1) {
            drawRect(Color.White.copy(alpha = 0.8f), Offset(x(left + w * (0.18f + k * 0.38f)), y(top + 0.14f + r * 0.1f)), Size(x(w * 0.2f), y(0.06f)))
        }
    }
    water(0.72f, h)
}

private fun DrawScope.oldtown(h: Float) {
    poly(
        Color.hsv((h + 180f) % 360f, 0.3f, 0.32f),
        0f, 1f, 0f, 0.66f, 0.1f, 0.66f, 0.1f, 0.58f, 0.15f, 0.5f, 0.2f, 0.58f, 0.2f, 0.66f, 0.28f, 0.66f, 0.28f, 0.45f,
        0.31f, 0.28f, 0.34f, 0.45f, 0.34f, 0.66f, 0.44f, 0.66f, 0.44f, 0.54f, 0.56f, 0.54f, 0.56f, 0.44f, 0.62f, 0.32f,
        0.68f, 0.44f, 0.68f, 0.54f, 0.78f, 0.54f, 0.78f, 0.38f, 0.805f, 0.24f, 0.83f, 0.38f, 0.83f, 0.66f, 1f, 0.66f, 1f, 1f,
    )
    for (i in 0..4) {
        val l = i * 0.2f
        poly(Color.hsv(14f, 0.6f, 0.62f), l, 1f, l, 0.82f, l + 0.1f, 0.72f, l + 0.2f, 0.82f, l + 0.2f, 1f)
        drawRect(Color(0xFFFFE9A8), Offset(x(l + 0.08f), y(0.86f)), Size(x(0.03f), y(0.06f)))
    }
}

private fun DrawScope.harbour(h: Float) {
    poly(Color.hsv(h, 0.2f, 0.5f), 0f, 0.62f, 0.3f, 0.48f, 0.6f, 0.55f, 1f, 0.5f, 1f, 0.68f, 0f, 0.68f)
    val tones = listOf(0xFFF2E3C6, 0xFFE9B9A0, 0xFFF7F1E3, 0xFFD9C27A)
    for (i in 0..6) {
        val t = 0.52f - (i % 3) * 0.04f
        drawRect(Color(tones[i % 4]), Offset(x(0.04f + i * 0.14f), y(t)), Size(x(0.09f), y(0.68f - t)))
    }
    water(0.66f, h)
    listOf(0.12f, 0.48f, 0.74f).forEach { b ->
        poly(Color.White, b, 0.82f, b + 0.13f, 0.82f, b + 0.11f, 0.87f, b + 0.02f, 0.87f)
        poly(Color.White.copy(alpha = 0.92f), b + 0.06f, 0.81f, b + 0.06f, 0.68f, b + 0.11f, 0.8f)
    }
}

private fun DrawScope.city(h: Float) {
    val b = listOf(0.46f, 0.33f, 0.5f, 0.25f, 0.4f, 0.17f, 0.42f, 0.31f, 0.46f, 0.38f)
    b.forEachIndexed { i, top ->
        val l = i * 0.1f
        drawRect(Color.hsv((h + 200f) % 360f, 0.25f, 0.24f + (i % 3) * 0.06f), Offset(x(l), y(top)), Size(x(0.1f), size.height - y(top)))
        var wy = top + 0.06f
        while (wy < 0.95f) {
            if (((i * 7 + (wy * 100).toInt()) % 3) != 0) drawRect(Color(0xD9FFE9A8), Offset(x(l + 0.025f), y(wy)), Size(x(0.018f), y(0.03f)))
            if (((i * 5 + (wy * 100).toInt()) % 4) != 0) drawRect(Color(0xD9FFE9A8), Offset(x(l + 0.06f), y(wy)), Size(x(0.018f), y(0.03f)))
            wy += 0.08f
        }
    }
}
