package com.kumo.player

import com.kumo.player.player.PinCryptoHelper
import com.kumo.player.player.PinLockoutState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultPinManagerTest {

    @Test
    fun deriveHash_produces256BitKeyWithUniqueSaltPerCreation() {
        val salt1 = PinCryptoHelper.generateSalt()
        val salt2 = PinCryptoHelper.generateSalt()
        assertEquals(PinCryptoHelper.SALT_BYTES, salt1.size)
        assertEquals(PinCryptoHelper.SALT_BYTES, salt2.size)
        assertFalse(salt1.contentEquals(salt2))

        val hash1 = PinCryptoHelper.deriveHash("4289", salt1)
        val hash2 = PinCryptoHelper.deriveHash("4289", salt2)
        assertEquals(32, hash1.size)
        assertEquals(32, hash2.size)
        assertFalse(hash1.contentEquals(hash2))
    }

    @Test
    fun verifyPin_acceptsCorrectPinAndRejectsInvalidPin() {
        val salt = PinCryptoHelper.generateSalt()
        val hash = PinCryptoHelper.deriveHash("1357", salt)

        assertTrue(PinCryptoHelper.verifyPin("1357", salt, hash))
        assertFalse(PinCryptoHelper.verifyPin("1358", salt, hash))
        assertFalse(PinCryptoHelper.verifyPin("135", salt, hash))
        assertFalse(PinCryptoHelper.verifyPin("abcd", salt, hash))

        val encodedSalt = PinCryptoHelper.encodeHex(salt)
        val encodedHash = PinCryptoHelper.encodeHex(hash)
        val decodedSalt = PinCryptoHelper.decodeHex(encodedSalt)
        val decodedHash = PinCryptoHelper.decodeHex(encodedHash)
        assertNotNull(decodedSalt)
        assertNotNull(decodedHash)
        assertTrue(PinCryptoHelper.verifyPin("1357", decodedSalt!!, decodedHash!!))
    }

    @Test
    fun lockout_locks30SecondsAfter5FailuresAndUnlocksAfterCooldown() {
        var state = PinLockoutState()
        val baseTimeMs = 1_700_000_000_000L

        // 4 consecutive failures do not trigger lockout yet
        for (attempt in 1..4) {
            state = PinCryptoHelper.onFailedAttempt(state, baseTimeMs + attempt * 100L)
            assertEquals(attempt, state.failedAttempts)
            assertEquals(0L, PinCryptoHelper.remainingLockoutMs(state, baseTimeMs + attempt * 100L))
        }

        // 5th consecutive failure triggers 30,000 ms lockout
        val fail5Time = baseTimeMs + 500L
        state = PinCryptoHelper.onFailedAttempt(state, fail5Time)
        assertEquals(5, state.failedAttempts)
        assertEquals(30_000L, PinCryptoHelper.remainingLockoutMs(state, fail5Time))
        assertEquals(15_000L, PinCryptoHelper.remainingLockoutMs(state, fail5Time + 15_000L))

        // After 30 seconds cooldown expires, lockout remaining is 0 and next failure restarts cycle
        val afterCooldown = fail5Time + 30_000L
        assertEquals(0L, PinCryptoHelper.remainingLockoutMs(state, afterCooldown))

        val postCooldownFailure = PinCryptoHelper.onFailedAttempt(state, afterCooldown + 1_000L)
        assertEquals(1, postCooldownFailure.failedAttempts)
        assertEquals(0L, postCooldownFailure.lockoutUntilMs)
    }
}
