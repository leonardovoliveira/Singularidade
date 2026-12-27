package br.com.singularidade

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings as AndroidSettings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class AppInfo(val label: String, val component: ComponentName, val icon: ImageBitmap)

object Apps {
    // ícones prontos: só recarrega o de um app que foi instalado ou atualizado
    private val cache = ConcurrentHashMap<String, AppInfo>()

    suspend fun load(context: Context): List<AppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val updated = HashMap<String, Long>()
        pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .mapNotNull {
                runCatching {
                    val name = it.activityInfo.packageName
                    val time = updated.getOrPut(name) { pm.getPackageInfo(name, 0).lastUpdateTime }
                    val component = ComponentName(name, it.activityInfo.name)
                    val label = it.loadLabel(pm).toString()
                    val key = "${component.flattenToString()}|$time|$label"
                    cache.getOrPut(key) {
                        AppInfo(label, component, it.loadIcon(pm).toBitmap(144, 144).asImageBitmap())
                    }
                }.getOrNull() // um app com defeito não derruba a lista
            }
            .sortedBy { Commands.plain(it.label) }
    }

    fun open(context: Context, app: AppInfo) = start(
        context,
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
    )

    fun details(context: Context, app: AppInfo) = start(
        context,
        Intent(
            AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", app.component.packageName, null)
        )
    )

    fun search(context: Context, query: String) = start(
        context,
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query)))
    )

    /** Pede ao app de música para tocar; devolve false se nenhum aceitar. */
    fun play(context: Context, query: String): Boolean = start(
        context,
        Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, query)
    )

    fun start(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            )
        }.isSuccess
    }
}
