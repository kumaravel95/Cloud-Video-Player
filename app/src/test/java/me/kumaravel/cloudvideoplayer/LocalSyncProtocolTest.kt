package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.util.LocalSyncProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSyncProtocolTest {

    @Test
    fun hashNormalizesWhitespaceAndCase() {
        assertEquals(
            LocalSyncProtocol.hashSyncKey("ab12cd"),
            LocalSyncProtocol.hashSyncKey("  AB12CD  ")
        )
    }

    @Test
    fun hashesMatchComparesSecurely() {
        val h1 = LocalSyncProtocol.hashSyncKey("HOME99")
        val h2 = LocalSyncProtocol.hashSyncKey("OTHER1")
        assertTrue(LocalSyncProtocol.hashesMatch(h1, h1.uppercase()))
        assertFalse(LocalSyncProtocol.hashesMatch(h1, h2))
        assertFalse(LocalSyncProtocol.hashesMatch(h1, null))
    }

    @Test
    fun allowsOnlyPrivateLanAndLoopbackIpv4() {
        assertTrue(LocalSyncProtocol.isAllowedLanHost("192.168.1.42"))
        assertTrue(LocalSyncProtocol.isAllowedLanHost("10.0.2.15"))
        assertTrue(LocalSyncProtocol.isAllowedLanHost("172.16.0.5"))
        assertTrue(LocalSyncProtocol.isAllowedLanHost("127.0.0.1"))
        assertFalse(LocalSyncProtocol.isAllowedLanHost("8.8.8.8"))
        assertFalse(LocalSyncProtocol.isAllowedLanHost("1.1.1.1"))
        assertFalse(LocalSyncProtocol.isAllowedLanHost("not-an-ip"))
    }
}
