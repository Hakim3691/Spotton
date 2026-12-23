package com.daemonlogic.spotton.storage.session

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SessionVaultTest {
    private fun chars(value: String): CharArray = value.toCharArray()

    @Test
    fun `vault starts locked`() {
        val vault = SessionVault()
        assertTrue(vault.isLocked)
        assertFalse(vault.isUnlocked)
        assertNull(vault.withCredentials { _, _ -> "unreachable" })
    }

    @Test
    fun `unlock copies credentials and does not keep caller buffers`() {
        val vault = SessionVault()
        val key = chars("key-123")
        val secret = chars("secret-456")
        vault.unlock(key, secret)
        assertTrue(vault.isUnlocked)

        // Wiping the caller buffers must not affect the vault copy.
        SessionVault.wipe(key)
        SessionVault.wipe(secret)
        val seen = vault.withCredentials { k, s -> String(k) to String(s) }
        assertEquals("key-123" to "secret-456", seen)
    }

    @Test
    fun `lock overwrites both buffers with zeros and drops references`() {
        val vault = SessionVault()
        vault.unlock(chars("key-123"), chars("secret-456"))
        val (keyRef, secretRef) = vault.buffersForTest()
        val heldKey = keyRef!!
        val heldSecret = secretRef!!

        vault.lock()

        assertTrue(vault.isLocked)
        assertNull(vault.withCredentials { _, _ -> "unreachable" })
        assertArrayEquals(CharArray(7) { '\u0000' }, heldKey)
        assertArrayEquals(CharArray(10) { '\u0000' }, heldSecret)
        assertEquals('\u0000', heldKey[0])
        assertEquals('\u0000', heldSecret[0])
    }

    @Test
    fun `withCredentials gives copies and wipes them after use`() {
        val vault = SessionVault()
        vault.unlock(chars("key-123"), chars("secret-456"))
        var seenKey: CharArray? = null
        var seenSecret: CharArray? = null
        vault.withCredentials { k, s ->
            seenKey = k
            seenSecret = s
        }
        assertArrayEquals(CharArray(7) { '\u0000' }, seenKey!!)
        assertArrayEquals(CharArray(10) { '\u0000' }, seenSecret!!)
        // The vault itself is still unlocked.
        assertTrue(vault.isUnlocked)
    }

    @Test
    fun `unlock again wipes old buffers before storing new ones`() {
        val vault = SessionVault()
        vault.unlock(chars("old-key"), chars("old-secret"))
        val (oldKey, oldSecret) = vault.buffersForTest()
        val heldOldKey = oldKey!!
        val heldOldSecret = oldSecret!!

        vault.unlock(chars("new"), chars("newer"))

        assertArrayEquals(CharArray(7) { '\u0000' }, heldOldKey)
        assertArrayEquals(CharArray(10) { '\u0000' }, heldOldSecret)
        assertEquals("new" to "newer", vault.withCredentials { k, s -> String(k) to String(s) })
    }

    @Test
    fun `background inside grace keeps the session`() {
        val vault = SessionVault(backgroundGraceMs = 30_000L)
        vault.unlock(chars("key"), chars("secret"))
        vault.onBackgrounded(nowMs = 1_000L)
        assertFalse(vault.onForegrounded(nowMs = 30_999L))
        assertTrue(vault.isUnlocked)
    }

    @Test
    fun `background beyond grace wipes the session on return`() {
        val vault = SessionVault(backgroundGraceMs = 30_000L)
        vault.unlock(chars("key"), chars("secret"))
        val (keyRef, secretRef) = vault.buffersForTest()
        vault.onBackgrounded(nowMs = 1_000L)
        assertTrue(vault.onForegrounded(nowMs = 31_000L))
        assertTrue(vault.isLocked)
        assertArrayEquals(CharArray(3) { '\u0000' }, keyRef!!)
        assertArrayEquals(CharArray(6) { '\u0000' }, secretRef!!)
    }

    @Test
    fun `background expiry check wipes while still backgrounded`() {
        val vault = SessionVault(backgroundGraceMs = 30_000L)
        vault.unlock(chars("key"), chars("secret"))
        vault.onBackgrounded(nowMs = 1_000L)
        assertFalse(vault.lockIfBackgroundExpired(nowMs = 30_999L))
        assertTrue(vault.isUnlocked)
        assertTrue(vault.lockIfBackgroundExpired(nowMs = 31_000L))
        assertTrue(vault.isLocked)
        // A second check is a no-op.
        assertFalse(vault.lockIfBackgroundExpired(nowMs = 40_000L))
    }

    @Test
    fun `backgrounding while locked does not arm a wipe`() {
        val vault = SessionVault(backgroundGraceMs = 0L)
        vault.onBackgrounded(nowMs = 0L)
        vault.unlock(chars("key"), chars("secret"))
        assertFalse(vault.onForegrounded(nowMs = 10_000L))
        assertTrue(vault.isUnlocked)
    }
}
