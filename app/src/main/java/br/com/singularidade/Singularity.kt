package br.com.singularidade

import android.graphics.RuntimeShader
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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

/** Esfera de plasma desenhada na GPU. */
private const val PLASMA = """
uniform float2 size;
uniform float time;
uniform float energy;

// hash com números pequenos, estável na precisão das GPUs de celular
float hash(float3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}

float noise(float3 x) {
    float3 i = floor(x);
    float3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(mix(hash(i), hash(i + float3(1.0, 0.0, 0.0)), f.x),
            mix(hash(i + float3(0.0, 1.0, 0.0)), hash(i + float3(1.0, 1.0, 0.0)), f.x), f.y),
        mix(mix(hash(i + float3(0.0, 0.0, 1.0)), hash(i + float3(1.0, 0.0, 1.0)), f.x),
            mix(hash(i + float3(0.0, 1.0, 1.0)), hash(i + float3(1.0, 1.0, 1.0)), f.x), f.y),
        f.z);
}

float fbm(float3 p) {
    float value = 0.0;
    float amplitude = 0.5;
    for (int i = 0; i < 2; i++) {
        value += amplitude * noise(p);
        p = p * 2.03 + float3(1.7, 9.2, 3.1);
        amplitude *= 0.5;
    }
    return value;
}

// ciclo ciano -> azul -> violeta -> magenta -> âmbar
float3 palette(float t) {
    float x = fract(t) * 5.0;
    float3 cyan = float3(0.0, 0.9, 1.0);
    float3 blue = float3(0.15, 0.3, 1.0);
    float3 violet = float3(0.55, 0.2, 1.0);
    float3 magenta = float3(1.0, 0.15, 0.7);
    float3 amber = float3(1.0, 0.6, 0.25);
    if (x < 1.0) return mix(cyan, blue, x);
    if (x < 2.0) return mix(blue, violet, x - 1.0);
    if (x < 3.0) return mix(violet, magenta, x - 2.0);
    if (x < 4.0) return mix(magenta, amber, x - 3.0);
    return mix(amber, cyan, x - 4.0);
}

float4 main(float2 fragCoord) {
    float2 p = (fragCoord - size * 0.5) / (min(size.x, size.y) * 0.5);
    float r = length(p);
    float2 dir = p / max(r, 0.001);
    float wobble = noise(float3(dir * 2.2, time * 0.9)) - 0.5;
    float radius = 0.60 + energy * 0.04 + wobble * (0.008 + energy * 0.09);

    float3 color = float3(0.0);
    float inside = 1.0 - smoothstep(radius - 0.012, radius + 0.004, r);
    if (inside > 0.0) {
        float2 q = p / radius;
        float z = sqrt(max(0.0, 1.0 - dot(q, q)));
        float3 n = float3(q, z);
        float a = time * 0.35;
        n.xz = float2(n.x * cos(a) - n.z * sin(a), n.x * sin(a) + n.z * cos(a));
        // distorção com uma amostra de ruído por eixo: bem mais leve
        float3 warp = 0.875 * float3(
            noise(n * 1.3 + float3(0.0, time * 0.45, 0.0)),
            noise(n * 1.3 + float3(5.2, 0.0, time * 0.35)),
            noise(n * 1.3 + float3(time * 0.4, 2.8, 0.0)));
        // correntes de luz: três camadas de cores que se cruzam
        float3 plasma = float3(0.012, 0.014, 0.05);
        for (int k = 0; k < 3; k++) {
            float layer = float(k);
            float f = 1.17 * fbm(n * (1.1 + layer * 0.25) + warp * (1.6 + energy * 1.8)
                + float3(layer * 4.1, -time * 0.2, time * 0.25));
            float ridge = max(0.0, 1.0 - abs(f - 0.45) * 4.0);
            float3 tint = palette(layer * 0.22 + warp.x * 0.7 + time * 0.035);
            plasma += tint * (pow(ridge, 4.0) * (0.55 + energy * 0.45) + pow(ridge, 18.0) * 0.45);
        }
        float rim = pow(1.0 - z, 2.2);
        plasma += palette(atan(q.y, q.x) / 6.28318 + time * 0.05) * rim * 0.85;
        plasma += mix(float3(0.45, 0.75, 1.0), float3(1.0), energy) * exp(-dot(q, q) * 9.0) * (0.2 + energy * 0.3);
        // reflexo de vidro
        float2 spot = q - float2(-0.38, -0.45);
        plasma += float3(1.0) * exp(-dot(spot, spot) * 28.0) * 0.16;
        color = plasma * inside;
    }

    float outside = max(0.0, r - radius);
    float3 halo = palette(atan(p.y, p.x) / 6.28318 + time * 0.05 + 0.05);
    float flare = noise(float3(dir * 4.0, time * 1.4));
    color += halo * exp(-outside * (11.0 - energy * 5.0)) * (0.25 + flare * 0.5 * (0.4 + energy)) * (1.0 - inside);
    color *= 1.0 - smoothstep(0.82, 0.99, r);

    color = clamp(color, 0.0, 1.0);
    return float4(color, max(color.r, max(color.g, color.b)));
}
"""

@Composable
fun Singularity(mode: Mode, level: Float, paused: Boolean, modifier: Modifier = Modifier) {
    val energy by animateFloatAsState(
        targetValue = when (mode) {
            Mode.IDLE -> 0.12f
            Mode.LISTENING -> 0.55f + level * 0.45f
            Mode.THINKING -> 0.7f
            Mode.SPEAKING -> 0.9f
        },
        label = "energy"
    )
    val speed by rememberUpdatedState(if (mode == Mode.IDLE) 0.45f else 1.9f)
    // 24 fps parado e 45 fps em atividade, em vez dos 120 Hz da tela
    val frame by rememberUpdatedState(if (mode == Mode.IDLE) 40_000_000L else 21_000_000L)
    var time by remember { mutableFloatStateOf(0f) }

    // Integra a fase para mudar de velocidade sem saltos.
    // Escondida atrás da gaveta, não gasta GPU.
    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                if (now - last >= frame) {
                    // limitado: números grandes perdem precisão na GPU e a esfera "quebra"
                    time = (time + (now - last) / 1_000_000_000f * speed) % 2_000f
                    last = now
                }
            }
        }
    }

    val shader = remember { RuntimeShader(PLASMA) }
    val brush = remember { ShaderBrush(shader) }

    // Desenha com metade da resolução (um quarto dos pixels) e amplia: o plasma é suave.
    Canvas(modifier.halfResolution()) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("energy", energy)
        drawRect(brush)
    }
}

private fun Modifier.halfResolution() = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val small = measurable.measure(Constraints.fixed((width / 2).coerceAtLeast(1), (height / 2).coerceAtLeast(1)))
    layout(width, height) {
        small.placeWithLayer(0, 0) {
            scaleX = width.toFloat() / small.width
            scaleY = height.toFloat() / small.height
            transformOrigin = TransformOrigin(0f, 0f)
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }
}
