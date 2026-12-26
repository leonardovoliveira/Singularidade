package br.com.singularidade

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Reconhecimento de voz (chamar na thread principal) e fala em pt-BR. */
class Voice(
    private val context: Context,
    private val onLevel: (Float) -> Unit,
    private val onText: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onThinking: () -> Unit,
    private val onSpeechEnd: () -> Unit
) {
    private var recognizer: SpeechRecognizer? = null
    private var ready = false

    private val tts: TextToSpeech = TextToSpeech(context) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            setup()
        }
    }

    private fun setup() {
        tts.language = Locale("pt", "BR")
        tts.setPitch(0.85f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = onSpeechEnd()
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = onSpeechEnd()
        })
    }

    fun listen() {
        tts.stop()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Reconhecimento de voz indisponível neste aparelho.")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            it.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            )
        }
    }

    /** Para o microfone e a fala, por exemplo ao sair da tela inicial. */
    fun stop() {
        recognizer?.destroy()
        recognizer = null
        tts.stop()
    }

    fun speak(text: String) {
        if (!ready || tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "r") != TextToSpeech.SUCCESS) {
            onSpeechEnd()
        }
    }

    fun release() {
        stop()
        tts.shutdown()
    }

    private val listener = object : RecognitionListener {
        override fun onResults(results: Bundle) {
            val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (text == null) onError("Não entendi.") else onText(text)
        }

        override fun onError(error: Int) = onError(
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Não entendi."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sem conexão para reconhecer a voz."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permita o uso do microfone."
                else -> "Falha no reconhecimento ($error)."
            }
        )

        override fun onRmsChanged(rms: Float) = onLevel(((rms + 2f) / 12f).coerceIn(0f, 1f))
        override fun onEndOfSpeech() = onThinking()
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onPartialResults(partial: Bundle?) = Unit
        override fun onEvent(type: Int, params: Bundle?) = Unit
    }
}
