package com.rakshachetna.app.domain.model

internal fun validEmail(value: String): Boolean =
    value.trim().length <= 254 && value.trim().matches(Regex("""[^@\s]+@[^@\s]+\.[^@\s]+"""))

internal fun validNewPassword(value: String): Boolean =
    value.length >= 8 && value.encodeToByteArray().size <= 72 && value.isNotBlank()

internal fun validName(value: String): Boolean = value.trim().length in 1..120

internal fun visibleAccountOwner(owner: String?, restoring: Boolean, recovery: Boolean): String? =
    owner.takeUnless { restoring || recovery }

internal data class ScopedContacts(val owner: String? = null, val items: List<TrustedContact> = emptyList()) {
    fun forOwner(activeOwner: String?): List<TrustedContact> =
        if (activeOwner != null && owner == activeOwner) items else emptyList()
}
