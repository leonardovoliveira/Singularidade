package br.com.singularidade

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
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
        get() = prefs.getString("url", "") ?: ""
        set(v) = prefs.edit().putString("url", v.trim().trimEnd('/')).apply()

    var token: String
        get() = runCatching {
            val data = Base64.decode(prefs.getString("token", "")!!, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
            String(cipher.doFinal(data, 12, data.size - 12))
        }.getOrDefault("")
        set(v) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val data = cipher.iv + cipher.doFinal(v.trim().toByteArray())
            prefs.edit().putString("token", Base64.encodeToString(data, Base64.NO_WRAP)).apply()
        }

    /** Apelidos de apps que a pessoa ensinou. */
    fun appFor(said: String): String? = prefs.getString("apelido:$said", null)

    fun learn(said: String, component: String) = prefs.edit().putString("apelido:$said", component).apply()

    var voice: String
        get() = prefs.getString("voice", "") ?: ""
        set(v) = prefs.edit().putString("voice", v).apply()

    var useAi: Boolean
        get() = prefs.getBoolean("ai", true)
        set(v) = prefs.edit().putBoolean("ai", v).apply()

    var neuralVoice: Boolean
        get() = prefs.getBoolean("neural", true)
        set(v) = prefs.edit().putBoolean("neural", v).apply()

    var neuralName: String
        get() = prefs.getString("neuralName", "aoede") ?: "aoede"
        set(v) = prefs.edit().putString("neuralName", v).apply()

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
            Answer("Não consegui falar com o Home Assistant.", false)
        }
    }

    /** Gera a fala com a voz neural do Home Assistant e grava em [target]. */
    suspend fun speech(settings: Settings, text: String, voice: String, target: File) = withContext(Dispatchers.IO) {
        val engines = entities(settings, "tts.")
        val engine = engines.firstOrNull { "google_ai" in it || "gemini" in it }
            ?: engines.firstOrNull { "cloud" in it }
            ?: error("sem voz neural")
        val body = JSONObject().put("engine_id", engine).put("message", text)
        if ("cloud" !in engine) body.put("options", JSONObject().put("voice", voice))
        val path = JSONObject(request(settings, "/api/tts_get_url", body)).getString("path")
        val audio = URL(settings.url + path).openConnection() as HttpURLConnection
        audio.connectTimeout = 5_000
        audio.readTimeout = 20_000
        val partial = File(target.path + ".tmp")
        try {
            audio.inputStream.use { input -> partial.outputStream().use { input.copyTo(it) } }
            check(partial.length() > 0 && partial.renameTo(target))
        } finally {
            audio.disconnect()
            partial.delete()
        }
    }

    private class HttpError(val code: Int) : Exception()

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
        val connection = URL(settings.url + path).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer ${settings.token}")
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            if (connection.responseCode != 200) throw HttpError(connection.responseCode)
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
