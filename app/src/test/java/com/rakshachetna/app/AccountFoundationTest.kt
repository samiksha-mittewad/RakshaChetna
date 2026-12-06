package com.rakshachetna.app

import com.rakshachetna.app.domain.model.ScopedContacts
import com.rakshachetna.app.domain.model.TrustedContact
import com.rakshachetna.app.domain.model.validEmail
import com.rakshachetna.app.domain.model.visibleAccountOwner
import com.rakshachetna.app.domain.model.validName
import com.rakshachetna.app.domain.model.validNewPassword
import org.junit.Assert.*
import org.junit.Test

class AccountFoundationTest {
    @Test
    fun validatesRegistrationInput() {
        assertTrue(validEmail(" person@example.com "))
        assertFalse(validEmail("person@example"))
        assertFalse(validName(" "))
        assertTrue(validNewPassword("a long password"))
        assertFalse(validNewPassword("1234567"))
        assertFalse(validNewPassword("é".repeat(37)))
    }

    @Test
    fun restorationAndRecoveryBlockAccountContactAccess() {
        assertNull(visibleAccountOwner("account-a", restoring = true, recovery = false))
        assertNull(visibleAccountOwner("account-a", restoring = false, recovery = true))
        assertEquals("account-a", visibleAccountOwner("account-a", restoring = false, recovery = false))
    }

    @Test
    fun contactsAreVisibleOnlyToTheirAuthenticatedOwner() {
        val contact = TrustedContact("id", "Test", "1234567")
        val snapshot = ScopedContacts("account-a", listOf(contact))
        assertEquals(listOf(contact), snapshot.forOwner("account-a"))
        assertTrue(snapshot.forOwner("account-b").isEmpty())
        assertTrue(snapshot.forOwner(null).isEmpty())
    }
}
