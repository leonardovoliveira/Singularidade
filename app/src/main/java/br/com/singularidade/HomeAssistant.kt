package br.com.singularidade

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** URL e token do Home Assistant. O token é cifrado com o Android Keystore. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("config", Context.MODE_PRIVATE)

    var url: String
        get() = address(prefs.getString("url", "") ?: "")
        set(v) = prefs.edit().putString("url", address(v)).apply()

    /** Segundo endereço, tentado quando o primeiro não responde. */
    var url2: String
        get() = address(prefs.getString("url2", "") ?: "")
        set(v) = prefs.edit().putString("url2", address(v)).apply()

    private fun address(v: String): String {
        val s = v.filterNot { it.isWhitespace() }.trimEnd('/')
        return if (s.isEmpty() || "://" in s) s else "http://$s"
    }

    var continuous: Boolean
        get() = prefs.getBoolean("continuous", true)
        set(v) = prefs.edit().putBoolean("continuous", v).apply()

    var token: String
        get() = runCatching {
            val data = Base64.decode(prefs.getString("token", "")!!, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
            String(cipher.doFinal(data, 12, data.size - 12))
        }.getOrDefault("")
        set(v) {
            // só caracteres visíveis: um token colado com lixo quebraria o cabeçalho
            val clean = v.filter { it in '!'..'~' }
            runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key())
                val data = cipher.iv + cipher.doFinal(clean.toByteArray())
                prefs.edit().putString("token", Base64.encodeToString(data, Base64.NO_WRAP)).apply()
            }
        }

    /** Apelidos de apps que a pessoa ensinou. */
    fun appFor(said: String): String? = prefs.getString("apelido:$said", null)

    fun learn(said: String, component: String) = prefs.edit().putString("apelido:$said", component).apply()

    var folders: List<Folder>
        get() = runCatching {
            val list = JSONArray(prefs.getString("pastas", "[]"))
            (0 until list.length()).map { i ->
                val item = list.getJSONObject(i)
                val apps = item.getJSONArray("apps")
                Folder(item.getString("nome"), (0 until apps.length()).map { apps.getString(it) })
            }
        }.getOrDefault(emptyList())
        set(v) {
            val list = JSONArray()
            v.forEach { list.put(JSONObject().put("nome", it.name).put("apps", JSONArray(it.apps))) }
            prefs.edit().putString("pastas", list.toString()).apply()
        }

    var musicPlayer: String
        get() = prefs.getString("player", "") ?: ""
        set(v) = prefs.edit().putString("player", v).apply()

    var voice: String
        get() = prefs.getString("voz2", "") ?: ""
        set(v) = prefs.edit().putString("voz2", v).apply()

    var useAi: Boolean
        get() = prefs.getBoolean("ai", true)
        set(v) = prefs.edit().putBoolean("ai", v).apply()

    var bargeIn: Boolean
        get() = prefs.getBoolean("bargeIn", true)
        set(v) = prefs.edit().putBoolean("bargeIn", v).apply()

    var captions: Boolean
        get() = prefs.getBoolean("captions", false)
        set(v) = prefs.edit().putBoolean("captions", v).apply()

    var wakeEnabled: Boolean
        get() = prefs.getBoolean("wake", true)
        set(v) = prefs.edit().putBoolean("wake", v).apply()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("ha_token", null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder("ha_token", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }
}

/** [acted]: o Home Assistant de fato executou uma ação ou respondeu um estado. */
data class Answer(val text: String, val understood: Boolean, val acted: Boolean = false)

object HomeAssistant {
    /**
     * Tenta primeiro o Assist local (rápido). Se ele não entender,
     * repassa a frase ao agente de IA configurado no Home Assistant (ex.: Gemini).
     */
    suspend fun ask(settings: Settings, text: String): Answer = withContext(Dispatchers.IO) {
        if (settings.url.isEmpty() || settings.token.isEmpty()) {
            return@withContext Answer("Configure o Home Assistant segurando o dedo na singularidade.", false)
        }
        try {
            val local = converse(settings, text, null)
            if (local.understood || !settings.useAi) return@withContext local
            val agent = pick(entities(settings, "conversation.").filter { it != "conversation.home_assistant" })
                ?: return@withContext local
            runCatching { converse(settings, text, agent) }.getOrNull()?.takeIf { it.understood } ?: local
        } catch (e: HttpError) {
            Answer(
                if (e.code == 401) "O Home Assistant recusou o token."
                else "O Home Assistant respondeu com erro ${e.code}.",
                false
            )
        } catch (e: Exception) {
            Answer("Não consegui falar com o Home Assistant. ${reason(e)}", false)
        }
    }

    /** Diagnóstico de cada endereço, para a tela de configurações. */
    suspend fun test(settings: Settings): String = withContext(Dispatchers.IO) {
        val token = settings.token
        if (token.isEmpty()) return@withContext "Falta o token."
        listOf(settings.url, settings.url2).filter { it.isNotEmpty() }.joinToString("\n") { base ->
            var connection: HttpURLConnection? = null
            val result = if (!Security.allowed(base)) reason(InsecureAddress()) else try {
                connection = URL("$base/api/").openConnection() as HttpURLConnection
                connection.connectTimeout = 5_000
                connection.readTimeout = 10_000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Authorization", "Bearer $token")
                when (val code = connection.responseCode) {
                    200 -> "conectado."
                    401 -> "token recusado (401). Crie um token novo."
                    403 -> "acesso bloqueado (403). Veja o arquivo ip_bans.yaml no Home Assistant."
                    in 300..399 -> "redirecionou ($code). Use o endereço https."
                    else -> "erro $code."
                }
            } catch (e: Exception) {
                reason(e)
            } finally {
                connection?.disconnect()
            }
            "$base: $result"
        }.ifEmpty { "Falta a URL." }
    }

    private fun reason(e: Exception): String = when (e) {
        is SocketTimeoutException -> "Sem resposta: confira a VPN (Tailscale) ou a rede."
        is UnknownHostException -> "Endereço não encontrado."
        is ConnectException -> "Conexão recusada: confira o IP e a porta."
        is MalformedURLException -> "URL inválida."
        is InsecureAddress -> "Endereço http público ou inválido bloqueado: use https."
        is SSLException -> "Falha no certificado https."
        else -> "Erro ${e.javaClass.simpleName}." // sem a mensagem, que poderia expor o token
    }

    /** Endereço que respondeu por último. */
    @Volatile
    private var active = ""

    /** Conecta antes de enviar, para o pedido nunca ser executado duas vezes. */
    private fun open(settings: Settings, path: String, configure: HttpURLConnection.() -> Unit): HttpURLConnection {
        val bases = listOf(active, settings.url, settings.url2)
            .filter { it.isNotEmpty() && (it == settings.url || it == settings.url2) }
            .distinct()
        var failure: Exception = MalformedURLException()
        for (base in bases) {
            if (!Security.allowed(base)) {
                failure = InsecureAddress()
                continue
            }
            try {
                val connection = URL(base + path).openConnection() as HttpURLConnection
                connection.connectTimeout = 4_000
                connection.configure()
                connection.connect()
                active = base
                return connection
            } catch (e: IOException) {
                failure = e
            }
        }
        throw failure
    }

    private class HttpError(val code: Int) : Exception()
    private class InsecureAddress : IOException()

    /** Clima da primeira entidade weather.* do Home Assistant. */
    suspend fun weather(settings: Settings): Weather? = withContext(Dispatchers.IO) {
        if (settings.url.isEmpty() || settings.token.isEmpty()) return@withContext null
        runCatching {
            val states = JSONArray(request(settings, "/api/states", null))
            (0 until states.length()).asSequence()
                .map { states.getJSONObject(it) }
                .filter { it.getString("entity_id").startsWith("weather.") }
                .mapNotNull {
                    val attributes = it.getJSONObject("attributes")
                    val temperature = attributes.optDouble("temperature")
                    if (temperature.isNaN()) null
                    else Weather(
                        it.getString("state"), temperature,
                        attributes.optInt("humidity", -1).takeIf { h -> h >= 0 }
                    )
                }
                .firstOrNull()
        }.getOrNull()
    }

    private fun pick(agents: List<String>) =
        agents.firstOrNull { "google" in it || "gemini" in it } ?: agents.firstOrNull()

    private fun entities(settings: Settings, prefix: String): List<String> {
        val states = JSONArray(request(settings, "/api/states", null))
        return (0 until states.length())
            .map { states.getJSONObject(it).getString("entity_id") }
            .filter { it.startsWith(prefix) }
    }

    private fun converse(settings: Settings, text: String, agent: String?): Answer {
        val body = JSONObject().put("text", text).put("language", "pt-BR")
        if (agent != null) body.put("agent_id", agent)
        val response = JSONObject(request(settings, "/api/conversation/process", body)).getJSONObject("response")
        return Answer(
            response.getJSONObject("speech").getJSONObject("plain").getString("speech"),
            response.optString("response_type") != "error",
            (response.optJSONObject("data")?.optJSONArray("success")?.length() ?: 0) > 0
        )
    }

    private fun request(settings: Settings, path: String, body: JSONObject?): String {
        val token = settings.token
        val connection = open(settings, path) {
            readTimeout = 30_000
            instanceFollowRedirects = false
            setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray()) }
            if (connection.responseCode != 200) throw HttpError(connection.responseCode)
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
