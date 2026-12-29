package br.com.singularidade

import java.text.Normalizer

sealed interface Command {
    data class OpenApp(val name: String, val original: String, val saidApp: Boolean = false) : Command
    data class Call(val target: String) : Command
    /** Música no próprio celular; [query] vazio toca qualquer coisa. [player] é o pacote do app pedido. */
    data class Play(val query: String, val player: String = "") : Command
    data class Media(val action: MediaAction) : Command
    data class Volume(val up: Boolean, val max: Boolean = false) : Command
    data class Torch(val on: Boolean) : Command
    data class Panel(val bluetooth: Boolean) : Command
    data class Timer(val seconds: Int) : Command
    data class Alarm(val hour: Int, val minute: Int) : Command
    data object Date : Command
    data class Calculate(val result: Double) : Command
    data class Search(val query: String) : Command
    data object Time : Command
    /** Encerra a escuta contínua. */
    data object Sleep : Command
    /** Tudo o que não é local vai para o Assist do Home Assistant. */
    data class Home(val text: String) : Command
}

enum class MediaAction { PAUSE, RESUME, NEXT, PREVIOUS }

object Commands {
    /** Nome falado -> pacote dos reprodutores conhecidos. */
    val players = linkedMapOf(
        "youtube music" to "com.google.android.apps.youtube.music",
        "yt music" to "com.google.android.apps.youtube.music",
        "apple music" to "com.apple.android.music",
        "deezer" to "deezer.android.app",
        "spotify" to "com.spotify.music",
        "amazon music" to "com.amazon.mp3",
        "samsung music" to "com.sec.android.app.music",
        "tidal" to "com.aspiro.tidal"
    )

    private const val ON = "liga|ligar|ligue|acende|acender|acenda|ativa|ativar|ative"
    private const val OFF = "desliga|desligar|desligue|apaga|apagar|apague|desativa|desativar|desative"
    private const val ROOMS = "sala|quarto|cozinha|banheiro|varanda|corredor|closet|studio|escritorio|garagem"
    private val homeThing = Regex(
        "\\b(luz|luzes|lampadas?|ventilador|tomadas?|interruptor|cortinas?|ar condicionado|televisao|tv|alexa|" +
            "aspirador|portao|portoes|portas?|fechaduras?|cadeado|alarme|sensor|temperatura|umidade|casa|mesa|servico|caixa de som|$ROOMS)\\b"
    )
    private val homeVerb = Regex("^($ON|$OFF|abre|abrir|abra|fecha|fechar|feche|aumenta|aumentar|diminui|diminuir|abaixa|tranca|trancar|tranque|destranca|destrancar|destranque|desarma|desarmar|desarme)\\b")
    private val question = Regex("^(quem|qual|quais|o que|como|onde|quando|por que|quanto|quantos|quantas|me diga|me fale|me conta|explique|sabe)\\b")
    private val elsewhere = Regex("\\b(alexa|tv|televisao|caixa de som)\\b|\\b(na|no|em) ($ROOMS)\\b")

    private val stopWords = setOf("sexta", "parar", "pare", "chega", "espera", "cancela", "cancelar", "silencio")

    /**
     * Durante a resposta, [heard] é o que o microfone captou e [spoken] o que o app está dizendo.
     * Palavras que não estão na resposta indicam que a pessoa começou a falar.
     * Com [keywordsOnly], só as palavras de parada interrompem.
     */
    fun interrupts(heard: String, spoken: String, keywordsOnly: Boolean): Boolean {
        fun words(s: String) = plain(s).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        val said = words(spoken).toSet()
        val all = words(heard).filter { it != "unk" }
        val fresh = all.filter { it !in said }
        if (fresh.any { it in stopWords }) return true
        if (keywordsOnly) return false
        val solid = fresh.filter { it.length >= 3 }
        return solid.size >= 2 && fresh.size * 10 >= all.size * 6
    }

    private val entrance = Regex("\\b(portao|portoes|portas?|fechaduras?|cadeado|alarme)\\b|\\b(destranc|desarm)\\w*")
    private val moves = Regex("\\b(abre|abrir|abra|fecha|fechar|feche|tranca|trancar|tranque|destranc\\w*|desarm\\w*)\\b")
    private val status = Regex("^(qual|como esta|esta|ta|verifica|verifique|veja se|sabe se|o portao esta|a porta esta|o alarme esta)\\b")
    private val yes = Regex("^(sim[, ]+)?(pode )?(confirmar|confirmo|confirma|confirmado)[.!]*$")

    /** Ações em portões, portas, fechaduras e alarme pedem um "confirmar" antes. */
    fun needsConfirmation(text: String): Boolean {
        val said = plain(text)
        val opens = moves.containsMatchIn(said)
        if (opens && Regex("\\bgaragem\\b").containsMatchIn(said)) return true
        if (!entrance.containsMatchIn(said)) return false
        if (opens) return true
        // "acende a luz do portão" e "o portão está aberto" não mexem no portão
        return !Regex("\\b(luz|luzes|lampadas?)\\b").containsMatchIn(said) && !status.containsMatchIn(said)
    }

    fun confirms(text: String) = yes.matches(plain(text))

    fun isHomeThing(text: String) = homeThing.containsMatchIn(plain(text))

    /** Só o que parece ser da casa (ou uma pergunta) sai do celular. */
    fun forHomeAssistant(text: String): Boolean = plain(text).let {
        homeThing.containsMatchIn(it) || homeVerb.containsMatchIn(it) || question.containsMatchIn(it)
    }

    private val torch = Regex("^($ON|$OFF)(?: a)? lanterna(?: do celular)?$")
    private val panel = Regex("^(?:$ON|$OFF|abre|abrir|abra)(?: o)? (wi-?fi|wi fi|bluetooth)(?: do celular)?$")
    private val pause = Regex("^(?:(?:pausa|pausar|pause)(?: a| o)?(?: musica| video| som)?|(?:para|parar|pare)(?: a| o)? (?:musica|video|som))$")
    private val resume = Regex("^(?:play|(?:continua|continuar|continue|retoma|retomar|despausa|despausar)(?: a| o)?(?: musica| video)?)$")
    private val next = Regex("^(?:proxima|proximo|pula|pular|pule|avanca|avancar)(?: a| essa| esta)?(?: musica| faixa)?$")
    private val previous = Regex("^(?:(?:volta|voltar|volte)(?: a)? (?:musica|faixa)(?: anterior)?|(?:(?:musica|faixa) )?anterior)$")
    private val volume = Regex("^(aumenta|aumentar|aumente|sobe|subir|suba|abaixa|abaixar|abaixe|baixa|baixar|baixe|diminui|diminuir|diminua)(?: o)? (?:volume|som)(?: do celular| da musica)?$")
    private val maxVolume = Regex("^(?:coloca(?:r)? o )?(?:volume|som) (?:no )?maximo$")
    private val timer = Regex("^(?:(?:(?:cria|criar|crie|coloca|colocar|bota|botar|inicia|iniciar|define|definir)(?: um)? )?(?:um )?(?:timer|temporizador|cronometro) (?:de |para |pra )?|me (?:avisa|avise|lembra|lembre) (?:em|daqui a) )(\\d+|um|uma|meia) (segundos?|minutos?|horas?)$")
    private val alarm = Regex("^(?:(?:(?:cria|criar|crie|coloca|colocar|bota|botar|define|definir|programa|programar)(?: um)? )?(?:um )?(?:alarme|despertador) (?:para |pra )?|me (?:acorda|acorde) )(?:as |a )?(\\d{1,2})(?:(?::|h| e )(\\d{1,2}|meia))?(?: horas?| h)?(?: da (manha|tarde|noite))?$")
    private val play = Regex("^(?:toca|tocar|toque|reproduz|reproduzir|reproduza|ouvir|escutar|(?:coloca|colocar|bota|botar|poe)(?= (?:uma |a |alguma |minha )?(?:musica|playlist)))\\b ?(.*)$")
    private val playerWords = Regex("^(?:o |a )?(?:musica|musicas|player|tocador|reprodutor(?: de musica)?)$")

    /** Comandos do próprio aparelho, reconhecidos sem acentos. */
    private fun device(text: String): Command? {
        val said = plain(text).trimEnd('.', '!', '?', ' ')
        torch.find(said)?.let { return Command.Torch(it.groupValues[1].matches(Regex(ON))) }
        panel.find(said)?.let { return Command.Panel(it.groupValues[1] == "bluetooth") }
        if (pause.matches(said)) return Command.Media(MediaAction.PAUSE)
        if (resume.matches(said)) return Command.Media(MediaAction.RESUME)
        if (next.matches(said)) return Command.Media(MediaAction.NEXT)
        if (previous.matches(said)) return Command.Media(MediaAction.PREVIOUS)
        volume.find(said)?.let {
            return Command.Volume(it.groupValues[1].let { v -> v.startsWith("aum") || v.startsWith("sob") || v.startsWith("sub") })
        }
        if (maxVolume.matches(said)) return Command.Volume(up = true, max = true)
        timer.find(said)?.let {
            val (amount, unit) = it.destructured
            val size = when { unit.startsWith("s") -> 1; unit.startsWith("m") -> 60; else -> 3600 }
            val seconds = if (amount == "meia") size / 2 else (amount.toIntOrNull() ?: 1) * size
            if (seconds in 1..86_400) return Command.Timer(seconds)
        }
        alarm.find(said)?.let {
            val (h, m, period) = it.destructured
            var hour = h.toInt()
            if ((period == "tarde" || period == "noite") && hour < 12) hour += 12
            val minute = if (m == "meia") 30 else m.toIntOrNull() ?: 0
            if (hour in 0..23 && minute in 0..59) return Command.Alarm(hour, minute)
        }
        if (said.matches(Regex("que dia (?:e )?hoje|qual (?:e )?a data(?: de hoje)?"))) return Command.Date
        return null
    }

    private fun music(text: String): Command? {
        // plain() preserva o tamanho em português, então os índices valem para o original
        val said = plain(text).trimEnd('.', '!', '?', ' ')
        val match = play.find(said) ?: return null
        if (elsewhere.containsMatchIn(said)) return Command.Home(text)
        var rest = match.groups[1]?.let { text.substring(it.range.first, it.range.last + 1) }.orEmpty()
        var player = ""
        for ((name, id) in players.entries.toList() + mapOf("youtube" to players.getValue("youtube music")).entries) {
            val asked = Regex("(?:^| )(?:no|na|pelo|pela|usando o|com o) $name\\b", RegexOption.IGNORE_CASE)
            if (asked.containsMatchIn(rest)) {
                player = id
                rest = rest.replace(asked, "")
                break
            }
        }
        rest = rest.replace(Regex("\\s*\\b(?:no|pelo) (?:meu )?(?:celular|telefone)\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^\\s*(?:(?:uma|umas|a|as|alguma|algumas|minha) )?(?:(?:músicas?|musicas?)(?: (?:do|da|de))?)?(?=\\s|$)", RegexOption.IGNORE_CASE), "")
        return Command.Play(rest.trim(), player)
    }
    private val wake = Regex("^(?:(?:ei|ok|olá|oi)[, ]+)?(?:sexta[ -]+feira|singularidade)(?![\\p{L}])[,.!? ]*", RegexOption.IGNORE_CASE)
    private val polite = Regex("^(?:por favor|eu quero que você|quero que você|eu quero|quero|eu gostaria de|gostaria de|eu preciso|preciso|você pode|você poderia|pode|poderia|consegue)[, ]+", RegexOption.IGNORE_CASE)
    private val please = Regex("[, ]+por favor[.!?]*$", RegexOption.IGNORE_CASE)
    // "abril" é um engano comum do reconhecimento para "abrir"
    private val open = Regex(
        "^(?:abr(?:ir|il|e|a|i)|inici(?:ar|a|e)|execut(?:ar|a|e)|lan[çc](?:ar|a)|entr(?:ar|a|e) (?:no|na|em))\\s+" +
            "(?:(?:o|a|meu|minha) )?(?:(?:aplicativo|app) (?:(?:do|da) )?)?(.+?)[.!?]*$",
        RegexOption.IGNORE_CASE
    )
    private val call = Regex(
        "^(?:(?:lig(?:a|ar|ue)|telefon(?:a|ar|e))|(?:faz|faça|fazer|faca) uma (?:ligação|chamada)) (?:para|pra|pro)\\s+(.+?)[.!?]*$",
        RegexOption.IGNORE_CASE
    )
    // palavras em inglês que o reconhecimento em português costuma trocar
    private val heardAs = mapOf("cloud" to "claude", "clode" to "claude", "cloudy" to "claude")
    private val aliases = mapOf(
        "zap" to "whatsapp", "zapzap" to "whatsapp", "uatizape" to "whatsapp",
        "insta" to "instagram", "face" to "facebook", "configuracoes" to "config"
    )
    private val search = Regex("^(?:pesquis(?:ar|a|e)|busc(?:ar|a)|busque|procur(?:ar|a|e)|googl(?:ar|e))\\s+(?:por |sobre )?(.+)$", RegexOption.IGNORE_CASE)
    private val calc = Regex("^(?:quanto (?:é|dá|e)|calcul(?:ar|a|e))\\s+(.+)$", RegexOption.IGNORE_CASE)

    private val sleep = Regex("^(?:parar|pare|chega|descansar|dormir|encerrar|tchau|ate logo)(?: de (?:ouvir|escutar))?(?:[, ]+sexta[ -]feira)?[.!]*$")

    fun parse(input: String): Command {
        var text = input.trim().replace(wake, "").replace(please, "")
        while (polite.containsMatchIn(text)) text = text.replace(polite, "")
        text = text.trim()
        if (sleep.matches(plain(text))) return Command.Sleep
        call.find(text)?.let {
            val target = it.groupValues[1].replace(Regex("\\s+(?:no|pelo) (?:celular|telefone)$", RegexOption.IGNORE_CASE), "")
            return Command.Call(target.trim())
        }
        device(text)?.let { return it }
        music(text)?.let { return it }
        open.find(text)?.let {
            val saidApp = Regex("\\b(?:aplicativo|app)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
            val name = it.groupValues[1].trim()
            if (playerWords.matches(plain(name))) return Command.Play("")
            return Command.OpenApp(name, text, saidApp)
        }
        search.find(text)?.let { return Command.Search(it.groupValues[1].trim()) }
        val expression = calc.find(text)?.groupValues?.get(1) ?: text
        if (expression.any { it.isWhitespace() || !it.isDigit() }) {
            Calculator.evaluate(expression)?.let { return Command.Calculate(it) }
        }
        if (plain(text).startsWith("que horas")) return Command.Time
        return Command.Home(text)
    }

    /** minúsculas, sem acentos */
    fun plain(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").trim()

    /** Forma comparável de um nome: sem acentos, espaços nem pontuação. */
    fun key(s: String): String = plain(s).replace(Regex("[^\\p{L}\\p{N}]"), "")

    private fun spokenKey(spoken: String): String {
        val fixed = plain(spoken).split(" ").joinToString(" ") { heardAs[it] ?: it }
        val said = key(fixed)
        return aliases[said] ?: said
    }

    /** Nome dito sozinho, sem "abrir": só aceita correspondência exata. */
    fun <T> exactApp(spoken: String, apps: List<T>, label: (T) -> String): T? {
        val q = spokenKey(spoken)
        return apps.firstOrNull { key(label(it)) == q }
    }

    /** Correspondência estrita, para "abrir portão" não abrir um app por engano. */
    fun <T> matchApp(spoken: String, apps: List<T>, label: (T) -> String): T? {
        val q = spokenKey(spoken)
        if (q.isEmpty()) return null
        fun name(a: T) = key(label(a))
        return apps.firstOrNull { name(it) == q }
            ?: apps.filter { q.length >= 3 && name(it).startsWith(q) }.minByOrNull { name(it).length }
            ?: apps.firstOrNull { plain(label(it)).split(" ").contains(plain(spoken)) }
            // "claude code" abre o app "Claude"
            ?: apps.filter { name(it).length >= 5 && q.startsWith(name(it)) }.maxByOrNull { name(it).length }
            // pequenos erros de reconhecimento: "spotfy"
            ?: apps.map { it to distance(q, name(it)) }
                .filter { (_, d) -> q.length >= 5 && d <= if (q.length >= 8) 2 else 1 }
                .minByOrNull { it.second }?.first
    }

    /** Os nomes mais parecidos, para a pessoa escolher. */
    fun <T> similar(spoken: String, apps: List<T>, label: (T) -> String, limit: Int = 4): List<T> {
        val q = spokenKey(spoken)
        return apps.sortedBy {
            val name = key(label(it))
            distance(q, name).toDouble() / maxOf(q.length, name.length, 1)
        }.take(limit)
    }

    /** Nome sem acentos, emojis ou pontuação, separado em palavras. */
    private fun words(s: String): List<String> =
        plain(s).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    private fun contactWords(spoken: String): List<String> =
        words(spoken).dropWhile { it in setOf("o", "a", "meu", "minha") }

    /** Contatos cujo nome é o dito, ou contém todas as palavras ditas. Pode ligar direto. */
    fun <T> matchContacts(spoken: String, contacts: List<T>, name: (T) -> String): List<T> {
        val said = contactWords(spoken)
        if (said.isEmpty()) return emptyList()
        val exact = contacts.filter { words(name(it)) == said }
        if (exact.isNotEmpty()) return exact
        return contacts.filter { words(name(it)).containsAll(said) }
    }

    /** Nomes parecidos. Só para mostrar na tela: a pessoa precisa tocar. */
    fun <T> similarContacts(spoken: String, contacts: List<T>, name: (T) -> String, limit: Int = 6): List<T> {
        val said = contactWords(spoken)
        if (said.isEmpty()) return emptyList()
        return contacts.mapNotNull { contact ->
            val parts = words(name(contact))
            if (parts.isEmpty()) return@mapNotNull null
            val score = said.sumOf { word ->
                parts.minOf {
                    if (word.length >= 3 && it.startsWith(word)) 0.1
                    else distance(word, it).toDouble() / maxOf(word.length, it.length)
                }
            } / said.size
            if (score <= 0.4) contact to score else null
        }.sortedBy { it.second }.take(limit).map { it.first }
    }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + cost)
            }
            row = next
        }
        return row[b.length]
    }
}
