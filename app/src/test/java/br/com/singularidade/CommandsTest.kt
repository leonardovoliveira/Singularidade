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

    @Test fun celularPrimeiro() {
        fun p(s: String) = Commands.parse(s)
        val deezer = Commands.players.getValue("deezer")
        assertEquals(Command.Play(""), p("toca uma música"))
        assertEquals(Command.Play(""), p("quero ouvir música"))
        assertEquals(Command.Play(""), p("abre o reprodutor de música"))
        assertEquals(Command.Play("Legião Urbana", deezer), p("toca Legião Urbana no Deezer"))
        assertEquals(Command.Play("Evidências"), p("coloca a música Evidências no celular"))
        assertEquals(Command.Home("toca música na Alexa"), p("toca música na Alexa"))
        assertEquals(Command.Media(MediaAction.PAUSE), p("pausa a música"))
        assertEquals(Command.Media(MediaAction.PAUSE), p("pode parar a música"))
        assertEquals(Command.Media(MediaAction.NEXT), p("próxima música"))
        assertEquals(Command.Sleep, p("parar"))
        assertEquals(Command.Volume(true), p("aumenta o volume"))
        assertEquals(Command.Volume(false), p("abaixa o som"))
        assertEquals(Command.Torch(true), p("liga a lanterna"))
        assertEquals(Command.Torch(false), p("apagar a lanterna"))
        assertEquals(Command.Panel(true), p("liga o bluetooth"))
        assertEquals(Command.Timer(600), p("cria um timer de 10 minutos"))
        assertEquals(Command.Timer(1800), p("me avisa em meia hora"))
        assertEquals(Command.Alarm(7, 30), p("coloca um alarme para as 7 e meia"))
        assertEquals(Command.Alarm(19, 0), p("me acorda às 7 da noite"))
        assertEquals(Command.Date, p("que dia é hoje?"))
        assertEquals(true, Commands.forHomeAssistant("liga o ventilador do quarto"))
        assertEquals(true, Commands.forHomeAssistant("quem descobriu o Brasil"))
        assertEquals(false, Commands.forHomeAssistant("manda uma mensagem para o João"))
        assertEquals(false, Commands.isHomeThing("cloud code"))
    }

    @Test fun interromperFalando() {
        val reply = "Não encontrei esse contato na sua agenda, quer tentar outro nome?"
        fun cut(heard: String, only: Boolean = false) = Commands.interrupts(heard, reply, only)
        assertEquals(false, cut("não encontrei esse contato"))
        assertEquals(false, cut("contato na sua agenda hum"))
        assertEquals(true, cut("liga a lanterna"))
        assertEquals(true, cut("espera"))
        assertEquals(false, cut("liga a lanterna", only = true))
        assertEquals(true, cut("sexta feira", only = true))
    }

    @Test fun confirmacao() {
        listOf("abrir o portão", "abre a garagem", "portão", "destranca a fechadura", "desliga o alarme", "fecha a porta da sala")
            .forEach { assertEquals(it, true, Commands.needsConfirmation(it)) }
        listOf("acende a luz da garagem", "liga a luz do portão", "o portão está aberto", "liga o ventilador")
            .forEach { assertEquals(it, false, Commands.needsConfirmation(it)) }
        assertEquals(true, Commands.confirms("Confirmar"))
        assertEquals(false, Commands.confirms("sim"))
        assertEquals(false, Commands.confirms("não confirmar"))
    }

    @Test fun pastas() {
        var f = Folders.add(emptyList(), "Redes", "a")
        f = Folders.add(f, "redes", "b")
        assertEquals(listOf(Folder("Redes", listOf("a", "b"))), f)
        f = Folders.add(f, "Outros", "a")
        assertEquals(listOf(Folder("Redes", listOf("b", "a"))), Folders.rename(f, "Outros", "Redes"))
        assertEquals(listOf(Folder("Redes", listOf("b"))), Folders.remove(f, "a"))
        assertEquals("Nova pasta", Folders.freshName(f))
        val g = Folders.addAll(f, "Nova pasta", listOf("c", "d"))
        assertEquals(Folder("Nova pasta", listOf("c", "d")), g.last())
        assertEquals("Nova pasta 2", Folders.freshName(g))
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
