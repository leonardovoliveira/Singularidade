package br.com.singularidade

import java.text.Normalizer

sealed interface Command {
    data class OpenApp(val name: String, val original: String) : Command
    data class Calculate(val result: Double) : Command
    data class Search(val query: String) : Command
    data object Time : Command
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
    private val aliases = mapOf(
        "zap" to "whatsapp", "zapzap" to "whatsapp", "uatizape" to "whatsapp",
        "insta" to "instagram", "face" to "facebook"
    )
    private val search = Regex("^(?:pesquis(?:ar|a|e)|busc(?:ar|a)|busque|procur(?:ar|a|e)|googl(?:ar|e))\\s+(?:por |sobre )?(.+)$", RegexOption.IGNORE_CASE)
    private val calc = Regex("^(?:quanto (?:é|dá|e)|calcul(?:ar|a|e))\\s+(.+)$", RegexOption.IGNORE_CASE)

    fun parse(input: String): Command {
        var text = input.trim().replace(wake, "").replace(please, "")
        while (polite.containsMatchIn(text)) text = text.replace(polite, "")
        text = text.trim()
        open.find(text)?.let { return Command.OpenApp(it.groupValues[1].trim(), text) }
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

    /** Nome dito sozinho, sem "abrir": só aceita correspondência exata. */
    fun <T> exactApp(spoken: String, apps: List<T>, label: (T) -> String): T? {
        fun key(s: String) = plain(s).replace(Regex("[ .!?-]"), "")
        val said = key(spoken)
        val q = aliases[said] ?: said
        return apps.firstOrNull { key(label(it)) == q }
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

    /** Correspondência estrita, para "abrir portão" não abrir um app por engano. */
    fun <T> matchApp(spoken: String, apps: List<T>, label: (T) -> String): T? {
        val said = plain(spoken).replace(" ", "").replace("-", "")
        val q = aliases[said] ?: said
        if (q.isEmpty()) return null
        fun key(a: T) = plain(label(a)).replace(" ", "").replace("-", "")
        return apps.firstOrNull { key(it) == q }
            ?: apps.filter { q.length >= 3 && key(it).startsWith(q) }.minByOrNull { key(it).length }
            ?: apps.firstOrNull { plain(label(it)).split(" ").contains(plain(spoken)) }
            // pequenos erros de reconhecimento: "spotfy"
            ?: apps.map { it to distance(q, key(it)) }
                .filter { (_, d) -> q.length >= 5 && d <= if (q.length >= 8) 2 else 1 }
                .minByOrNull { it.second }?.first
    }
}
