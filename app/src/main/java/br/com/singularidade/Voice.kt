package br.com.singularidade

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice as TtsVoice
import java.util.Locale

/** Reconhecimento de voz (chamar na thread principal) e fala em pt-BR. */
class Voice(
    private val context: Context,
    private val settings: Settings,
    private val onLevel: (Float) -> Unit,
    private val onText: (List<String>) -> Unit,
    private val onReady: () -> Unit,
    private val onError: (String) -> Unit,
    private val onSilence: () -> Unit,
    private val onThinking: () -> Unit,
    private val onSpeechEnd: () -> Unit,
    private val onGreetingEnd: () -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var retried = false
    private var ready = false
    private var chosen: TtsVoice? = null
    private var lastText = ""

    // Vozes do Google: as online soam mais naturais; as do aparelho ficam de reserva.
    private val tts: TextToSpeech = TextToSpeech(context, { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            setup()
        }
    }, "com.google.android.tts")

    private fun setup() {
        tts.language = Locale("pt", "BR")
        tts.setPitch(1.0f)
        tts.setSpeechRate(1.05f)
        val available = voices()
        chosen = available.firstOrNull { it.name == settings.voice } ?: available.firstOrNull()
        chosen?.let {
            tts.voice = it
            settings.voice = it.name // a mesma voz nas próximas vezes
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) {
                main.post { finished(id) }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                main.post { failed(id) }
            }
        })
    }

    /** Sem internet, a voz online falha: repete com uma voz do aparelho. */
    private fun failed(id: String?) {
        val local = voices().firstOrNull { !it.isNetworkConnectionRequired }
        if (id != null && !id.endsWith(RETRY) && local != null && tts.voice?.isNetworkConnectionRequired == true) {
            tts.voice = local
            if (tts.speak(lastText, TextToSpeech.QUEUE_FLUSH, null, id + RETRY) == TextToSpeech.SUCCESS) return
        }
        finished(id)
    }

    private fun finished(id: String?) {
        if (id?.startsWith(GREETING) == true) onGreetingEnd() else onSpeechEnd()
    }

    /** Vozes pt-BR instaladas; as online (mais naturais) primeiro. */
    private fun voices(): List<TtsVoice> = runCatching {
        tts.voices.orEmpty()
            .filter {
                it.locale.language == "pt" && it.locale.country == "BR" &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
            }
            .sortedWith(
                compareByDescending<TtsVoice> { it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
                    .thenBy { it.name }
            )
    }.getOrDefault(emptyList())

    /** Passa para a próxima voz, salva e toca uma amostra. */
    fun nextVoice() {
        val available = voices()
        if (!ready || available.isEmpty()) return
        val index = (available.indexOfFirst { it.name == chosen?.name } + 1) % available.size
        chosen = available[index]
        tts.voice = available[index]
        settings.voice = available[index].name
        speak("Oi, eu sou a Sexta-feira. Esta é a voz ${index + 1} de ${available.size}.")
    }

    fun listen() {
        tts.stop()
        main.removeCallbacksAndMessages(null)
        retried = false
        // pequena espera para o microfone ser liberado
        main.postDelayed(::start, 250)
    }

    private fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Reconhecimento de voz indisponível neste aparelho.")
            return
        }
        val current = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        current.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        )
    }

    private fun discard() {
        recognizer?.destroy()
        recognizer = null
    }

    /** Para o microfone e a fala, por exemplo ao sair da tela inicial. */
    fun stop() {
        main.removeCallbacksAndMessages(null)
        discard()
        tts.stop()
    }

    fun greet() = say(listOf("Pois não?", "Oi, pode falar.", "Estou ouvindo.").random(), GREETING)

    fun speak(text: String) = say(text, "reply")

    private fun say(text: String, id: String) {
        lastText = text
        // volta para a voz escolhida, caso a anterior tenha usado a reserva
        chosen?.let { if (ready && tts.voice?.name != it.name) tts.voice = it }
        if (!ready || tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) {
            main.post { finished(id) }
        }
    }

    /** Cala a resposta atual. */
    fun hush() {
        tts.stop()
    }

    fun release() {
        stop()
        tts.shutdown()
    }

    private val listener = object : RecognitionListener {
        override fun onResults(results: Bundle) {
            val texts = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            if (texts.isEmpty()) onError("Não entendi.") else onText(texts)
        }

        override fun onError(error: Int) {
            // ocupado (8) ou serviço desconectado (11): recria e tenta mais uma vez
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED) {
                discard()
                if (!retried) {
                    retried = true
                    main.postDelayed(::start, 500)
                    return
                }
            }
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                onSilence()
                return
            }
            this@Voice.onError(
                when (error) {
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sem conexão para reconhecer a voz."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permita o uso do microfone."
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "O português não está disponível no reconhecimento de voz."
                    else -> "Falha no reconhecimento ($error)."
                }
            )
        }

        override fun onRmsChanged(rms: Float) = onLevel(((rms + 2f) / 12f).coerceIn(0f, 1f))
        override fun onEndOfSpeech() = onThinking()
        override fun onReadyForSpeech(params: Bundle?) = onReady()
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onPartialResults(partial: Bundle?) = Unit
        override fun onEvent(type: Int, params: Bundle?) = Unit
    }

    private companion object {
        const val GREETING = "greeting"
        const val RETRY = "-local"
    }
}
