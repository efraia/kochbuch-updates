package de.bison.kochbuch

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.unit.Density
import de.bison.kochbuch.data.ThemeMode
import de.bison.kochbuch.ui.*
import java.io.File
import kotlin.test.Test

/**
 * Kein Test, sondern Vorschaubilder der PC-Ansicht: KOCHBUCH_SHOTS=<datenkopie>:<zielordner>[:<breite>x<höhe>,…[:dunkel]].
 * Nur mit einer KOPIE der Daten und ausgeschaltetem Sync benutzen.
 */
class DesignShots {
    @OptIn(ExperimentalTextApi::class)
    private class P(dir: File) : Platform by TestPlatform(dir) {
        override val canRemind = true
        override val scrollbars get() = DesktopScrollbars
        override val uiFont = FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { SystemFont("Inter", it) })
    }

    @Test fun bilder() {
        val arg = System.getenv("KOCHBUCH_SHOTS")?.split(':') ?: return
        val data = File(arg[0]); val out = File(arg[1]).apply { mkdirs() }
        val sizes = (arg.getOrNull(2)?.ifBlank { null } ?: "1260x860,1800x1000").split(',').map { s -> s.split('x').map(String::toInt) }
        val dark = arg.getOrNull(3) == "dunkel"
        for ((w, h) in sizes) for (name in listOf("rezepte", "rezept", "rezept-unten", "bearbeiten", "plan", "einkauf", "vorrat", "tabelle", "einstellungen")) {
            data.resolve("einstellungen.json").writeText("""{"syncMode":"AUS","autoSync":false,"themeMode":"HELL"}""")
            val nav = Nav()
            val scene = ImageComposeScene(w, h, Density(1f)) {
                val scope = rememberCoroutineScope()
                val state = remember {
                    AppState(P(data), scope).also { st ->
                        if (dark) st.updateSettings(st.settings.copy(themeMode = ThemeMode.DUNKEL))
                        val r = st.data.liveRecipes.maxByOrNull { it.ingredients.size + it.photos.size * 5 }
                        when (name) {
                            "rezept", "rezept-unten" -> r?.let { nav.push(Screen.RecipeDetail(it.id)) }
                            "bearbeiten" -> r?.let { nav.push(Screen.RecipeEdit(it, false)) }
                            "plan" -> nav.select(Tab.PLAN)
                            "einkauf" -> nav.select(Tab.EINKAUF)
                            "vorrat" -> nav.select(Tab.VORRAT)
                            "tabelle" -> { nav.select(Tab.VORRAT); st.updateSettings(st.settings.copy(pantryTable = true)) }
                            "einstellungen" -> nav.select(Tab.EINSTELLUNGEN)
                        }
                    }
                }
                App(state, nav)
            }
            var t = 0L
            repeat(40) {
                if (it in 20..27 && name == "rezept-unten") scene.sendPointerEvent(PointerEventType.Scroll, Offset(w * 0.7f, h * 0.7f), Offset(0f, 2f))
                scene.render(t); t += 50_000_000; Thread.sleep(25)
            }
            val png = scene.render(t).encodeToData()!!.bytes
            File(out, "$name-$w${if (dark) "-dunkel" else ""}.png").writeBytes(png)
            scene.close()
        }
    }
}
