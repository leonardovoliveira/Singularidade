package br.com.singularidade

import android.content.Context
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/** Escuta "Sexta-feira" no próprio aparelho (Vosk), sem enviar áudio para a internet. */
class WakeWord(context: Context, private val onReady: () -> Unit, private val onWake: () -> Unit) {
    /** Modelo de voz em português, compartilhado com a interrupção por voz. */
    var model: Model? = null
        private set
    private var recognizer: Recognizer? = null
    private var service: SpeechService? = null

    init {
        StorageService.unpack(
            context, "model-pt", "model",
            { loaded: Model -> model = loaded; onReady() },
            { _ -> } // sem o modelo, o toque continua funcionando
        )
    }

    /** O chamador garante a permissão de microfone. */
    fun start() {
        val loaded = model ?: return
        if (service != null) return
        runCatching {
            val rec = Recognizer(loaded, 16_000f, """["sexta feira", "sexta-feira", "[unk]"]""")
            recognizer = rec
            service = SpeechService(rec, 16_000f).also { it.startListening(Listener(it)) }
        }.onFailure { stop() }
    }

    fun release() {
        stop()
        model?.close()
        model = null
    }

    /** Libera o microfone. */
    fun stop() {
        val current = service
        service = null
        current?.stop()
        current?.shutdown()
        recognizer?.close()
        recognizer = null
    }

    private inner class Listener(private val owner: SpeechService) : RecognitionListener {
        private fun check(json: String?, key: String) {
            if (json == null || service !== owner) return
            val text = Commands.plain(JSONObject(json).optString(key)).replace('-', ' ')
            if (text.contains("sexta feira")) {
                stop()
                onWake()
            }
        }

        override fun onPartialResult(hypothesis: String?) = check(hypothesis, "partial")
        override fun onResult(hypothesis: String?) = check(hypothesis, "text")
        override fun onFinalResult(hypothesis: String?) = Unit
        override fun onError(exception: Exception?) {
            if (service === owner) stop()
        }
        override fun onTimeout() = Unit
    }
}
