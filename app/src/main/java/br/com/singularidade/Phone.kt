package br.com.singularidade

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone as PhoneData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Contact(val name: String, val number: String)

object Phone {
    private class Entry(val id: Long, val name: String, val number: String, val priority: Int)

    /** Um número por contato: o padrão; senão o celular; senão o primeiro. */
    suspend fun contacts(context: Context): List<Contact> = withContext(Dispatchers.IO) {
        val entries = mutableListOf<Entry>()
        runCatching { context.contentResolver.query(
            PhoneData.CONTENT_URI,
            arrayOf(
                PhoneData.CONTACT_ID, PhoneData.DISPLAY_NAME, PhoneData.NUMBER,
                PhoneData.TYPE, PhoneData.IS_SUPER_PRIMARY
            ),
            null, null, PhoneData.DISPLAY_NAME
        )?.use {
            while (it.moveToNext()) {
                val name = it.getString(1) ?: continue
                val number = it.getString(2) ?: continue
                val priority = when {
                    it.getInt(4) != 0 -> 2
                    it.getInt(3) == PhoneData.TYPE_MOBILE -> 1
                    else -> 0
                }
                entries += Entry(it.getLong(0), name, number, priority)
            }
        } }
        entries.groupBy { it.id }
            .map { (_, numbers) -> numbers.maxBy { it.priority } }
            // contato repetido em duas contas, com o mesmo número
            .distinctBy { Commands.key(it.name) to it.number.filter(Char::isDigit).takeLast(8) }
            .map { Contact(it.name, it.number) }
    }

    /**
     * Só abre o discador quando não há permissão, em números curtos (emergência),
     * em códigos com * ou # e quando [confirm] é pedido.
     */
    fun call(context: Context, number: String, confirm: Boolean = false) {
        val direct = !confirm && number.none { it == '*' || it == '#' } &&
            number.count(Char::isDigit) > 3 &&
            context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        Apps.start(
            context,
            Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
        )
    }
}
