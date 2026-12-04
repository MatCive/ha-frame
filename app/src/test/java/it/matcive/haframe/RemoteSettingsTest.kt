package it.matcive.haframe

import it.matcive.haframe.RemoteSettings.Check
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSettingsTest {

    private fun ok(v: Any) = Check.Ok(v)
    private fun bad(code: String) = Check.Invalid(code)

    @Test fun switches() {
        assertEquals(ok(true), RemoteSettings.check("shuffle", "switch", "true"))
        assertEquals(ok(false), RemoteSettings.check("shuffle", "switch", " off "))
        assertEquals(bad("invalid_value"), RemoteSettings.check("shuffle", "switch", "maybe"))
    }

    @Test fun listsOnlyAcceptKnownChoices() {
        val values = listOf("fade", "slide", "zoom", "random")
        assertEquals(ok("zoom"), RemoteSettings.check("transition", "list", "zoom", values))
        assertEquals(bad("invalid_choice"), RemoteSettings.check("transition", "list", "explode", values))
    }

    @Test fun pins() {
        assertEquals(ok(""), RemoteSettings.check("web_pin", "text", ""))
        assertEquals(ok("123456"), RemoteSettings.check("web_pin", "text", "123456"))
        assertEquals(bad("invalid_pin"), RemoteSettings.check("web_pin", "text", "123"))
        assertEquals(bad("invalid_pin"), RemoteSettings.check("upload_pin", "number", "12a4"))
    }

    @Test fun numbersAndPort() {
        assertEquals(ok("30"), RemoteSettings.check("slide_interval", "number", "030"))
        assertEquals(bad("invalid_number"), RemoteSettings.check("slide_interval", "number", "-5"))
        assertEquals(bad("invalid_number"), RemoteSettings.check("slide_interval", "number", "abc"))
        assertEquals(bad("invalid_port"), RemoteSettings.check("web_port", "number", "80"))
        assertEquals(ok("8081"), RemoteSettings.check("web_port", "number", "8081"))
    }

    @Test fun addressesAreNormalizedLikeTheSetup() {
        assertEquals(ok("http://192.168.1.10:8123"), RemoteSettings.check("ha_url", "text", "192.168.1.10"))
        assertEquals(bad("invalid_url"), RemoteSettings.check("ha_url", "text", ""))
        assertEquals(bad("invalid_url"), RemoteSettings.check("ha_url", "text", "http:/x"))
        assertEquals(ok(""), RemoteSettings.check("immich_url", "text", ""))
        assertEquals(bad("invalid_url"), RemoteSettings.check("update_url", "text", "ftp://x"))
    }

    @Test fun entities() {
        assertEquals(ok("switch.presa_tablet"), RemoteSettings.check("charge_switch_entity", "text", "switch.presa_tablet"))
        assertEquals(bad("invalid_entity"), RemoteSettings.check("charge_switch_entity", "text", "presa tablet"))
    }

    @Test fun freeTextRejectsNewlines() {
        assertEquals(ok("abc"), RemoteSettings.check("ha_token", "text", " abc "))
        assertEquals(bad("invalid_value"), RemoteSettings.check("ha_token", "text", "a\nb"))
    }

    @Test fun secretsAreNeverSentToThePage() {
        assertTrue("ha_token" in RemoteSettings.SECRETS && "immich_key" in RemoteSettings.SECRETS)
        assertTrue("web_pin" in RemoteSettings.SECRETS && "settings_pin" in RemoteSettings.SECRETS)
    }
}
