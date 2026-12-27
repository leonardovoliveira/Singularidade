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
    var micReady by mutableStateOf(false)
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
        onReady = { micReady = true },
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
        micReady = false
        voice.listen()
    }

    fun pause() {
        // ao abrir um app, deixa a frase terminar
        if (mode == Mode.SPEAKING) return
        voice.stop()
        if (mode != Mode.THINKING) mode = Mode.IDLE
    }

    private fun handle(alternatives: List<String>) {
        // entre as hipóteses do reconhecimento, prefere a que é um comando conhecido
        val text = alternatives.firstOrNull {
            when (val c = Commands.parse(it)) {
                is Command.OpenApp -> Commands.matchApp(c.name, apps) { app -> app.label } != null
                is Command.Home -> Commands.exactApp(c.text, apps) { app -> app.label } != null
                else -> true
            }
        } ?: alternatives.first()
        heard = text
        mode = Mode.THINKING
        val context = getApplication<Application>()
        when (val command = Commands.parse(text)) {
            is Command.OpenApp -> {
                val app = Commands.matchApp(command.name, apps) { it.label }
                // sem app com esse nome, pode ser um dispositivo: "abrir a cortina"
                if (app != null) open(app)
                else askHome(command.original, "Não encontrei um app chamado ${command.name}.")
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
            is Command.Home -> {
                val app = Commands.exactApp(command.text, apps) { it.label }
                if (app != null) open(app) else askHome(command.text)
            }
        }
    }

    private fun open(app: AppInfo) {
        answer(listOf("Abrindo ${app.label}.", "Claro, abrindo ${app.label}.", "É pra já.").random())
        Apps.open(getApplication(), app)
    }

    private fun askHome(text: String, otherwise: String? = null) {
        request = viewModelScope.launch {
            val result = HomeAssistant.ask(settings, text)
            answer(if (result.understood || otherwise == null) result.text else otherwise)
        }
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
