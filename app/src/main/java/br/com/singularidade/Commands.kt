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
    private val open = Regex("^(?:abr(?:ir|e|a)|inici(?:ar|a|e))\\s+(?:o |a )?(?:aplicativo |app )?(.+)$", RegexOption.IGNORE_CASE)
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

    /** Correspondência estrita, para "abrir portão" não abrir um app por engano. */
    fun <T> matchApp(spoken: String, apps: List<T>, label: (T) -> String): T? {
        val q = plain(spoken).replace(" ", "")
        if (q.isEmpty()) return null
        fun key(a: T) = plain(label(a)).replace(" ", "")
        return apps.firstOrNull { key(it) == q }
            ?: apps.filter { q.length >= 3 && key(it).startsWith(q) }.minByOrNull { key(it).length }
            ?: apps.firstOrNull { plain(label(it)).split(" ").contains(plain(spoken)) }
    }
}
