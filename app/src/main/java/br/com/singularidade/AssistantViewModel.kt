package br.com.singularidade

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Mode { IDLE, LISTENING, THINKING, SPEAKING }

class AssistantViewModel(app: Application) : AndroidViewModel(app) {
    var mode by mutableStateOf(Mode.IDLE)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var heard by mutableStateOf("")
        private set
    var reply by mutableStateOf("")
        private set
    var apps by mutableStateOf<List<AppInfo>>(emptyList())
        private set
    var drawerOpen by mutableStateOf(false)

    val settings = Settings(app)
    private var request: Job? = null

    private val voice = Voice(
        context = app,
        onLevel = { level = it },
        onText = ::handle,
        onError = ::answer,
        onThinking = { mode = Mode.THINKING },
        onSpeechEnd = { viewModelScope.launch { if (mode == Mode.SPEAKING) mode = Mode.IDLE } }
    )

    fun refreshApps() {
        viewModelScope.launch { apps = Apps.load(getApplication()) }
    }

    fun listen() {
        request?.cancel()
        heard = ""
        reply = ""
        mode = Mode.LISTENING
        voice.listen()
    }

    fun pause() {
        voice.stop()
        if (mode != Mode.THINKING) mode = Mode.IDLE
    }

    private fun handle(text: String) {
        heard = text
        mode = Mode.THINKING
        val context = getApplication<Application>()
        when (val command = Commands.parse(text)) {
            is Command.OpenApp -> {
                val app = Commands.matchApp(command.name, apps) { it.label }
                if (app != null) {
                    answer("Abrindo ${app.label}.")
                    Apps.open(context, app)
                } else {
                    // pode ser um dispositivo: "abrir a cortina"
                    askHome(command.original)
                }
            }
            is Command.Calculate -> {
                val format = DecimalFormat("#,##0.######", DecimalFormatSymbols(Locale("pt", "BR")))
                answer("O resultado é ${format.format(command.result)}.")
            }
            is Command.Search -> {
                answer("Pesquisando ${command.query}.")
                Apps.search(context, command.query)
            }
            Command.Time -> answer("São " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) + ".")
            is Command.Home -> askHome(command.text)
        }
    }

    private fun askHome(text: String) {
        request = viewModelScope.launch { answer(HomeAssistant.ask(settings, text)) }
    }

    private fun answer(text: String) {
        level = 0f
        reply = text
        mode = Mode.SPEAKING
        voice.speak(text)
    }

    override fun onCleared() = voice.release()
}
