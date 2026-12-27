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
    suspend fun contacts(context: Context): List<Contact> = withContext(Dispatchers.IO) {
        val list = mutableListOf<Contact>()
        context.contentResolver.query(
            PhoneData.CONTENT_URI,
            arrayOf(PhoneData.DISPLAY_NAME, PhoneData.NUMBER),
            null, null, PhoneData.DISPLAY_NAME
        )?.use {
            while (it.moveToNext()) {
                val name = it.getString(0) ?: continue
                val number = it.getString(1) ?: continue
                list += Contact(name, number)
            }
        }
        // o mesmo número costuma aparecer duas vezes (telefone e WhatsApp)
        list.distinctBy { it.name to it.number.filter(Char::isDigit).takeLast(8) }
    }

    /** Sem permissão, ou em números curtos (emergência), só abre o discador. */
    fun call(context: Context, number: String) {
        val direct = number.count(Char::isDigit) > 3 &&
            context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        Apps.start(
            context,
            Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
        )
    }
}
