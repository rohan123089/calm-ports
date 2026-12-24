package com.rohan.calmports.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.util.Locale

/** Minimal contact entry kept on device for Universal Search. */
data class Contact(
    val id: String,
    val name: String,
    val phone: String,
)

/** Pure normalization and deduplication helpers for contact lists. */
object ContactFormat {
    /** Strips all non-digit characters so equivalent phone formats share a key. */
    fun digitsKey(phone: String): String = phone.filter { it.isDigit() }

    /**
     * Keeps one entry per normalized name + digits key, drops blank names,
     * prefers entries with a phone number when a name has both, and sorts by name.
     */
    fun dedupe(raw: List<Contact>): List<Contact> {
        val cleaned = raw.mapNotNull { entry ->
            val name = entry.name.trim()
            if (name.isEmpty()) return@mapNotNull null
            entry.copy(name = name, phone = entry.phone.trim())
        }

        val namesWithPhone = cleaned
            .filter { it.phone.isNotEmpty() }
            .map { it.name.lowercase(Locale.ROOT) }
            .toSet()

        val seen = LinkedHashMap<Pair<String, String>, Contact>()
        for (contact in cleaned) {
            val nameKey = contact.name.lowercase(Locale.ROOT)
            if (contact.phone.isEmpty() && nameKey in namesWithPhone) continue
            val key = nameKey to digitsKey(contact.phone)
            val existing = seen[key]
            if (existing == null || (existing.phone.isEmpty() && contact.phone.isNotEmpty())) {
                seen[key] = contact
            }
        }

        return seen.values.sortedWith(
            compareBy<Contact>({ it.name.lowercase(Locale.ROOT) }, { it.phone }),
        )
    }
}

/** Reads contacts from the device address book (optional runtime READ_CONTACTS). */
object ContactsReader {
    const val PERMISSION = Manifest.permission.READ_CONTACTS

    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun read(ctx: Context, limit: Int = 5_000): List<Contact> {
        if (limit <= 0 || !hasPermission(ctx)) return emptyList()
        return runCatching {
            val rows = ArrayList<Contact>()
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone._ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                ),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC",
            )?.use { c ->
                val maxRawRows = if (limit > Int.MAX_VALUE / 4) Int.MAX_VALUE else limit * 4
                while (c.moveToNext() && rows.size < maxRawRows) {
                    rows.add(
                        Contact(
                            id = c.getString(0).orEmpty(),
                            name = c.getString(1).orEmpty(),
                            phone = c.getString(2).orEmpty(),
                        ),
                    )
                }
            }
            ContactFormat.dedupe(rows).take(limit)
        }.getOrDefault(emptyList())
    }
}
