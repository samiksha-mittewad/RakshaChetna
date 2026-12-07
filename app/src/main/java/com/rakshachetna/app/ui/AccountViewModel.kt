package com.rakshachetna.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rakshachetna.app.data.remote.AccountContacts
import com.rakshachetna.app.data.remote.ConfirmRedirect
import com.rakshachetna.app.data.remote.RecoveryRedirect
import com.rakshachetna.app.data.remote.SupabaseBackend
import com.rakshachetna.app.data.repository.IncidentRepository
import com.rakshachetna.app.domain.model.ScopedContacts
import com.rakshachetna.app.domain.model.isValidContact
import com.rakshachetna.app.domain.model.validEmail
import com.rakshachetna.app.domain.model.validName
import com.rakshachetna.app.domain.model.validNewPassword
import com.rakshachetna.app.domain.model.visibleAccountOwner
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.serialization.builtins.ListSerializer
import com.rakshachetna.app.data.local.AccountCache
import com.rakshachetna.app.domain.model.TrustedContact
import io.github.jan.supabase.auth.status.RefreshFailureCause
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal data class AccountState(
    val configured: Boolean,
    val restoring: Boolean,
    val owner: String? = null,
    val recovery: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val refreshFailed: Boolean = false,
    val offlineOwner: String? = null
) {
    val contactOwner get() = visibleAccountOwner(owner ?: offlineOwner, restoring, recovery)
}

internal data class CloudContactsState(
    val data: ScopedContacts = ScopedContacts(),
    val cachedAt: Long? = null,
    val usingCache: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null
)

internal class AccountViewModel(application: Application) : AndroidViewModel(application) {
    private val backend = SupabaseBackend.get(application)
    private val auth = backend.client?.auth
    private val cloud = backend.client?.let(::AccountContacts)
    private val contactCache = AccountCache("contacts", ListSerializer(TrustedContact.serializer()),
        { backend.storage.read(it) }, { name, value -> backend.storage.write(name, value) })
    private var contactJob: Job? = null
    private val authUi = MutableStateFlow(AccountState(auth != null, auth != null))
    private val contactUi = MutableStateFlow(CloudContactsState())
    val state = authUi.asStateFlow()
    val contacts = contactUi.asStateFlow()

    private val recoveryRestored = viewModelScope.async {
        if (auth != null && backend.storage.read("recovery") == "active") {
            authUi.update { it.copy(recovery = true) }
        }
    }

    init {
        if (auth != null) viewModelScope.launch {
            recoveryRestored.await()
            auth.sessionStatus.collect { status ->
                val owner = (status as? SessionStatus.Authenticated)?.session?.user?.id
                val previous = authUi.value.contactOwner
                @Suppress("DEPRECATION")
                val offline = if (status is SessionStatus.RefreshFailure && status.cause is RefreshFailureCause.NetworkError) {
                    backend.storage.loadSession()?.user?.id
                } else null
                if (owner != null && previous != owner && !authUi.value.recovery) {
                    IncidentRepository.get(getApplication<Application>()).resume(owner)
                }
                if (previous != (owner ?: offline)) {
                    contactJob?.cancel()
                    contactUi.value = CloudContactsState()
                }
                authUi.update {
                    it.copy(
                        owner = owner,
                        offlineOwner = offline,
                        restoring = status is SessionStatus.Initializing,
                        refreshFailed = status is SessionStatus.RefreshFailure,
                        message = if (status is SessionStatus.RefreshFailure)
                            "The session could not refresh. Check your connection." else it.message
                    )
                }
            }
        }
    }

    fun login(email: String, password: String) {
        if (!validEmail(email) || password.isBlank()) return
        run("Sign-in failed. Check your credentials, email verification, and connection.") {
            signInWith(Email) {
                this.email = email.trim()
                this.password = password
            }
            backend.storage.write("pending", null)
        }
    }

    fun register(name: String, email: String, password: String) {
        if (!validName(name) || !validEmail(email) || !validNewPassword(password)) return
        run("Registration failed. Check your details and connection, then try again.") {
            backend.storage.write("pending", "confirm")
            signUpWith(Email, redirectUrl = ConfirmRedirect) {
                this.email = email.trim()
                this.password = password
                data = buildJsonObject { put("full_name", name.trim()) }
            }
            message("Check your email for a confirmation link. Open it on this device.")
        }
    }

    fun reset(email: String) {
        if (!validEmail(email)) return
        run("The reset request failed. Check your connection and try again.") {
            backend.storage.write("pending", "recovery")
            resetPasswordForEmail(email.trim(), redirectUrl = RecoveryRedirect)
            message("If this email has an account, open the reset link on this device.")
        }
    }

    fun acceptLink(kind: String, code: String?) = run(
        "The link could not be verified. Request a new link on this device."
    ) {
        if (authUi.value.recovery || currentSessionOrNull() != null) {
            message("Sign out of the current session before opening a new account link.")
            return@run
        }
        check(code != null && backend.storage.read("pending") == kind)
        val recovery = kind == "recovery"
        if (recovery) {
            backend.storage.write("recovery", "active")
            authUi.update { it.copy(recovery = true) }
        }
        try {
            exchangeCodeForSession(code)
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            if (recovery && currentSessionOrNull() == null) endRecovery()
            throw failure
        }
        backend.storage.write("pending", null)
        message(if (recovery) "Choose a new password." else "Email confirmed. You are signed in.")
    }

    fun updatePassword(password: String) {
        if (!validNewPassword(password) || !authUi.value.recovery) return
        run("The password could not be changed. Check your connection and try again.") {
            updateUser { this.password = password }
            clearSession()
            endRecovery()
            message("Password updated. Sign in with your new password.")
        }
    }

    fun logout() = run("The session could not be cleared. Try signing out again.") {
        authUi.value.contactOwner?.let { IncidentRepository.get(getApplication<Application>()).pause(it) }
        contactJob?.cancel()
        contactUi.value = CloudContactsState()
        authUi.update { it.copy(owner = null, offlineOwner = null) }
        com.rakshachetna.app.services.SafetyMonitoringService.stop(getApplication<Application>())
        try {
            if (currentSessionOrNull() != null) signOut()
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
        }
        clearSession()
        backend.storage.write("pending", null)
        endRecovery()
        contactUi.value = CloudContactsState()
        message("Signed out on this device.")
    }

    fun refreshContacts() = refreshContacts(allowNetwork = true)

    fun refreshContacts(allowNetwork: Boolean) =
        contactOperation(readOnly = true, allowNetwork = allowNetwork) { _, _ -> }

    fun saveContact(id: String?, name: String, phone: String) {
        if (!isValidContact(name, phone) || !validName(name)) return
        contactOperation { repository, owner -> repository.save(owner, id, name, phone) }
    }

    fun removeContact(id: String) = contactOperation { repository, owner -> repository.remove(owner, id) }

    private fun contactOperation(
        readOnly: Boolean = false,
        allowNetwork: Boolean = true,
        action: suspend (AccountContacts, String) -> Unit
    ) {
        val repository = cloud ?: return
        val snapshot = authUi.value
        val owner = snapshot.contactOwner ?: return
        if (snapshot.recovery || snapshot.busy || contactUi.value.busy) return
        contactUi.update { it.copy(busy = true, message = null) }
        contactJob = viewModelScope.launch {
            try {
                if (contactUi.value.cachedAt == null) {
                    val cached = try {
                        contactCache.load(owner)
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        null
                    }
                    if (cached != null && authUi.value.contactOwner == owner) {
                        contactUi.update { it.copy(data = ScopedContacts(owner, cached.data),
                            cachedAt = cached.savedAt, usingCache = true) }
                    }
                }
                if (!allowNetwork || auth?.currentSessionOrNull()?.user?.id != owner) {
                    if (!readOnly) error("Online session required")
                    contactUi.update { it.copy(busy = false, usingCache = true) }
                    return@launch
                }
                action(repository, owner)
                val rows = repository.list(owner)
                if (authUi.value.contactOwner == owner) {
                    contactCache.save(owner, rows)
                    if (authUi.value.contactOwner == owner) {
                        contactUi.value = CloudContactsState(ScopedContacts(owner, rows), cachedAt = System.currentTimeMillis())
                    }
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (authUi.value.contactOwner == owner) {
                    contactUi.update { it.copy(busy = false, usingCache = it.cachedAt != null,
                        message = "Could not sync contacts. Check your connection and reload before retrying.") }
                }
            }
        }
    }

    private suspend fun endRecovery() {
        backend.storage.write("recovery", null)
        authUi.update { it.copy(recovery = false, owner = null, offlineOwner = null, refreshFailed = false) }
    }

    private fun message(text: String) { authUi.update { it.copy(message = text) } }

    private fun run(error: String, action: suspend Auth.() -> Unit) {
        val sdk = auth ?: return
        if (authUi.value.busy) return
        authUi.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                recoveryRestored.await()
                sdk.awaitInitialization()
                sdk.action()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                message(error)
            } finally {
                authUi.update { it.copy(busy = false) }
            }
        }
    }
}
