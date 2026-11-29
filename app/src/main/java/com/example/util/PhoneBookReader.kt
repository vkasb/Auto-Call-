package com.example.util

import android.content.Context
import android.provider.ContactsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DevicePhoneContact(
    val lookupKey: String,
    val name: String,
    val rawPhone: String,
    val normalizedPhone: String
)

object PhoneBookReader {

    suspend fun loadPhoneContacts(
        context: Context,
        defaultPlus91: Boolean
    ): List<DevicePhoneContact> = withContext(Dispatchers.IO) {
        val result = linkedMapOf<String, DevicePhoneContact>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val sortOrder = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC"

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            sortOrder
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
            val phoneIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

            while (cursor.moveToNext()) {
                val id = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                val raw = if (phoneIdx >= 0) cursor.getString(phoneIdx).orEmpty().trim() else ""
                val normalized = PhoneNormalizer.normalize(raw, defaultPlus91)
                if (PhoneNormalizer.isValidPhone(normalized) && !result.containsKey(normalized)) {
                    result[normalized] = DevicePhoneContact(
                        lookupKey = "${id}_$normalized",
                        name = name.ifBlank { normalized },
                        rawPhone = raw,
                        normalizedPhone = normalized
                    )
                }
            }
        }
        result.values.toList()
    }
}
