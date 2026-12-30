package dev.febry.tray

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkPermissionTest {
    @Test
    fun onlyAndroid17AndLaterRequireLocalNetworkPermission() {
        assertFalse(LocalNetworkPermission.isRequired(sdk = 29))
        assertFalse(LocalNetworkPermission.isRequired(sdk = 35))
        assertFalse(LocalNetworkPermission.isRequired(sdk = 36))
        assertTrue(LocalNetworkPermission.isRequired(sdk = 37))
        assertTrue(LocalNetworkPermission.isRequired(sdk = 38))
    }
}
