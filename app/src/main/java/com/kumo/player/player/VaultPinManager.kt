package com.kumo.player.player

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class PinLockoutState(
    val failedAttempts: Int = 0,
    val lockoutUntilMs: Long = 0L
)

sealed class PinVerifyResult {
    data object Success : PinVerifyResult()
    data class Invalid(val remainingAttempts: Int) : PinVerifyResult()
    data class LockedOut(val remainingMs: Long) : PinVerifyResult()
}

object PinCryptoHelper {
    const val PIN_LENGTH = 4
    const val PBKDF2_ITERATIONS = 65_536
    const val KEY_LENGTH_BITS = 256
    const val SALT_BYTES = 16
    const val MAX_FAILED_ATTEMPTS = 5
    const val LOCKOUT_DURATION_MS = 30_000L

    private const val ALGORITHM = "PBKDF2WithHmacSHA256"

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }
    }

    fun generateSalt(random: SecureRandom = SecureRandom()): ByteArray {
        return ByteArray(SALT_BYTES).also { random.nextBytes(it) }
    }

    fun deriveHash(pin: String, salt: ByteArray): ByteArray {
        require(isValidPinFormat(pin)) { "El PIN debe tener exactamente 4 dígitos" }
        require(salt.size == SALT_BYTES) { "Salt inválido" }
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun verifyPin(pin: String, salt: ByteArray, storedHash: ByteArray): Boolean {
        if (!isValidPinFormat(pin) || salt.size != SALT_BYTES || storedHash.isEmpty()) {
            return false
        }
        val computed = deriveHash(pin, salt)
        return MessageDigest.isEqual(computed, storedHash)
    }

    fun remainingLockoutMs(state: PinLockoutState, nowMs: Long): Long {
        if (state.lockoutUntilMs <= nowMs) return 0L
        return state.lockoutUntilMs - nowMs
    }

    fun onFailedAttempt(state: PinLockoutState, nowMs: Long): PinLockoutState {
        val baseAttempts = if (state.lockoutUntilMs > 0L && nowMs >= state.lockoutUntilMs) {
            0
        } else {
            state.failedAttempts.coerceAtLeast(0)
        }
        val nextAttempts = baseAttempts + 1
        return if (nextAttempts >= MAX_FAILED_ATTEMPTS) {
            PinLockoutState(
                failedAttempts = nextAttempts,
                lockoutUntilMs = nowMs + LOCKOUT_DURATION_MS
            )
        } else {
            PinLockoutState(
                failedAttempts = nextAttempts,
                lockoutUntilMs = 0L
            )
        }
    }

    fun encodeHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        val hexDigits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hexDigits[v ushr 4]
            chars[i * 2 + 1] = hexDigits[v and 0x0F]
        }
        return String(chars)
    }

    fun decodeHex(hex: String): ByteArray? {
        if (hex.length % 2 != 0 || hex.isEmpty()) return null
        return runCatching {
            ByteArray(hex.length / 2) { index ->
                val hi = hex[index * 2].digitToInt(16)
                val lo = hex[index * 2 + 1].digitToInt(16)
                ((hi shl 4) or lo).toByte()
            }
        }.getOrNull()
    }
}

class VaultPinManager(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun isPinConfigured(): Boolean {
        val hash = prefs.getString(KEY_PIN_HASH, null)
        val salt = prefs.getString(KEY_PIN_SALT, null)
        return !hash.isNullOrBlank() && !salt.isNullOrBlank()
    }

    fun getLockoutRemainingMs(nowMs: Long = System.currentTimeMillis()): Long {
        val state = readLockoutState()
        return PinCryptoHelper.remainingLockoutMs(state, nowMs)
    }

    suspend fun setPin(pin: String): Boolean = withContext(Dispatchers.Default) {
        if (!PinCryptoHelper.isValidPinFormat(pin)) return@withContext false
        val salt = PinCryptoHelper.generateSalt()
        val hash = PinCryptoHelper.deriveHash(pin, salt)
        prefs.edit()
            .putString(KEY_PIN_SALT, PinCryptoHelper.encodeHex(salt))
            .putString(KEY_PIN_HASH, PinCryptoHelper.encodeHex(hash))
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
            .commit()
    }

    suspend fun clearPin() = withContext(Dispatchers.Default) {
        prefs.edit()
            .remove(KEY_PIN_SALT)
            .remove(KEY_PIN_HASH)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
            .commit()
    }

    suspend fun verifyPin(
        pin: String,
        nowMs: Long = System.currentTimeMillis()
    ): PinVerifyResult = withContext(Dispatchers.Default) {
        val currentLockout = readLockoutState()
        val remainingLockout = PinCryptoHelper.remainingLockoutMs(currentLockout, nowMs)
        if (remainingLockout > 0L) {
            return@withContext PinVerifyResult.LockedOut(remainingLockout)
        }

        val saltHex = prefs.getString(KEY_PIN_SALT, null)
        val hashHex = prefs.getString(KEY_PIN_HASH, null)
        val salt = saltHex?.let(PinCryptoHelper::decodeHex)
        val storedHash = hashHex?.let(PinCryptoHelper::decodeHex)
        if (salt == null || storedHash == null) {
            return@withContext PinVerifyResult.Invalid(0)
        }

        val matches = PinCryptoHelper.verifyPin(pin, salt, storedHash)
        if (matches) {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
                .commit()
            PinVerifyResult.Success
        } else {
            val nextState = PinCryptoHelper.onFailedAttempt(currentLockout, nowMs)
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, nextState.failedAttempts)
                .putLong(KEY_LOCKOUT_UNTIL_MS, nextState.lockoutUntilMs)
                .commit()
            if (nextState.lockoutUntilMs > nowMs) {
                PinVerifyResult.LockedOut(nextState.lockoutUntilMs - nowMs)
            } else {
                val remainingAttempts =
                    (PinCryptoHelper.MAX_FAILED_ATTEMPTS - nextState.failedAttempts).coerceAtLeast(0)
                PinVerifyResult.Invalid(remainingAttempts)
            }
        }
    }

    private fun readLockoutState(): PinLockoutState {
        return PinLockoutState(
            failedAttempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0),
            lockoutUntilMs = prefs.getLong(KEY_LOCKOUT_UNTIL_MS, 0L)
        )
    }

    private companion object {
        const val PREFS_NAME = "kumo_preferences"
        const val KEY_PIN_HASH = "vault_pin_hash"
        const val KEY_PIN_SALT = "vault_pin_salt"
        const val KEY_FAILED_ATTEMPTS = "vault_pin_failed_attempts"
        const val KEY_LOCKOUT_UNTIL_MS = "vault_pin_lockout_until_ms"
    }
}
