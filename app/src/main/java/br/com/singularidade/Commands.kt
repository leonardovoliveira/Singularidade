package br.com.singularidade

import java.text.Normalizer

sealed interface Command {
    data class OpenApp(val name: String, val original: String, val saidApp: Boolean = false) : Command
    data class Call(val target: String) : Command
    /** Música no próprio celular; [query] vazio toca qualquer coisa. */
    data class Play(val query: String) : Command
    data class Calculate(val result: Double) : Command
    data class Search(val query: String) : Command
    data object Time : Command
    /** Encerra a escuta contínua. */
    data object Sleep : Command
    /** Tudo o que não é local vai para o Assist do Home Assistant. */
    data class Home(val text: String) : Command
}

object Commands {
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
    private val play = Regex("^(?:toc(?:a|ar)|toque|reproduz(?:ir|a)?)\\s+(.+?)\\s+no (?:celular|telefone)[.!?]*$", RegexOption.IGNORE_CASE)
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
        play.find(text)?.let {
            val query = it.groupValues[1].trim()
                .replace(Regex("^(?:uma |alguma |a )?(?:música|musica)(?: (?:do|da|de))?\\s*", RegexOption.IGNORE_CASE), "")
            return Command.Play(query)
        }
        open.find(text)?.let {
            val saidApp = Regex("\\b(?:aplicativo|app)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
            return Command.OpenApp(it.groupValues[1].trim(), text, saidApp)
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
