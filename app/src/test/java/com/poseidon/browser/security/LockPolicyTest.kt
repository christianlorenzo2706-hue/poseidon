package com.poseidon.browser.security

import com.poseidon.browser.security.LockPolicy.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockPolicyTest {
    @Test fun disabledNeverLocks() {
        Event.entries.forEach { assertFalse(LockPolicy.shouldLock(false, it, 10_000, 0, 0, true)) }
    }

    @Test fun immediateEvents() {
        listOf(Event.APP_START, Event.SCREEN_OFF, Event.DEVICE_LOCKED, Event.TASK_REMOVED).forEach {
            assertTrue(LockPolicy.shouldLock(true, it, 0, null, 300, false))
        }
    }

    @Test fun backgroundDelays() {
        val bg = 1_000L
        assertTrue(LockPolicy.shouldLock(true, Event.RETURN_FROM_BACKGROUND, bg, bg, 0, true))
        assertFalse(LockPolicy.shouldLock(true, Event.RETURN_FROM_BACKGROUND, bg + 29_999, bg, 30, true))
        assertTrue(LockPolicy.shouldLock(true, Event.RETURN_FROM_BACKGROUND, bg + 30_000, bg, 30, true))
        assertFalse(LockPolicy.shouldLock(true, Event.RETURN_FROM_BACKGROUND, bg + 59_000, bg, 60, true))
        assertTrue(LockPolicy.shouldLock(true, Event.RETURN_FROM_BACKGROUND, bg + 300_000, bg, 300, true))
        assertFalse(LockPolicy.shouldLock(true, Event.RETURN_FROM_BACKGROUND, bg + 999_999, bg, 0, false))
        assertFalse(LockPolicy.shouldLock(true, Event.RETURN_FROM_BACKGROUND, bg, null, 0, true))
    }

    @Test fun lockout() {
        assertEquals(0, LockPolicy.lockoutMillis(4))
        assertEquals(30_000, LockPolicy.lockoutMillis(5))
        assertEquals(300_000, LockPolicy.lockoutMillis(12))
    }

    @Test fun credentialRules() {
        assertTrue(LockPolicy.isValidPin("1234"))
        assertFalse(LockPolicy.isValidPin("12a4"))
        assertFalse(LockPolicy.isValidPin("123"))
        assertFalse(LockPolicy.isValidPassword("abc"))
    }

    @Test fun pbkdf2IsDeterministicAndSalted() {
        val salt1 = ByteArray(16) { 1 }
        val salt2 = ByteArray(16) { 2 }
        val a = CredentialStore.derive("1234", salt1, 1000)
        val b = CredentialStore.derive("1234", salt1, 1000)
        val c = CredentialStore.derive("1234", salt2, 1000)
        assertTrue(a.contentEquals(b))
        assertFalse(a.contentEquals(c))
        assertEquals(32, a.size)
    }
}
