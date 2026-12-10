package de.bison.kochbuch

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** „Technik & Quellen“ steht dreimal (App, README, Website) und soll überall gleich sein. */
class CreditsTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { it.resolve("settings.gradle.kts").exists() }

    @Test fun readmeGleich() {
        val text = root.resolve("README.md").readText()
        for (g in Credits.groups) {
            assertTrue("### ${g.title}\n" in text, g.title)
            for (e in g.entries) assertTrue("- **${e.name}** – ${e.use}\n" in text, e.name)
        }
    }

    @Test fun websiteGleich() {
        // Die Website liegt in einem eigenen Repo; ohne sie gibt es hier nichts zu vergleichen
        val text = root.resolve("web/public/technik.js").takeIf { it.exists() }?.readText() ?: return
        assertTrue(Credits.REPO_URL in text)
        for (g in Credits.groups) {
            assertTrue("['${g.title}', [" in text, g.title)
            for (e in g.entries) assertTrue("['${e.name}', '${e.use}']" in text, e.name)
        }
    }
}
