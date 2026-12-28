package br.com.singularidade

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val cyan = Color(0xFF00E5FF)
private val violet = Color(0xFF8C33FF)
private val magenta = Color(0xFFFF26B3)
private val muted = Color(0xFF8A93B2)

/** O mesmo "vidro" do relógio. */
fun Modifier.glass(): Modifier {
    val shape = RoundedCornerShape(24.dp)
    return clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xFF0D1122), Color(0xFF07070D))))
        .border(
            1.dp,
            Brush.linearGradient(listOf(cyan.copy(alpha = 0.6f), violet.copy(alpha = 0.15f), magenta.copy(alpha = 0.5f))),
            shape
        )
}

@Composable
fun PlayerWidget(now: NowPlaying, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val controls = now.controller.transportControls
    Row(
        modifier.glass()
            .clickable(onClickLabel = "Abrir o reprodutor") { MediaSessions.open(context, now.controller) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val cover = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
        if (now.art != null) Image(now.art, null, cover, contentScale = ContentScale.Crop)
        else Box(cover.background(Brush.linearGradient(listOf(violet, cyan))))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(now.title, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(now.artist, color = muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MediaButton(if (now.playing) "Pausar" else "Tocar", { if (now.playing) controls.pause() else controls.play() }) {
            val w = size.width
            val h = size.height
            if (now.playing) {
                drawRect(Color.White, Offset(w * 0.2f, h * 0.1f), Size(w * 0.2f, h * 0.8f))
                drawRect(Color.White, Offset(w * 0.6f, h * 0.1f), Size(w * 0.2f, h * 0.8f))
            } else {
                drawPath(Path().apply { moveTo(w * 0.2f, h * 0.05f); lineTo(w * 0.95f, h * 0.5f); lineTo(w * 0.2f, h * 0.95f); close() }, Color.White)
            }
        }
        MediaButton("Próximo", {
            // podcasts e audiolivros às vezes só permitem avançar
            val canSkip = MediaSessions.supports(now.controller, android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT)
            if (canSkip) controls.skipToNext() else controls.fastForward()
        }) {
            val w = size.width
            val h = size.height
            drawPath(Path().apply { moveTo(w * 0.1f, h * 0.1f); lineTo(w * 0.72f, h * 0.5f); lineTo(w * 0.1f, h * 0.9f); close() }, cyan)
            drawRect(cyan, Offset(w * 0.74f, h * 0.1f), Size(w * 0.14f, h * 0.8f))
        }
    }
}

@Composable
private fun MediaButton(label: String, onClick: () -> Unit, draw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .semantics { contentDescription = label }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(18.dp), onDraw = draw)
    }
}

private val ptBr = Locale("pt", "BR")
private val dayFormat = DateTimeFormatter.ofPattern("EEE, d MMM", ptBr)
private val hourFormat = DateTimeFormatter.ofPattern("HH:mm")

private fun hour(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(hourFormat)

@Composable
fun CalendarWidget(events: List<Event>, allowed: Boolean, onPermission: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onPermission() }
    val today = LocalDate.now()

    Column(modifier.glass().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text(
            "AGENDA",
            color = cyan, fontSize = 11.sp, letterSpacing = 2.sp,
            modifier = Modifier.fillMaxWidth().clickable { Agenda.open(context, null) }.padding(bottom = 8.dp)
        )
        when {
            !allowed -> Text(
                "Toque para mostrar seus compromissos",
                color = muted, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth()
                    .clickable { permission.launch(Manifest.permission.READ_CALENDAR) }
                    .padding(vertical = 8.dp)
            )
            events.isEmpty() -> Text("Nada nos próximos dias", color = muted, fontSize = 13.sp)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(events) { event ->
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable { Agenda.open(context, event) }
                    ) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(Color(event.color).copy(alpha = 1f)))
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(
                                event.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Light,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            val day = when {
                                event.date <= today -> "Hoje"
                                event.date == today.plusDays(1) -> "Amanhã"
                                else -> event.date.format(dayFormat)
                            }
                            val time = if (event.allDay) "dia inteiro" else "${hour(event.begin)} – ${hour(event.end)}"
                            Text("$day · $time", color = muted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}
