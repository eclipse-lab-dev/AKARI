package com.example

import com.example.lyrics.Romaniser
import com.example.model.EqFilter
import com.example.model.EqShape
import com.example.model.BiquadCoeffs
import com.example.remote.EclipseRemoteConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EclipseRemoteConfigTest {

    @Test
    fun parseAppConfig_prefersStandardKeys() {
        val json = """
            {
              "apps": {
                "akari": {
                  "maintenanceMode": false,
                  "forceUpdate": true,
                  "minVersionCode": 3810040,
                  "forceUpdateMessage": "Please upgrade.",
                  "noticeBanner": {
                    "enabled": true,
                    "title": "New Release",
                    "message": "Check v4.2.8",
                    "severity": "success"
                  },
                  "banner": {
                    "enabled": true,
                    "title": "Old Banner",
                    "message": "Ignored"
                  },
                  "featureFlags": {
                    "sponsorblock_enabled": true,
                    "offline_downloads_enabled": "false"
                  },
                  "remoteVariables": {
                    "splash_duration_ms": "1800"
                  },
                  "remoteVars": {
                    "splash_duration_ms": "9999"
                  }
                }
              }
            }
        """.trimIndent()

        val cfg = EclipseRemoteConfig.parseAppConfig(json, "akari", 123L)
        assertNotNull(cfg)
        requireNotNull(cfg)

        assertEquals("New Release", cfg.banner?.title)
        assertEquals("1800", cfg.getRemoteVar("splash_duration_ms"))
        assertTrue(cfg.isFeatureEnabled("sponsorblock_enabled", false))
        assertFalse(cfg.isFeatureEnabled("offline_downloads_enabled", true))
        assertTrue(cfg.requiresForceUpdate(3810039))
        assertFalse(cfg.requiresForceUpdate(3810040))
        assertFalse(cfg.requiresForceUpdate(3810050))
        assertEquals("Please upgrade.", cfg.forceUpdateMessage)
    }

    @Test
    fun parseAppConfig_fallsBackToLegacyKeys() {
        val json = """
            {
              "apps": {
                "akari": {
                  "banner": {
                    "enabled": true,
                    "title": "Legacy Notice",
                    "message": "Still works"
                  },
                  "remoteVars": {
                    "default_audio_quality": "high"
                  }
                }
              }
            }
        """.trimIndent()

        val cfg = EclipseRemoteConfig.parseAppConfig(json, "akari")
        assertNotNull(cfg)
        requireNotNull(cfg)

        assertEquals("Legacy Notice", cfg.banner?.title)
        assertEquals("high", cfg.getRemoteVar("default_audio_quality"))
        assertFalse(cfg.requiresForceUpdate(1))
    }

    @Test
    fun parseAppConfig_returnsNullForMissingApp() {
        val cfg = EclipseRemoteConfig.parseAppConfig("""{"apps":{}}""", "akari")
        assertNull(cfg)
    }

    @Test
    fun romaniser_handlesLatinAndHangul() {
        assertFalse(Romaniser.needsRomanisation("Hello world"))
        assertEquals("Hello world", Romaniser.romanise("Hello world"))
        assertTrue(Romaniser.needsRomanisation("안녕"))
        assertEquals("annyeong", Romaniser.romanise("안녕"))
    }

    @Test
    fun biquadDesign_producesFiniteCoefficients() {
        val coeffs = BiquadCoeffs.design(EqFilter(EqShape.PK, 1000.0, 3.0, 1.0), 48000.0)
        assertTrue(coeffs.b0.isFinite())
        assertTrue(coeffs.b1.isFinite())
        assertTrue(coeffs.b2.isFinite())
        assertTrue(coeffs.a1.isFinite())
        assertTrue(coeffs.a2.isFinite())
    }
}
