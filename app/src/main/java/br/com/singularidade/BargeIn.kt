package br.com.singularidade

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Ouve enquanto o assistente fala, com cancelamento de eco, tudo no aparelho.
 * Se a pessoa começar a falar, avisa para interromper a resposta.
 */
class BargeIn(private val onInterrupt: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var worker: Thread? = null
    @Volatile
    private var current = 0

    /** O chamador garante a permissão de microfone. */
    fun start(model: Model, reply: String, keywordsOnly: Boolean) {
        stop()
        val id = current
        worker = Thread { listen(id, model, reply, keywordsOnly) }.also { it.start() }
    }

    fun stop() {
        current++
        worker?.join(300) // libera o microfone antes do próximo uso
        worker = null
    }

    @SuppressLint("MissingPermission")
    private fun listen(id: Int, model: Model, reply: String, keywordsOnly: Boolean) {
        var record: AudioRecord? = null
        var echo: AcousticEchoCanceler? = null
        var noise: NoiseSuppressor? = null
        var recognizer: Recognizer? = null
        runCatching {
            val rate = 16_000
            val minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val audio = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, rate)
            )
            record = audio
            check(audio.state == AudioRecord.STATE_INITIALIZED)
            echo = AcousticEchoCanceler.create(audio.audioSessionId)?.apply { enabled = true }
            noise = NoiseSuppressor.create(audio.audioSessionId)?.apply { enabled = true }
            val speech = Recognizer(model, rate.toFloat())
            recognizer = speech
            audio.startRecording()
            val buffer = ShortArray(rate / 10)
            while (id == current) {
                val count = audio.read(buffer, 0, buffer.size)
                if (count <= 0) break
                val finished = speech.acceptWaveForm(buffer, count)
                val json = if (finished) speech.result else speech.partialResult
                val heard = JSONObject(json).optString(if (finished) "text" else "partial")
                if (Commands.interrupts(heard, reply, keywordsOnly)) {
                    main.post { if (id == current) onInterrupt() }
                    break
                }
            }
        }
        runCatching { record?.stop() }
        record?.release()
        echo?.release()
        noise?.release()
        recognizer?.close()
    }
}
