package it.matcive.haframe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChangelogTest {

    private val json: String by lazy {
        listOf("src/main/assets/changelog.json", "app/src/main/assets/changelog.json")
            .map { File(it) }.first { it.exists() }.readText()
    }

    /** Ogni nuova versione deve avere le sue novità, in entrambe le lingue. */
    @Test fun currentVersionHasChangelog() {
        for (lang in listOf("it", "en")) {
            val top = Changelog.parse(json, lang).first()
            assertEquals(BuildConfig.VERSION_NAME, top.version)
            assertEquals(BuildConfig.VERSION_CODE, top.code)
            assertTrue(top.items.isNotEmpty())
        }
    }

    @Test fun bothLanguagesHaveSameVersions() {
        val it = Changelog.parse(json, "it")
        val en = Changelog.parse(json, "en")
        assertEquals(it.map { it.code }, en.map { it.code })
        it.zip(en).forEach { (a, b) -> assertEquals(a.version, a.items.size, b.items.size) }
        assertEquals(it.map { it.code }.distinct(), it.map { it.code })
    }

    @Test fun fallsBackToEnglish() {
        val entries = Changelog.parse("""[{"version":"1.0","code":1,"en":["x"]}]""", "de")
        assertEquals(listOf("x"), entries.single().items)
    }

    @Test fun newSinceLastSeen() {
        val all = Changelog.parse(
            """[{"version":"0.8","code":11,"en":["a"]},{"version":"0.10","code":15,"en":["c"]},{"version":"0.9","code":14,"en":["b"]}]""",
            "en"
        )
        assertEquals(listOf(15, 14, 11), all.map { it.code })                    // ordinate dalla più recente
        assertEquals(listOf(15, 14), Changelog.newSince(all, 12, 15).map { it.code })
        assertEquals(listOf(15), Changelog.newSince(all, 0, 15).map { it.code })   // mai viste: solo l'attuale
        assertEquals(emptyList<Int>(), Changelog.newSince(all, 15, 15).map { it.code })
        assertEquals(listOf(14), Changelog.newSince(all, 11, 14).map { it.code })  // voci future ignorate
    }
}
