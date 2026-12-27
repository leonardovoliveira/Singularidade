package br.com.singularidade

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val cyan = Color(0xFF00E5FF)
private val violet = Color(0xFF8C33FF)
private val magenta = Color(0xFFFF26B3)
private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("pt", "BR"))

/** Relógio, data e clima em um cartão de "vidro" com as cores da esfera. */
@Composable
fun ClockWidget(weather: Weather?, modifier: Modifier = Modifier) {
    var clock by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    // só redesenha quando o texto muda (uma vez por minuto)
    LaunchedEffect(Unit) {
        while (true) {
            val now = LocalDateTime.now()
            clock = now.format(clockFormat)
            date = now.format(dateFormat).uppercase(Locale("pt", "BR"))
            delay(1_000)
        }
    }
    val shape = RoundedCornerShape(28.dp)

    Row(
        modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(Brush.linearGradient(listOf(Color(0xFF0D1122), Color(0xFF07070D))), shape)
            .border(
                1.dp,
                Brush.linearGradient(listOf(cyan.copy(alpha = 0.6f), violet.copy(alpha = 0.15f), magenta.copy(alpha = 0.5f))),
                shape
            )
            .padding(horizontal = 22.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                clock,
                style = TextStyle(
                    brush = Brush.horizontalGradient(listOf(Color.White, Color(0xFF9FE9FF), Color(0xFFC3A6FF))),
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Thin
                ),
                maxLines = 1
            )
            Text(date, color = Color(0xFF8A93B2), fontSize = 11.sp, letterSpacing = 1.5.sp)
        }
        Box(
            Modifier
                .padding(horizontal = 16.dp)
                .width(1.dp)
                .fillMaxHeight()
                .background(Brush.verticalGradient(listOf(Color.Transparent, violet, Color.Transparent)))
        )
        Column(Modifier.widthIn(max = 110.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (weather == null) {
                Text("Clima\nindisponível", color = Color(0xFF5C6480), fontSize = 12.sp)
            } else {
                WeatherIcon(weather.condition, Modifier.size(32.dp))
                Text("${weather.temperature.roundToInt()}°", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Light)
                Text(weather.label, color = Color(0xFF8A93B2), fontSize = 11.sp)
                weather.humidity?.let { Text("Umidade $it%", color = Color(0xFF5C6480), fontSize = 10.sp) }
            }
        }
    }
}

/** Ícones em traço fino, sem emojis. */
@Composable
private fun WeatherIcon(condition: String, modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        val line = 1.6f * u
        fun stroke(x1: Float, y1: Float, x2: Float, y2: Float, color: Color) =
            drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), line, StrokeCap.Round)

        fun cloud(dy: Float) {
            stroke(6f, 16f + dy, 18f, 16f + dy, cyan)
            fun arc(x: Float, y: Float, r: Float, start: Float, sweep: Float) = drawArc(
                cyan, start, sweep, false,
                topLeft = Offset((x - r) * u, (y - r + dy) * u), size = Size(2 * r * u, 2 * r * u),
                style = androidx.compose.ui.graphics.drawscope.Stroke(line, cap = StrokeCap.Round)
            )
            arc(6f, 13f, 3f, 90f, 180f)
            arc(11.5f, 10.5f, 4.5f, 185f, 150f)
            arc(17f, 12.5f, 3.5f, 250f, 200f)
        }

        when (condition) {
            "sunny" -> {
                drawCircle(Color(0xFFFFB347), 4.5f * u, center, style = androidx.compose.ui.graphics.drawscope.Stroke(line))
                for (i in 0 until 8) {
                    val a = i * 0.785398f
                    stroke(12 + 7.5f * cos(a), 12 + 7.5f * sin(a), 12 + 10f * cos(a), 12 + 10f * sin(a), Color(0xFFFFB347))
                }
            }
            "clear-night" -> {
                drawCircle(violet, 7f * u, center)
                drawCircle(Color(0xFF0A0C17), 6f * u, Offset(15f * u, 9.5f * u))
            }
            "rainy", "pouring", "lightning-rainy" -> {
                cloud(-3f)
                for (x in listOf(8f, 12f, 16f)) stroke(x, 16f, x - 1.5f, 20f, violet)
            }
            "lightning" -> {
                cloud(-3f)
                stroke(13f, 14f, 10f, 18f, magenta)
                stroke(10f, 18f, 13f, 18f, magenta)
                stroke(13f, 18f, 11f, 22f, magenta)
            }
            "fog", "windy", "windy-variant" -> for ((i, y) in listOf(8f, 12f, 16f).withIndex()) {
                stroke(4f + i, y, 19f - i, y, cyan)
            }
            "snowy", "snowy-rainy", "hail" -> {
                cloud(-3f)
                for (x in listOf(8f, 12f, 16f)) drawCircle(Color.White, u, Offset(x * u, 19f * u))
            }
            else -> cloud(0f)
        }
    }
}
