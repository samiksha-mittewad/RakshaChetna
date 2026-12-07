package com.rakshachetna.app.ui.screens

import android.content.Context
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.rakshachetna.app.data.remote.SupabaseBackend
import com.rakshachetna.app.ui.components.*
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

internal class EmergencySettings(context: Context) {
    private val prefs = context.getSharedPreferences(com.rakshachetna.app.core.PrototypeConfig.preferencesName, Context.MODE_PRIVATE)
    var prompts by mutableStateOf(prefs.getBoolean("prompts", false))
        private set
    var seconds by mutableIntStateOf(prefs.getInt("countdown", 20).coerceIn(10, 60))
        private set
    fun updatePrompts(value: Boolean) { prompts = value; prefs.edit { putBoolean("prompts", value) } }
    fun cycleCountdown() { seconds = if (seconds >= 60) 10 else seconds + 10; prefs.edit { putInt("countdown", seconds) } }
}

@Composable
internal fun SafetyPreferencesScreen(owner: String?, settings: EmergencySettings, onBack: () -> Unit) {
    val context = LocalContext.current
    val client = remember(context) { SupabaseBackend.get(context).client }
    val scope = rememberCoroutineScope()
    var remote by remember(owner) { mutableStateOf<Boolean?>(null) }
    var message by remember(owner) { mutableStateOf<String?>(null) }
    var busy by remember(owner) { mutableStateOf(false) }

    suspend fun readPreference(update: Boolean? = null) {
        val id = owner ?: return
        val sdk = client ?: return
        busy = true
        message = null
        try {
            check(sdk.auth.currentSessionOrNull()?.user?.id == id)
            val table = sdk.from("safety_preferences")
            if (update != null) table.update(buildJsonObject { put("share_location_on_sos", update) }) {
                filter { eq("user_id", id) }
            }
            val row = table.select { filter { eq("user_id", id) } }.decodeList<JsonObject>().single()
            check(row.getValue("user_id").jsonPrimitive.content == id)
            check(sdk.auth.currentSessionOrNull()?.user?.id == id)
            remote = row.getValue("share_location_on_sos").jsonPrimitive.boolean
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "Could not sync the account preference. Try reloading."
        } finally { busy = false }
    }

    LaunchedEffect(owner) { readPreference() }
    SafetyPage {
        BackButton(onBack)
        PageHeading("Safety preferences")
        RiskFixture(settings.seconds)
        SafetyPanel {
            PanelTitle("On this device")
            Text("Experimental high and critical risk confirmation")
            Checkbox(checked = settings.prompts, onCheckedChange = settings::updatePrompts)
            TextButton(onClick = settings::cycleCountdown) { Text("Countdown: ${settings.seconds} seconds · Change") }
            SupportingText("Monitoring permissions and location and microphone opt-ins are managed per session in Monitor.")
        }
        SafetyPanel {
            PanelTitle("Synced account preference")
            SupportingText("Location still requires your consent for every message or incident.")
            if (owner == null) SupportingText("Sign in to manage your account preference.")
            remote?.let { current ->
                Text("Offer location for SOS: ${if (current) "On" else "Off"}")
                TextButton(enabled = !busy, onClick = { scope.launch { readPreference(!current) } }) {
                    Text(if (current) "Turn off" else "Turn on")
                }
            }
            if (busy) SupportingText("Syncing…")
            message?.let { SupportingText(it) }
            if (owner != null) TextButton(enabled = !busy, onClick = { scope.launch { readPreference() } }) {
                Text("Reload account preference")
            }
        }
    }
}
