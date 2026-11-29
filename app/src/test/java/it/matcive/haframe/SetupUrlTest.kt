package it.matcive.haframe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SetupUrlTest {
    @Test fun addsSchemeAndDefaultPort() {
        assertEquals("http://192.168.1.10:8123", SetupActivity.normalize("192.168.1.10"))
        assertEquals("http://homeassistant.local:8123", SetupActivity.normalize(" homeassistant.local/ "))
    }

    @Test fun keepsExplicitValues() {
        assertEquals("http://192.168.1.10:8124", SetupActivity.normalize("192.168.1.10:8124"))
        assertEquals("https://casa.example.com", SetupActivity.normalize("https://casa.example.com/"))
        assertEquals("http://10.0.0.2:8123/lovelace/0", SetupActivity.normalize("10.0.0.2/lovelace/0"))
    }

    @Test fun rejectsInvalid() {
        assertNull(SetupActivity.normalize(""))
        assertNull(SetupActivity.normalize("http://"))
        assertNull(SetupActivity.normalize("not valid url"))
    }
}
