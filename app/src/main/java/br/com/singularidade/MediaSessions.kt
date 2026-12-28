package br.com.singularidade

import android.app.ActivityOptions
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Existe só para o Android permitir ver e controlar os reprodutores.
 * De propósito, não lê nenhuma notificação.
 */
class MediaListener : NotificationListenerService()

class NowPlaying(
    val title: String,
    val artist: String,
    val art: ImageBitmap?,
    val playing: Boolean,
    val controller: MediaController
)

object MediaSessions {
    private fun component(context: Context) = ComponentName(context, MediaListener::class.java)

    fun allowed(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(component(context))

    fun askAccess(context: Context) = Apps.start(
        context,
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(context).flattenToString())
    )

    fun list(context: Context): List<MediaController> = runCatching {
        context.getSystemService(MediaSessionManager::class.java).getActiveSessions(component(context))
    }.getOrDefault(emptyList())

    fun of(context: Context, packageName: String): MediaController? =
        list(context).firstOrNull { it.packageName == packageName }

    fun isPlaying(controller: MediaController?): Boolean = controller?.playbackState?.state.let {
        it == PlaybackState.STATE_PLAYING || it == PlaybackState.STATE_BUFFERING
    }

    fun title(controller: MediaController?): String =
        controller?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()

    fun supports(controller: MediaController, action: Long): Boolean =
        (controller.playbackState?.actions ?: 0L) and action != 0L

    /** Abre a tela do reprodutor. */
    fun open(context: Context, controller: MediaController) {
        val opened = controller.sessionActivity?.let { pending ->
            runCatching {
                val options = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                )
                pending.send(context, 0, null, null, null, null, options.toBundle())
            }.isSuccess
        } ?: false
        if (!opened) {
            context.packageManager.getLaunchIntentForPackage(controller.packageName)?.let { Apps.start(context, it) }
        }
    }

    /**
     * Depois de abrir o app, garante que a reprodução começou: pede a busca pela
     * sessão de mídia e aperta "play" se o app só tiver carregado.
     */
    fun ensurePlaying(context: Context, packageName: String, query: String, titleBefore: String) {
        val handler = Handler(Looper.getMainLooper())
        var attempt = 0
        var searched = false
        val step = object : Runnable {
            override fun run() {
                attempt++
                val controller = of(context, packageName)
                if (controller != null) {
                    val playing = isPlaying(controller)
                    // já toca o que foi pedido
                    if (playing && (query.isEmpty() || title(controller) != titleBefore)) return
                    val canSearch = supports(controller, PlaybackState.ACTION_PLAY_FROM_SEARCH)
                    if (query.isNotEmpty() && !searched && attempt >= 3 && canSearch) {
                        searched = true
                        controller.transportControls.playFromSearch(query, null)
                    } else if (!playing && (query.isEmpty() || (searched && attempt >= 6))) {
                        controller.transportControls.play()
                    }
                }
                if (attempt < 12) handler.postDelayed(this, 1_000)
            }
        }
        handler.postDelayed(step, 1_000)
    }
}

/** Acompanha o que está tocando enquanto a launcher está na tela. */
class MediaMonitor(private val context: Context, private val onChange: (NowPlaying?) -> Unit) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var controllers: List<MediaController> = emptyList()
    private var listening = false
    private var artKey = ""
    private var art: ImageBitmap? = null

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() = watch(MediaSessions.list(context))
    }

    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }

    fun start() {
        stop()
        if (!MediaSessions.allowed(context)) return onChange(null)
        listening = runCatching {
            manager.addOnActiveSessionsChangedListener(
                sessions, ComponentName(context, MediaListener::class.java), handler
            )
        }.isSuccess
        watch(MediaSessions.list(context))
    }

    fun stop() {
        if (listening) manager.removeOnActiveSessionsChangedListener(sessions)
        listening = false
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = emptyList()
    }

    private fun watch(list: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = list
        list.forEach { it.registerCallback(callback, handler) }
        publish()
    }

    private fun publish() {
        val controller = controllers.firstOrNull { MediaSessions.isPlaying(it) }
            ?: controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED }
        val metadata = controller?.metadata
        val title = MediaSessions.title(controller)
        if (controller == null || title.isEmpty()) return onChange(null)
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
        val key = "${controller.packageName}|$title|$artist"
        if (key != artKey || art == null) {
            artKey = key
            val bitmap = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            art = bitmap?.let { Bitmap.createScaledBitmap(it, 144, 144, true).asImageBitmap() }
        }
        onChange(NowPlaying(title, artist, art, MediaSessions.isPlaying(controller), controller))
    }
}
