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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Círculo abstrato: anéis deformados por ondas, com brilho no centro. */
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

    val colors = listOf(Color(0xFF7FD4FF), Color(0xFFB69CFF), Color(0xFF4A6BFF), Color(0xFFE8F4FF))
    val path = remember { Path() }

    Canvas(modifier) {
        val radius = size.minDimension * 0.32f
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFF4A6BFF).copy(alpha = 0.18f + energy * 0.25f), Color.Transparent),
                center = center,
                radius = radius * 1.55f
            ),
            radius = radius * 1.55f
        )
        colors.forEachIndexed { ring, color ->
            path.reset()
            val points = 120
            for (i in 0..points) {
                val a = (i % points) * 2f * PI.toFloat() / points
                val wave = sin(a * 3 + time * (1.1f + ring * 0.3f) + ring) * 0.6f +
                    sin(a * (4 + ring % 2) - time * 1.7f) * 0.4f
                val r = radius * (1f - ring * 0.05f + wave * energy * 0.22f)
                val x = center.x + r * cos(a)
                val y = center.y + r * sin(a)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, color.copy(alpha = 0.75f), style = Stroke(width = radius * 0.018f), blendMode = BlendMode.Plus)
            drawPath(path, color.copy(alpha = 0.12f), style = Stroke(width = radius * 0.08f), blendMode = BlendMode.Plus)
        }
        val core = radius * (0.22f + energy * 0.12f)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color.White, Color(0x807FD4FF), Color.Transparent),
                center = Offset(center.x, center.y),
                radius = core
            ),
            radius = core
        )
    }
}
