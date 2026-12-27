package br.com.singularidade

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommandsTest {
    private fun calc(s: String) = Calculator.evaluate(s)!!

    @Test fun contas() {
        assertEquals(30.0, calc("15 por cento de 200"), 1e-9)
        assertEquals(30.0, calc("15% de 200"), 1e-9)
        assertEquals(10.0, calc("2,5 vezes 4"), 1e-9)
        assertEquals(1501.0, calc("1.500 mais 1"), 1e-9)
        assertEquals(14.0, calc("2 + 3 x 4"), 1e-9)
        assertEquals(12.0, calc("raiz quadrada de 144"), 1e-9)
        assertEquals(25.0, calc("cinco ao quadrado"), 1e-9)
        assertNull(Calculator.evaluate("10 dividido por 0"))
        assertNull(Calculator.evaluate("ligar a luz"))
    }

    @Test fun comandos() {
        assertEquals("WhatsApp", (Commands.parse("Sexta-feira, abrir o WhatsApp") as Command.OpenApp).name)
        assertEquals(Command.Search("receita de bolo"), Commands.parse("pesquise por receita de bolo"))
        assertEquals(Command.Calculate(8.0), Commands.parse("quanto é 10 menos 2"))
        assertEquals(Command.Home("ligar a luz da sala"), Commands.parse("ligar a luz da sala"))
        assertEquals(Command.Time, Commands.parse("Que horas são?"))
    }

    @Test fun pedidosNaturais() {
        fun app(s: String) = (Commands.parse(s) as Command.OpenApp).name
        assertEquals("home assistant", app("quero abrir o home assistant"))
        assertEquals("câmera", app("sexta feira, você pode abrir a câmera, por favor?"))
        assertEquals(Command.Home("ligar a luz"), Commands.parse("por favor pode ligar a luz"))
    }

    @Test fun nomesDeApps() {
        val apps = listOf("WhatsApp", "Spotify", "Home Assistant", "Instagram")
        fun open(s: String) = Commands.matchApp((Commands.parse(s) as Command.OpenApp).name, apps) { it }
        assertEquals("WhatsApp", open("abre o zap"))
        assertEquals("Spotify", open("abril spotfy"))
        assertEquals("Instagram", open("entrar no insta"))
        assertEquals("Home Assistant", Commands.exactApp("home assistant", apps) { it })
        assertNull(Commands.exactApp("quarto", apps) { it })
    }

    @Test fun ligacoesMusicaEEnganos() {
        assertEquals(Command.Call("Fernando"), Commands.parse("liga para Fernando"))
        assertEquals(Command.Call("minha mãe"), Commands.parse("pode ligar pra minha mãe?"))
        assertEquals(Command.Home("liga a luz"), Commands.parse("liga a luz"))
        assertEquals(Command.Play(""), Commands.parse("Toca uma música no celular"))
        val apps = listOf("Claude", "Chrome", "Config.", "Calculadora")
        assertEquals("Claude", Commands.matchApp("cloud code", apps) { it })
        assertEquals("Config.", Commands.matchApp("configurações", apps) { it })
        assertEquals("Claude", Commands.similar("claudio", apps, { it }).first())
        val contacts = listOf("Fernando Silva", "Fernando Souza", "Mãe", "Fernanda")
        assertEquals(2, Commands.matchContacts("Fernando", contacts) { it }.size)
        assertEquals(listOf("Mãe"), Commands.matchContacts("minha mãe", contacts) { it })
        assertEquals(0, Commands.matchContacts("Fernand", contacts) { it }.size)
    }

    @Test fun encerrarEContatos() {
        assertEquals(Command.Sleep, Commands.parse("pode parar"))
        assertEquals(Command.Sleep, Commands.parse("parar de ouvir"))
        assertEquals(Command.Call("Fernando"), Commands.parse("liga para Fernando no celular"))
        val contacts = listOf("Fernando ❤️", "Zé (Trabalho)", "Ana-Clara", "Bruno")
        fun match(s: String) = Commands.matchContacts(s, contacts) { it }
        assertEquals(listOf("Fernando ❤️"), match("Fernando"))
        assertEquals(listOf("Zé (Trabalho)"), match("o Zé"))
        assertEquals(listOf("Ana-Clara"), match("Ana Clara"))
        assertEquals("Fernando ❤️", Commands.similarContacts("Fernandu", contacts, { it }).first())
        assertEquals(emptyList<String>(), Commands.similarContacts("Roberto", contacts, { it }))
    }

    @Test fun enderecosSeguros() {
        listOf(
            "http://192.168.1.10:8123", "http://100.87.66.11:8123", "http://homeassistant.local:8123",
            "http://homeassistant:8123", "https://casa.exemplo.com", "http://[fd00::1]:8123"
        ).forEach { assertEquals(it, true, Security.allowed(it)) }
        listOf(
            "http://casa.exemplo.com", "http://8.8.8.8", "http://192.168.1.10.exemplo.com",
            "http://user@192.168.1.10", "http://134744072", "ftp://192.168.1.10", "lixo"
        ).forEach { assertEquals(it, false, Security.allowed(it)) }
        assertEquals("Chuva", Weather("rainy", 28.0, null).label)
    }

    @Test fun apps() {
        val apps = listOf("Câmera", "Google Maps", "YouTube", "YouTube Music")
        fun match(s: String) = Commands.matchApp(s, apps) { it }
        assertEquals("Câmera", match("camera"))
        assertEquals("YouTube", match("you tube"))
        assertEquals("Google Maps", match("maps"))
        assertNull(match("portão"))
    }
}
