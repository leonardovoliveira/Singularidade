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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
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
            if (value != Mode.SPEAKING) bargeIn.stop()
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
    var homePageReset by mutableIntStateOf(0)
        private set

    fun returnHome() {
        drawerOpen = false
        homePageReset++
    }
    var weather by mutableStateOf<Weather?>(null)
        private set
    private var weatherTime = 0L
    private var weatherJob: Job? = null
    private var appsJob: Job? = null
    var nowPlaying by mutableStateOf<NowPlaying?>(null)
        private set
    var events by mutableStateOf<List<Event>>(emptyList())
        private set
    var calendarAllowed by mutableStateOf(false)
        private set
    private var eventsJob: Job? = null
    private val media = MediaMonitor(app) { nowPlaying = it }
    var choices by mutableStateOf<Choices?>(null)
    var permissionRequest by mutableStateOf<Array<String>?>(null)
    private var waitingPermission: String? = null
    private var afterSpeech: (() -> Unit)? = null

    val settings = Settings(app)
    private var request: Job? = null
    /** Pedido sensível esperando o "confirmar"; vale por 30 segundos. */
    private var pending: String? = null
    private var pendingUntil = 0L

    private var resumed = false
    /** Escuta contínua: vale até bloquear a tela ou dizer "parar". */
    var session by mutableStateOf(false)
        private set
    private var failures = 0
    /** A escuta atual foi retomada sozinha, sem toque nem "Sexta-feira". */
    private var followUp = false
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

    private val bargeIn: BargeIn = BargeIn(onInterrupt = ::interrupt)

    /** A pessoa falou por cima: cala a resposta e passa a ouvir. */
    private fun interrupt() {
        if (mode != Mode.SPEAKING) return
        voice.hush()
        session = settings.continuous
        followUp = false
        failures = 0
        prepare() // também cancela uma ligação que estava para começar
        startRecognition()
    }

    private fun listenForInterruption(text: String) {
        val model = wakeWord.model ?: return
        val context = getApplication<Application>()
        if (!settings.bargeIn || !resumed ||
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) return
        // em frases curtas ou antes de uma ação, só palavras como "espera" interrompem
        bargeIn.start(model, text, keywordsOnly = afterSpeech != null || text.length < 40)
    }

    /** A palavra de ativação só é ouvida com a launcher na tela e o assistente parado. */
    fun updateWake() {
        val allowed = getApplication<Application>().checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (resumed && allowed && settings.wakeEnabled && !session && currentMode == Mode.IDLE) wakeWord.start()
        else wakeWord.stop()
    }

    fun setResumed(value: Boolean) {
        resumed = value
        // com música tocando ao voltar, a escuta contínua ouviria a letra
        if (value && session && mode == Mode.IDLE && PhoneControls.musicPlaying(getApplication())) session = false
        updateWake()
        resumeSession()
        if (value) {
            refreshWeather()
            media.start()
            refreshEvents()
        } else {
            media.stop()
            eventsJob?.cancel()
        }
    }

    /** Atualiza a agenda agora e a cada 5 minutos com a launcher na tela. */
    fun refreshEvents() {
        eventsJob?.cancel()
        eventsJob = viewModelScope.launch {
            while (true) {
                calendarAllowed = Agenda.allowed(getApplication())
                events = Agenda.load(getApplication())
                delay(300_000)
            }
        }
    }

    /** No máximo a cada 10 minutos; o último valor vale por até uma hora. */
    private fun refreshWeather(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (force) weatherJob?.cancel()
        else if (weatherJob?.isActive == true || (weather != null && now - weatherTime < 600_000)) return
        weatherJob = viewModelScope.launch {
            repeat(3) {
                val result = HomeAssistant.weather(settings)
                if (result != null) {
                    weather = result
                    weatherTime = SystemClock.elapsedRealtime()
                    return@launch
                }
                delay(15_000) // a VPN ou a rede podem estar voltando
            }
            if (SystemClock.elapsedRealtime() - weatherTime > 3_600_000) weather = null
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
        pending = null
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
        followUp = true
        startRecognition()
    }

    private fun silence() {
        failures = 0
        if (pending != null) return cancelPending()
        if (mode != Mode.LISTENING && mode != Mode.THINKING) return
        if (!session) return answer("Não entendi.")
        mode = Mode.IDLE
        resumeSession()
    }

    private fun recognitionFailed(message: String) {
        if (pending != null) return cancelPending()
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
        pending = null
        choices = null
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
        if (pending != null) return cancelPending()
        choices = null
        resumeSession()
    }

    fun nextVoice() = voice.nextVoice()

    fun refreshApps() {
        appsJob?.cancel()
        appsJob = viewModelScope.launch { apps = Apps.load(getApplication()) }
    }

    fun listen() {
        followUp = false
        session = settings.continuous
        failures = 0
        prepare()
        startRecognition()
    }

    private fun wake() {
        pending = null
        followUp = false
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
        if (pending != null) {
            pending = null
            choices = null
        }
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
        pending?.let { request ->
            pending = null
            choices = null
            // só a primeira hipótese conta, e só a palavra "confirmar"
            return if (Commands.confirms(alternatives.first()) && SystemClock.elapsedRealtime() < pendingUntil) send(request)
            else answer("Cancelado.")
        }
        val context = getApplication<Application>()
        when (val command = Commands.parse(text)) {
            is Command.OpenApp -> {
                val app = findApp(command.name)
                when {
                    app != null -> open(app)
                    // só vai para a casa se for um objeto da casa: "abrir a cortina"
                    !command.saidApp && Commands.isHomeThing(command.name) -> askHome(command.original)
                    else -> suggest(command.name)
                }
            }
            is Command.Call -> call(command.target, text)
            Command.Sleep -> {
                session = false
                answer("Até logo.")
            }
            is Command.Play -> play(command.query, command.player)
            is Command.Media -> {
                PhoneControls.media(context, command.action)
                if (command.action != MediaAction.PAUSE) session = false
                answer(if (command.action == MediaAction.PAUSE) "Pausado." else "Certo.")
            }
            is Command.Volume -> answer(
                if (PhoneControls.volume(context, command.up, command.max)) "Certo."
                else "Não consegui mudar o volume."
            )
            is Command.Torch -> answer(
                if (!PhoneControls.torch(context, command.on)) "Não consegui usar a lanterna."
                else if (command.on) "Lanterna ligada." else "Lanterna desligada."
            )
            is Command.Panel -> {
                answer("O Android pede que você toque para ligar ou desligar.")
                PhoneControls.panel(context, command.bluetooth)
            }
            is Command.Timer -> answer(
                if (PhoneControls.timer(context, command.seconds)) "Timer iniciado."
                else "Não consegui criar o timer."
            )
            is Command.Alarm -> answer(
                if (PhoneControls.alarm(context, command.hour, command.minute))
                    "Alarme às %d:%02d.".format(command.hour, command.minute)
                else "Não consegui criar o alarme."
            )
            Command.Date -> answer(
                "Hoje é " + LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("pt", "BR"))) + "."
            )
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
                when {
                    app != null -> open(app)
                    Commands.forHomeAssistant(command.text) -> askHome(command.text)
                    // conversa solta ouvida na escuta contínua: fica em silêncio
                    followUp -> {
                        mode = Mode.IDLE
                        resumeSession()
                    }
                    else -> answer("Ainda não sei fazer isso no celular.")
                }
            }
        }
    }

    private fun play(query: String, requested: String) {
        val players = Commands.players.values.distinct()
            .mapNotNull { id -> apps.firstOrNull { it.component.packageName == id } }
        fun byId(id: String) = players.firstOrNull { it.component.packageName == id }
        if (requested.isNotEmpty()) {
            val app = byId(requested) ?: return answer("Esse app de música não está instalado.")
            settings.musicPlayer = requested
            return start(app, query)
        }
        val preferred = byId(settings.musicPlayer) ?: players.singleOrNull()
        when {
            preferred != null -> start(preferred, query)
            players.isEmpty() -> start(null, query)
            else -> {
                choices = Choices("Em qual app tocar?", players.map { app ->
                    Choice(app.label) {
                        settings.musicPlayer = app.component.packageName
                        start(app, query)
                    }
                })
                answer("Em qual app? Vou lembrar da sua escolha.")
            }
        }
    }

    private fun start(app: AppInfo?, query: String) {
        val context = getApplication<Application>()
        session = false // a música não pode virar comando
        // fala primeiro e abre depois, para a voz não se misturar com a música
        afterSpeech = {
            if (!PhoneControls.play(context, app, query)) answer("Não achei um app de música.")
        }
        val hint =
            if (query.isNotEmpty() && !MediaSessions.allowed(context)) " Para tocar sozinho, ative o player nas configurações."
            else ""
        answer(
            when {
                app == null -> "Colocando pra tocar."
                query.isNotEmpty() && !PhoneControls.canSearch(context, app) && !MediaSessions.allowed(context) ->
                    "Abrindo ${app.label}. Escolha a música por lá."
                else -> "Tocando no ${app.label}."
            } + hint
        )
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
        if (Commands.needsConfirmation(text)) confirm(text) else send(text)
    }

    private fun confirm(text: String) {
        pending = text
        pendingUntil = SystemClock.elapsedRealtime() + 30_000
        choices = Choices("Confirmar: \"$text\"?", listOf(
            Choice("Confirmar") { pending = null; afterSpeech = null; voice.stop(); send(text) },
            Choice("Cancelar") { voice.stop(); cancelPending() }
        ))
        afterSpeech = {
            if (pending != null && resumed) {
                mode = Mode.LISTENING
                startRecognition()
            }
        }
        answer("Atenção: você pediu: $text. Diga confirmar ou cancelar.")
    }

    private fun cancelPending() {
        pending = null
        choices = null
        afterSpeech = null
        answer("Cancelado.")
    }

    private fun send(text: String) {
        mode = Mode.THINKING
        request = viewModelScope.launch { answer(HomeAssistant.ask(settings, text).text) }
    }

    private fun answer(text: String) {
        level = 0f
        reply = text
        mode = Mode.SPEAKING
        voice.speak(text)
        listenForInterruption(text)
    }

    override fun onCleared() {
        getApplication<Application>().unregisterReceiver(screenOff)
        bargeIn.stop()
        wakeWord.release()
        media.stop()
        voice.release()
    }
}
