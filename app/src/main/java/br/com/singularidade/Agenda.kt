package br.com.singularidade

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.provider.CalendarContract.Instances
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class Event(val id: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean, val color: Int) {
    /** Eventos de dia inteiro são gravados em UTC. */
    val date: LocalDate
        get() = Instant.ofEpochMilli(begin).atZone(if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()).toLocalDate()
}

/** Compromissos dos calendários sincronizados no aparelho (inclui o Google Agenda). */
object Agenda {
    fun allowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    suspend fun load(context: Context): List<Event> = withContext(Dispatchers.IO) {
        if (!allowed(context)) return@withContext emptyList()
        val now = System.currentTimeMillis()
        val uri = Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uri, now - 86_400_000)
        ContentUris.appendId(uri, now + 14 * 86_400_000L)
        val today = LocalDate.now()
        val events = mutableListOf<Event>()
        runCatching {
            context.contentResolver.query(
                uri.build(),
                arrayOf(
                    Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END,
                    Instances.ALL_DAY, Instances.DISPLAY_COLOR
                ),
                "${Instances.VISIBLE} = 1", null, "${Instances.BEGIN} ASC"
            )?.use {
                while (it.moveToNext() && events.size < 20) {
                    val event = Event(
                        it.getLong(0), it.getString(1) ?: "(sem título)", it.getLong(2), it.getLong(3),
                        it.getInt(4) != 0, it.getInt(5)
                    )
                    val over = if (event.allDay) event.date < today else event.end <= now
                    if (!over) events += event
                }
            }
        }
        events
    }

    fun open(context: Context, event: Event?) = Apps.start(
        context,
        Intent(
            Intent.ACTION_VIEW,
            if (event != null) ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id)
            else ContentUris.withAppendedId(CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build(), System.currentTimeMillis())
        )
    )
}
