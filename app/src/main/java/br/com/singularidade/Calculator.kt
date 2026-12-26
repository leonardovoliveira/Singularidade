package br.com.singularidade

import kotlin.math.pow
import kotlin.math.sqrt

/** Avalia contas faladas em português: "15 por cento de 200", "2,5 vezes 4". */
object Calculator {

    fun evaluate(spoken: String): Double? = try {
        val parser = Parser(normalize(spoken))
        val result = parser.expression()
        if (parser.finished() && result.isFinite()) result else null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun normalize(text: String): String {
        var s = " " + text.lowercase() + " "
        // separador de milhar (1.500) e vírgula decimal (2,5)
        s = s.replace(Regex("(?<=\\d)\\.(?=\\d{3}(\\D|$))"), "")
        s = s.replace(Regex("(?<=\\d),(?=\\d)"), ".")
        val words = listOf(
            "raiz quadrada de" to "r", "raiz de" to "r",
            "por cento de" to "%*", "% de" to "%*",
            "por cento" to "%",
            "elevado ao quadrado" to "^2", "ao quadrado" to "^2",
            "ao cubo" to "^3", "elevado a" to "^",
            "dividido por" to "/", "multiplicado por" to "*",
            "vezes" to "*", " x " to "*", "×" to "*", "÷" to "/",
            " mais " to "+", " menos " to "-",
            " um " to " 1 ", " uma " to " 1 ", " dois " to " 2 ", " duas " to " 2 ",
            " três " to " 3 ", " quatro " to " 4 ", " cinco " to " 5 ",
            " seis " to " 6 ", " sete " to " 7 ", " oito " to " 8 ",
            " nove " to " 9 ", " dez " to " 10 "
        )
        for ((from, to) in words) s = s.replace(from, to)
        return s.replace(" ", "").trimEnd('?', '.', '=')
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun finished() = i == s.length

        private fun eat(c: Char): Boolean =
            if (i < s.length && s[i] == c) { i++; true } else false

        fun expression(): Double {
            var value = term()
            while (true) {
                value = when {
                    eat('+') -> value + term()
                    eat('-') -> value - term()
                    else -> return value
                }
            }
        }

        private fun term(): Double {
            var value = factor()
            while (true) {
                value = when {
                    eat('*') -> value * factor()
                    eat('/') -> value / factor()
                    else -> return value
                }
            }
        }

        private fun factor(): Double {
            if (eat('-')) return -factor()
            if (eat('r')) return sqrt(factor())
            var value = if (eat('(')) {
                val inner = expression()
                require(eat(')'))
                inner
            } else {
                val start = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                requireNotNull(s.substring(start, i).toDoubleOrNull())
            }
            if (eat('%')) value /= 100
            if (eat('^')) value = value.pow(factor())
            return value
        }
    }
}
