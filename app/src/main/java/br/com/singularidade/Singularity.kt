package br.com.singularidade

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Singularidade: horizonte de eventos, disco de acreção e arcos de interface. */
@Composable
fun Singularity(mode: Mode, level: Float, modifier: Modifier = Modifier) {
    val energy by animateFloatAsState(
        targetValue = when (mode) {
            Mode.IDLE -> 0.2f
            Mode.LISTENING -> 0.4f + level * 0.6f
            Mode.THINKING -> 0.55f
            Mode.SPEAKING -> 0.7f
        },
        label = "energy"
    )
    val speed by rememberUpdatedState(if (mode == Mode.IDLE) 0.5f else 1.8f)
    var time by remember { mutableFloatStateOf(0f) }

    // Integra a fase quadro a quadro, para mudar de velocidade sem saltos.
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                time += (now - last) / 1_000_000_000f * speed
                last = now
            }
        }
    }

    val cyan = Color(0xFF00E5FF)
    val violet = Color(0xFF8B5CFF)
    val blue = Color(0xFF2F6BFF)
    val path = remember { Path() }

    Canvas(modifier) {
        val radius = size.minDimension * 0.32f
        val horizon = radius * (0.46f + energy * 0.04f)
        val gradient = Brush.linearGradient(
            listOf(cyan, Color.White, violet),
            start = Offset(center.x - radius, center.y + radius * 0.5f),
            end = Offset(center.x + radius, center.y - radius * 0.5f)
        )

        fun arc(r: Float, start: Float, sweep: Float, color: Color, width: Float) = drawArc(
            color, start, sweep, useCenter = false,
            topLeft = Offset(center.x - r, center.y - r), size = Size(r * 2, r * 2),
            style = Stroke(width, cap = StrokeCap.Round)
        )

        /** Disco de acreção inclinado: metade atrás (180) ou na frente (0) do horizonte. */
        fun disk(from: Float) = rotate(-22f) {
            val dim = if (from == 180f) 0.45f else 1f
            for (ring in 0..3) {
                val rx = radius * (1.42f - ring * 0.17f)
                val ry = rx * (0.30f - ring * 0.02f + energy * 0.04f * sin(time * 1.3f + ring))
                val topLeft = Offset(center.x - rx, center.y - ry)
                val oval = Size(rx * 2, ry * 2)
                drawArc(
                    gradient, from, 180f, useCenter = false, topLeft = topLeft, size = oval,
                    alpha = dim * (0.35f + ring * 0.18f),
                    style = Stroke(radius * (0.012f + ring * 0.01f), cap = StrokeCap.Round),
                    blendMode = BlendMode.Plus
                )
                // feixe de luz orbitando
                val angle = (time * (50f + ring * 22f) + ring * 97f) % 360f
                if ((angle < 180f) == (from == 0f)) {
                    drawArc(
                        Color.White, angle, 10f + energy * 30f, useCenter = false, topLeft = topLeft, size = oval,
                        alpha = dim, style = Stroke(radius * 0.028f, cap = StrokeCap.Round),
                        blendMode = BlendMode.Plus
                    )
                }
            }
        }

        drawCircle(
            brush = Brush.radialGradient(
                listOf(blue.copy(alpha = 0.22f + energy * 0.3f), Color.Transparent),
                center = center,
                radius = radius * 1.55f
            ),
            radius = radius * 1.55f
        )

        // arcos de interface, girando em sentidos opostos
        for (side in 0..1) {
            arc(radius * 1.18f, time * 18f + side * 180f, 70f + energy * 40f, cyan.copy(alpha = 0.7f), radius * 0.012f)
            arc(radius * 1.30f, -time * 11f + side * 180f + 40f, 34f, blue.copy(alpha = 0.7f), radius * 0.035f)
        }
        for (tick in 0 until 72) {
            arc(radius * 1.48f, tick * 5f + time * 4f, 1f, violet.copy(alpha = 0.25f + energy * 0.35f), radius * 0.03f)
        }

        disk(180f)

        // coroa fluida que reage à voz
        path.reset()
        val points = 120
        for (i in 0..points) {
            val a = (i % points) * 2f * PI.toFloat() / points
            val wave = sin(a * 3 + time * 1.6f) * 0.6f + sin(a * 5 - time * 2.3f) * 0.4f
            val r = horizon * (1.14f + wave * energy * 0.22f)
            val x = center.x + r * cos(a)
            val y = center.y + r * sin(a)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, gradient, alpha = 0.18f, style = Stroke(radius * 0.11f), blendMode = BlendMode.Plus)
        drawPath(path, gradient, alpha = 0.6f, style = Stroke(radius * 0.014f), blendMode = BlendMode.Plus)

        // horizonte de eventos e anel de fótons
        drawCircle(Color.Black, horizon)
        drawCircle(gradient, horizon, style = Stroke(radius * (0.03f + energy * 0.03f)))

        disk(0f)
    }
}
