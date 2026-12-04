package it.matcive.haframe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyTest {

    private fun r(s: String, vararg secrets: String) = Privacy.redact(s, secrets.toList())

    @Test fun emailsAndPhones() {
        assertEquals("scrivi a <email> o <phone>", r("scrivi a mario.rossi@example.com o +39 333 1234567"))
    }

    @Test fun urlsKeepOnlySchemeAndPort() {
        assertEquals("GET https://<host>:8123 failed", r("GET https://casa-rossi.duckdns.org:8123/api/states?token=abc failed"))
        assertEquals("http://192.168.x.x:8123", r("http://192.168.1.50:8123/lovelace/0"))
        assertEquals("https://<host>", r("https://user:pass@photos.example.com/api/assets"))
    }

    @Test fun ipAddresses() {
        assertEquals("server 192.168.x.x, 10.0.x.x, 172.16.x.x", r("server 192.168.1.10, 10.0.0.2, 172.16.5.4"))
        assertEquals("pubblico <ip>", r("pubblico 93.45.12.7"))
        assertEquals("ip <ip>", r("ip fe80::1c2b:3a4d:5e6f:7a8b"))
        // non sono IP: versioni e orari restano leggibili
        assertEquals("versione 0.10.0 alle 06:35:45.123", r("versione 0.10.0 alle 06:35:45.123"))
    }

    @Test fun configuredValues() {
        val out = r("Lettura fallita: switch.presa_camera_mario non trovato su casa-rossi.local",
            "switch.presa_camera_mario", "presa_camera_mario", "casa-rossi.local")
        assertEquals("Lettura fallita: <redacted> non trovato su <redacted>", out)
        // solo parole intere: un album "Mare" non oscura "Mareggiata"
        assertEquals("<redacted> e Mareggiata", r("Mare e Mareggiata", "Mare"))
    }

    @Test fun tokensAndKeys() {
        val jwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiIxMjM0NTY3ODkwYWJjZGVmIn0.abcdefghijklmnopqrstuvwxyz123456"
        assertFalse(r("Authorization: Bearer $jwt").contains("eyJ"))
        assertEquals("x-api-key: <redacted>", r("x-api-key: secret123"))
        assertEquals("pin=<redacted>&next", r("pin=1234&next"))
        assertEquals("sha <redacted>", r("sha d3c3b064f23a66e7c37e16bcfc551ad0f17ab0525f65df22c35b6b9369273dbf"))
    }

    @Test fun photoFileNames() {
        assertEquals("open failed: /storage/emulated/0/Android/data/it.matcive.haframe/files/photos/<file>: ENOENT",
            r("open failed: /storage/emulated/0/Android/data/it.matcive.haframe/files/photos/Compleanno_Giulia.jpg: ENOENT"))
    }

    @Test fun stackTracesStayReadable() {
        val line = "at com.android.okhttp.internal.huc.HttpURLConnectionImpl.getResponse(HttpURLConnectionImpl.java:384)"
        assertEquals(line, r(line))
        val ours = "at it.matcive.haframe.Updater.checkNow\$lambda\$0(Updater.kt:109)"
        assertEquals(ours, r(ours))
        assertTrue(r("settingsPin=false").endsWith("false"))
    }

    @Test fun hostOfConfiguredUrl() {
        assertEquals("casa.duckdns.org", Privacy.host("https://casa.duckdns.org:8123/"))
        assertEquals("homeassistant.local", Privacy.host("http://homeassistant.local:8123"))
        assertNull(Privacy.host("http://192.168.1.10:8123"))
        assertNull(Privacy.host(""))
    }
}
