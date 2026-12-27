package br.com.singularidade

import android.Manifest
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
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

class Choice(val label: String, val select: () -> Unit)
class Choices(val title: String, val items: List<Choice>)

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
    var weather by mutableStateOf<Weather?>(null)
        private set
    private var weatherTime = 0L
    private var weatherJob: Job? = null
    private var appsJob: Job? = null
    var choices by mutableStateOf<Choices?>(null)
    var permissionRequest by mutableStateOf<Array<String>?>(null)
    private var waitingPermission: String? = null
    private var afterSpeech: (() -> Unit)? = null

    val settings = Settings(app)
    private var request: Job? = null

    private var resumed = false
    /** Escuta contínua: vale até bloquear a tela ou dizer "parar". */
    var session by mutableStateOf(false)
        private set
    private var failures = 0
    private var settingsOpen = false
    var captions by mutableStateOf(false)
        private set
    var diagnosis by mutableStateOf("")
        private set

    private val voice: Voice = Voice(
        context = app,
        settings = settings,
        onLevel = { level = it },
        onText = ::handle,
        onReady = { micReady = true },
        onError = ::recognitionFailed,
        onSilence = ::silence,
        onThinking = { if (mode == Mode.LISTENING) mode = Mode.THINKING },
        onSpeechEnd = ::speechEnded,
        onGreetingEnd = { if (mode == Mode.LISTENING) startRecognition() }
    )

    private val wakeWord: WakeWord = WakeWord(app, onReady = ::updateWake, onWake = ::wake)

    /** A palavra de ativação só é ouvida com a launcher na tela e o assistente parado. */
    fun updateWake() {
        val allowed = getApplication<Application>().checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (resumed && allowed && settings.wakeEnabled && !session && currentMode == Mode.IDLE) wakeWord.start()
        else wakeWord.stop()
    }

    fun setResumed(value: Boolean) {
        resumed = value
        updateWake()
        resumeSession()
        if (value) refreshWeather()
    }

    /** No máximo a cada 10 minutos; o último valor vale por até uma hora. */
    private fun refreshWeather(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (force) weatherJob?.cancel()
        else if (weatherJob?.isActive == true || (weather != null && now - weatherTime < 600_000)) return
        weatherJob = viewModelScope.launch {
            val result = HomeAssistant.weather(settings)
            if (result != null) {
                weather = result
                weatherTime = SystemClock.elapsedRealtime()
            } else if (force || SystemClock.elapsedRealtime() - weatherTime > 3_600_000) {
                weather = null
            }
        }
    }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = endSession()
    }

    init {
        captions = settings.captions
        ContextCompat.registerReceiver(
            app, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun endSession() {
        session = false
        afterSpeech = null
        choices = null
        request?.cancel()
        voice.stop()
        mode = Mode.IDLE
    }

    private fun resumeSession() {
        if (!session || !resumed || settingsOpen || choices != null || mode != Mode.IDLE) return
        mode = Mode.LISTENING
        startRecognition()
    }

    private fun silence() {
        failures = 0
        if (mode != Mode.LISTENING && mode != Mode.THINKING) return
        if (!session) return answer("Não entendi.")
        mode = Mode.IDLE
        resumeSession()
    }

    private fun recognitionFailed(message: String) {
        // desiste depois de três falhas seguidas, para não ficar em repetição
        if (session && ++failures < 3) {
            mode = Mode.IDLE
            resumeSession()
        } else {
            session = false
            answer(message)
        }
    }

    fun openSettings() {
        settingsOpen = true
        diagnosis = ""
        voice.stop()
        mode = Mode.IDLE
    }

    fun closeSettings() {
        settingsOpen = false
        captions = settings.captions
        if (!settings.continuous) session = false
        refreshWeather(force = true)
        updateWake()
        resumeSession()
    }

    fun testConnection() {
        diagnosis = "Testando…"
        viewModelScope.launch {
            val context = getApplication<Application>()
            val contacts =
                if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
                    "Contatos com telefone: ${Phone.contacts(context).size}"
                else "Contatos: sem permissão."
            diagnosis = HomeAssistant.test(settings) + "\n" + contacts
        }
    }

    fun dismissChoices() {
        choices = null
        resumeSession()
    }

    fun nextVoice() = voice.nextVoice()

    fun refreshApps() {
        appsJob?.cancel()
        appsJob = viewModelScope.launch { apps = Apps.load(getApplication()) }
    }

    fun listen() {
        session = settings.continuous
        failures = 0
        prepare()
        startRecognition()
    }

    private fun wake() {
        session = settings.continuous
        failures = 0
        prepare()
        voice.greet()
    }

    private fun speechEnded() {
        if (mode != Mode.SPEAKING) return
        mode = Mode.IDLE
        val action = afterSpeech
        afterSpeech = null
        if (action != null) action() else resumeSession()
    }

    private fun prepare() {
        request?.cancel()
        afterSpeech = null // tocar de novo cancela uma ligação anunciada
        choices = null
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
        choices = null
        voice.stop()
        if (mode != Mode.THINKING) mode = Mode.IDLE
    }

    private fun handle(alternatives: List<String>) {
        // entre as hipóteses do reconhecimento, prefere a que é um comando conhecido
        val text = alternatives.firstOrNull {
            when (val c = Commands.parse(it)) {
                is Command.OpenApp -> findApp(c.name) != null
                is Command.Home -> Commands.exactApp(c.text, apps) { app -> app.label } != null
                else -> true
            }
        } ?: alternatives.first()
        heard = text
        failures = 0
        mode = Mode.THINKING
        val context = getApplication<Application>()
        when (val command = Commands.parse(text)) {
            is Command.OpenApp -> {
                val app = findApp(command.name)
                when {
                    app != null -> open(app)
                    command.saidApp -> suggest(command.name)
                    // pode ser um dispositivo: "abrir a cortina"
                    else -> request = viewModelScope.launch {
                        val result = HomeAssistant.ask(settings, command.original)
                        // a IA responde mesmo sem achar nada; só vale se for ação na casa
                        if (result.acted) answer(result.text) else suggest(command.name)
                    }
                }
            }
            is Command.Call -> call(command.target, text)
            Command.Sleep -> {
                session = false
                answer("Até logo.")
            }
            is Command.Play ->
                if (Apps.play(context, command.query)) answer("Colocando pra tocar.")
                else answer("Não achei um app de música que aceite esse pedido.")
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

    private fun findApp(name: String): AppInfo? {
        val learned = settings.appFor(Commands.key(name))
        return apps.firstOrNull { it.component.flattenToString() == learned }
            ?: Commands.matchApp(name, apps) { it.label }
    }

    private fun suggest(name: String) {
        val options = Commands.similar(name, apps, { it.label }).map { app ->
            Choice(app.label) {
                settings.learn(Commands.key(name), app.component.flattenToString())
                open(app)
            }
        }
        choices = Choices("Qual app é \"$name\"?", options)
        answer("Não achei esse app. Toque no certo que eu aprendo.")
    }

    private fun call(target: String, spoken: String) {
        val context = getApplication<Application>()
        val needed = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
            .filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty() && waitingPermission == null) {
            waitingPermission = spoken
            mode = Mode.IDLE
            permissionRequest = needed.toTypedArray()
            return
        }
        // um número ditado: "ligar para 99999 1234"
        // número ditado abre o discador para conferir, em vez de ligar sozinho
        if (target.all { it.isDigit() || it in " -+()" }) return dial(target, target, confirm = true)
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return answer("Preciso de acesso aos contatos para ligar.")
        }
        request = viewModelScope.launch {
            val contacts = Phone.contacts(context)
            val found = Commands.matchContacts(target, contacts) { it.name }
            val options = found.ifEmpty { Commands.similarContacts(target, contacts, { it.name }) }
            when {
                contacts.isEmpty() -> answer("Não consegui ler nenhum contato. Verifique a permissão do app.")
                found.size == 1 -> dial(found[0].name, found[0].number)
                options.isEmpty() -> answer("Não encontrei $target entre os ${contacts.size} contatos.")
                else -> {
                    choices = Choices("Ligar para quem?", options.take(8).map {
                        Choice("${it.name}\n${it.number}") { dial(it.name, it.number) }
                    })
                    answer("Toque no contato que você quer.")
                }
            }
        }
    }

    private fun dial(name: String, number: String, confirm: Boolean = false) {
        afterSpeech = { Phone.call(getApplication(), number, confirm) }
        answer(if (confirm) "Confira o número e toque em ligar." else "Ligando para $name.")
    }

    /** Continua o pedido depois da resposta à permissão. */
    fun permissionResult() {
        permissionRequest = null
        val spoken = waitingPermission ?: return
        val command = Commands.parse(spoken)
        if (command is Command.Call) call(command.target, spoken)
        waitingPermission = null
    }

    fun choose(choice: Choice) {
        choices = null
        choice.select()
    }

    private fun open(app: AppInfo) {
        answer(listOf("Abrindo ${app.label}.", "Claro, abrindo ${app.label}.", "É pra já.").random())
        Apps.open(getApplication(), app)
    }

    private fun askHome(text: String) {
        request = viewModelScope.launch { answer(HomeAssistant.ask(settings, text).text) }
    }

    private fun answer(text: String) {
        level = 0f
        reply = text
        mode = Mode.SPEAKING
        voice.speak(text)
    }

    override fun onCleared() {
        getApplication<Application>().unregisterReceiver(screenOff)
        wakeWord.release()
        voice.release()
    }
}
