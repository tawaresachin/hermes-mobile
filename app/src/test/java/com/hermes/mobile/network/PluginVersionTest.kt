package com.hermes.mobile.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginVersionTest {
    @Test
    fun comparesNumericComponents() {
        assertTrue(PluginVersion.atLeast("0.1.0", "0.1.0"))
        assertTrue(PluginVersion.atLeast("0.1.2", "0.1.0"))
        assertTrue(PluginVersion.atLeast("0.10.0", "0.1.0"))
        assertTrue(PluginVersion.atLeast("1.0.0", "0.1.0"))
        assertFalse(PluginVersion.atLeast("0.0.51", "0.1.0"))
        assertFalse(PluginVersion.atLeast("0.0.9", "0.1.0"))
    }

    @Test
    fun handlesSuffixesAndInvalidInput() {
        assertTrue(PluginVersion.atLeast("v0.1.0-beta", "0.1.0"))
        assertFalse(PluginVersion.atLeast("", "0.1.0"))
        assertFalse(PluginVersion.atLeast(null, "0.1.0"))
        assertFalse(PluginVersion.atLeast("dev", "0.1.0"))
    }
}
