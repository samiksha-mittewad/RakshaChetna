package com.rakshachetna.app.data.remote

import com.rakshachetna.app.domain.model.TrustedContact
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal class AccountContacts(client: SupabaseClient) {
    private val table = client.from("trusted_contacts")

    suspend fun list(owner: String): List<TrustedContact> = table.select {
        filter { eq("user_id", owner) }
    }.decodeList<JsonObject>().map { row ->
        check(row.getValue("user_id").jsonPrimitive.content == owner)
        TrustedContact(
            row.getValue("id").jsonPrimitive.content,
            row.getValue("name").jsonPrimitive.content,
            row.getValue("phone").jsonPrimitive.content
        )
    }.sortedBy { it.name.lowercase() }

    suspend fun save(owner: String, id: String?, name: String, phone: String) {
        val values = buildJsonObject {
            put("name", name.trim())
            put("phone", phone.trim())
            if (id == null) put("user_id", owner)
        }
        if (id == null) table.insert(values)
        else table.update(values) { filter { eq("user_id", owner); eq("id", id) } }
    }

    suspend fun remove(owner: String, id: String) {
        table.delete { filter { eq("user_id", owner); eq("id", id) } }
    }
}
