package br.com.singularidade

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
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

    var voice: String
        get() = prefs.getString("voice", "") ?: ""
        set(v) = prefs.edit().putString("voice", v).apply()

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

object HomeAssistant {
    /** Envia a frase ao Assist e devolve a resposta falada. */
    suspend fun ask(settings: Settings, text: String): String = withContext(Dispatchers.IO) {
        val url = settings.url
        val token = settings.token
        if (url.isEmpty() || token.isEmpty()) {
            return@withContext "Configure o Home Assistant segurando o dedo na singularidade."
        }
        var connection: HttpURLConnection? = null
        try {
            connection = URL("$url/api/conversation/process").openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.connectTimeout = 5_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("text", text).put("language", "pt-BR").toString()
            connection.outputStream.use { it.write(body.toByteArray()) }
            when (val code = connection.responseCode) {
                200 -> JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    .getJSONObject("response").getJSONObject("speech")
                    .getJSONObject("plain").getString("speech")
                401 -> "O Home Assistant recusou o token."
                else -> "O Home Assistant respondeu com erro $code."
            }
        } catch (e: Exception) {
            "Não consegui falar com o Home Assistant."
        } finally {
            connection?.disconnect()
        }
    }
}
