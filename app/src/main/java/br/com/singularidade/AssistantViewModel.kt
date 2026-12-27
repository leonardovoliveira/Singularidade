package br.com.singularidade

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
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
    private var currentMode by mutableStateOf(Mode.IDLE)
    var mode: Mode
        get() = currentMode
        private set(value) {
            currentMode = value
            updateWake()
        }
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

    private var resumed = false

    private val voice: Voice = Voice(
        context = app,
        settings = settings,
        onLevel = { level = it },
        onText = ::handle,
        onError = ::answer,
        onThinking = { mode = Mode.THINKING },
        onSpeechEnd = { if (mode == Mode.SPEAKING) mode = Mode.IDLE },
        onGreetingEnd = { if (mode == Mode.LISTENING) startRecognition() }
    )

    private val wakeWord: WakeWord = WakeWord(app, onReady = ::updateWake, onWake = ::wake)

    /** A palavra de ativação só é ouvida com a launcher na tela e o assistente parado. */
    fun updateWake() {
        val allowed = getApplication<Application>().checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (resumed && allowed && settings.wakeEnabled && currentMode == Mode.IDLE) wakeWord.start()
        else wakeWord.stop()
    }

    fun setResumed(value: Boolean) {
        resumed = value
        updateWake()
    }

    fun nextVoice() = voice.nextVoice()

    fun refreshApps() {
        viewModelScope.launch { apps = Apps.load(getApplication()) }
    }

    fun listen() {
        prepare()
        startRecognition()
    }

    private fun wake() {
        prepare()
        voice.greet()
    }

    private fun prepare() {
        request?.cancel()
        heard = ""
        reply = ""
        mode = Mode.LISTENING
    }

    private fun startRecognition() {
        voice.listen()
    }

    fun pause() {
        // ao abrir um app, deixa a frase terminar
        if (mode == Mode.SPEAKING) return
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
                    answer(listOf("Abrindo ${app.label}.", "Claro, abrindo ${app.label}.", "É pra já.").random())
                    Apps.open(context, app)
                } else {
                    // pode ser um dispositivo: "abrir a cortina"
                    askHome(command.original)
                }
            }
            is Command.Calculate -> {
                val format = DecimalFormat("#,##0.######", DecimalFormatSymbols(Locale("pt", "BR")))
                answer("Dá ${format.format(command.result)}.")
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

    override fun onCleared() {
        wakeWord.stop()
        voice.release()
    }
}
