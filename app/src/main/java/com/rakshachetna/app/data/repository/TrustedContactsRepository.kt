package com.rakshachetna.app.data.repository

import com.rakshachetna.app.data.local.LocalPreferences
import com.rakshachetna.app.domain.model.TrustedContact
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

internal class TrustedContactsRepository(private val source: LocalPreferences) {
    private val entries = MutableStateFlow(source.readContacts())
    val contacts = entries.asStateFlow()

    fun save(id: String?, name: String, phone: String) {
        val contact = TrustedContact(id ?: UUID.randomUUID().toString(), name.trim(), phone.trim())
        val existing = entries.value
        val updated = if (id == null) existing + contact else existing.map {
            if (it.id == id) contact else it
        }
        source.writeContacts(updated)
        entries.value = updated
    }

    fun remove(id: String) {
        val updated = entries.value.filterNot { it.id == id }
        source.writeContacts(updated)
        entries.value = updated
    }
}
