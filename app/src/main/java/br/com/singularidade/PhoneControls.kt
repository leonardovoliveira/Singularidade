package br.com.singularidade

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent

/** Ações no próprio celular. */
object PhoneControls {
    private fun audio(context: Context) = context.getSystemService(AudioManager::class.java)

    fun musicPlaying(context: Context): Boolean = audio(context).isMusicActive

    fun media(context: Context, action: MediaAction) {
        val code = when (action) {
            MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaAction.RESUME -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        audio(context).dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio(context).dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun volume(context: Context, up: Boolean, max: Boolean): Boolean = runCatching {
        val manager = audio(context)
        val stream = AudioManager.STREAM_MUSIC
        if (max) {
            manager.setStreamVolume(stream, manager.getStreamMaxVolume(stream), AudioManager.FLAG_SHOW_UI)
        } else {
            val direction = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            repeat(2) { manager.adjustStreamVolume(stream, direction, AudioManager.FLAG_SHOW_UI) }
        }
    }.isSuccess

    fun torch(context: Context, on: Boolean): Boolean = runCatching {
        val cameras = context.getSystemService(CameraManager::class.java)
        val id = cameras.cameraIdList.first {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        cameras.setTorchMode(id, on)
    }.isSuccess

    fun panel(context: Context, bluetooth: Boolean) = Apps.start(
        context,
        Intent(if (bluetooth) Settings.ACTION_BLUETOOTH_SETTINGS else Settings.Panel.ACTION_WIFI)
    )

    fun timer(context: Context, seconds: Int) = Apps.start(
        context,
        Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    )

    fun alarm(context: Context, hour: Int, minute: Int) = Apps.start(
        context,
        Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    )

    private fun search(packageName: String?, query: String) =
        Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .setPackage(packageName)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, query)

    /** O app aceita um pedido de "tocar tal música"? */
    fun canSearch(context: Context, app: AppInfo): Boolean =
        context.packageManager.resolveActivity(search(app.component.packageName, ""), 0) != null

    /** Abre o reprodutor e começa a tocar. [app] nulo deixa o Android escolher. */
    fun play(context: Context, app: AppInfo?, query: String): Boolean {
        val packageName = app?.component?.packageName
        val before = packageName?.let { MediaSessions.title(MediaSessions.of(context, it)) }.orEmpty()
        val asked = Apps.start(context, search(packageName, query))
        if (!asked && (app == null || !Apps.open(context, app))) return false
        if (packageName != null && MediaSessions.allowed(context)) {
            MediaSessions.ensurePlaying(context, packageName, query, before)
        } else if (query.isEmpty() || !asked) {
            // sem o acesso ao reprodutor, resta apertar "play" depois que o app carregar
            Handler(Looper.getMainLooper()).postDelayed({ media(context, MediaAction.RESUME) }, 3_000)
        }
        return true
    }
}
