package com.rakshachetna.app.data.local

import android.content.Context
import androidx.core.content.edit
import com.rakshachetna.app.core.PrototypeConfig
import com.rakshachetna.app.domain.model.Appearance
import com.rakshachetna.app.domain.model.TrustedContact
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class LocalPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PrototypeConfig.preferencesName, Context.MODE_PRIVATE)

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(value) { prefs.edit { putBoolean("onboarded", value) } }

    var appearance: Appearance
        get() = Appearance.entries.firstOrNull { it.name == prefs.getString("appearance", null) }
            ?: Appearance.System
        set(value) { prefs.edit { putString("appearance", value.name) } }

    fun readContacts(): List<TrustedContact> {
        val raw = prefs.getString("contacts", null) ?: return emptyList()
        val contacts = try {
            JSONArray(raw)
        } catch (_: JSONException) {
            return emptyList()
        }
        return buildList {
            for (index in 0 until contacts.length()) {
                val row = contacts.optJSONObject(index) ?: continue
                val id = row.optString("id")
                val name = row.optString("name")
                val phone = row.optString("phone")
                if (id.isNotBlank() && name.isNotBlank() && phone.isNotBlank()) {
                    add(TrustedContact(id, name, phone))
                }
            }
        }
    }

    fun writeContacts(contacts: List<TrustedContact>) {
        val rows = JSONArray()
        contacts.forEach { contact ->
            rows.put(JSONObject().put("id", contact.id).put("name", contact.name).put("phone", contact.phone))
        }
        prefs.edit { putString("contacts", rows.toString()) }
    }
}
