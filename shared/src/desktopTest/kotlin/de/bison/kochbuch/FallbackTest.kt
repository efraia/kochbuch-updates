package de.bison.kochbuch

import de.bison.kochbuch.importer.importFromUrl
import de.bison.kochbuch.importer.parseRecipeHtml
import de.bison.kochbuch.importer.splitRecipeText
import kotlin.test.*

class FallbackTest {
    @Test fun microdata() {
        val html = """<html><head><title>x</title></head><body><div itemscope itemtype="http://schema.org/Recipe">
            <h1 itemprop="name">Pfannkuchen</h1>
            <ul><li itemprop="recipeIngredient">250 g Mehl</li><li itemprop="recipeIngredient">3 Eier</li></ul>
            <div itemprop="recipeInstructions"><ol><li>Verrühren.</li><li>Ausbacken.</li></ol></div></div></body></html>"""
        val r = parseRecipeHtml(html, "https://x").recipe
        assertEquals("Pfannkuchen", r.title)
        assertEquals(listOf("250 g Mehl", "3 Eier"), r.ingredients)
        assertEquals("1. Verrühren.\n\n2. Ausbacken.", r.steps)
    }

    @Test fun wordpressPlugin() {
        val html = """<html><head><meta property="og:title" content="Blog-Kuchen"><meta property="og:image" content="https://x/k.jpg"></head><body>
            <ul><li class="wprm-recipe-ingredient">200 g Zucker</li><li class="wprm-recipe-ingredient">100 g Butter</li></ul>
            <div class="wprm-recipe-instruction-text">Alles mischen.</div><div class="wprm-recipe-instruction-text">Backen.</div></body></html>"""
        val imp = parseRecipeHtml(html, "https://x")
        assertEquals(2, imp.recipe.ingredients.size)
        assertTrue(imp.recipe.steps.contains("2. Backen."))
        assertEquals(listOf("https://x/k.jpg"), imp.imageUrls)
    }

    @Test fun ueberschriften() {
        val html = """<html><head><title>Omas Gulasch</title></head><body><article>
            <h2>Zutaten für 4 Personen</h2><ul><li>1 kg Rindfleisch</li><li>500 g Zwiebeln</li><li>2 EL Paprikapulver</li></ul>
            <h2>Zubereitung</h2><p>Das Fleisch in Würfel schneiden und scharf anbraten.</p><p>Zwiebeln dazu und 2 Stunden schmoren lassen.</p>
            <h2>Kommentare</h2><p>Lecker!!! Das koche ich wieder.</p></article></body></html>"""
        val r = parseRecipeHtml(html, "https://x").recipe
        assertEquals(3, r.ingredients.size)
        assertEquals(2, r.steps.split("\n\n").size, r.steps)
        assertFalse(r.steps.contains("Lecker"))
    }

    @Test fun bildunterschrift() {
        val (ing, steps) = splitRecipeText("""Schnelle Tomatensuppe 🍅
            Zutaten:
            - 1 Dose Tomaten
            - 1 Zwiebel
            - 200 ml Sahne
            Zubereitung:
            1. Zwiebel andünsten.
            2. Tomaten und Sahne dazu, pürieren.""".trimIndent())
        assertEquals(listOf("1 Dose Tomaten", "1 Zwiebel", "200 ml Sahne"), ing)
        assertEquals(listOf("Zwiebel andünsten.", "Tomaten und Sahne dazu, pürieren."), steps)
    }

    /** Nur mit KOCHBUCH_LIVE_URLS="url1 url2 …" – prüft echte Seiten über das Netz. */
    @Test fun live() {
        val urls = System.getenv("KOCHBUCH_LIVE_URLS")?.split(' ')?.filter { it.isNotBlank() } ?: return
        for (u in urls) {
            val r = runCatching { importFromUrl(u) }
            r.onSuccess { println("LIVE ${it.recipe.ingredients.size} Zutaten · ${it.recipe.steps.split("\n\n").count { s -> s.isNotBlank() }} Schritte · Bild ${it.imageUrls.isNotEmpty()} · ${it.recipe.title} · $u") }
                .onSuccess { println("ZUTATEN " + it.recipe.ingredients.take(4)); println("SCHRITTE " + it.recipe.steps.take(400)) }
                .onFailure { println("LIVE FEHLER ${it.message} · $u") }
        }
    }
}

class FallbackTest2 {
    @Test fun schrittBloeckeUndVerschachtelteZutaten() {
        val html = """<html><head><meta property="og:title" content="Gulasch"></head><body>
            <div class="ingredient-list"><div class="head"><h2>Zutaten</h2><div><button>-</button><button>+</button></div></div>
              <ul><li><span>8 EL</span><div><strong>Bratöl</strong></div></li><li><span>450 g</span><div><strong>Zwiebeln</strong> <span>in Ringe</span></div></li></ul></div>
            <div class="flex-1">
              <div class="mt-12 recipe-step"><div class="mb-4"><span>Schritt</span><span>1</span><h2>Ofen vorheizen</h2></div><p>Den Backofen auf 200 °C vorheizen.</p></div>
              <div class="mt-12 recipe-step"><div class="mb-4"><span>Schritt</span><span>2</span><h2>Zwiebeln schmoren</h2></div><p>Öl erhitzen und Zwiebeln schmoren.</p><ul><li>450 g Zwiebeln</li></ul></div>
            </div><h2>Tipps</h2><p>Bla bla bla bla bla bla.</p></body></html>"""
        val r = de.bison.kochbuch.importer.parseRecipeHtml(html, "https://x").recipe
        kotlin.test.assertEquals(listOf("8 EL Bratöl", "450 g Zwiebeln (in Ringe)"), r.ingredients)
        kotlin.test.assertEquals("1. Ofen vorheizen: Den Backofen auf 200 °C vorheizen.\n\n2. Zwiebeln schmoren: Öl erhitzen und Zwiebeln schmoren.", r.steps)
    }
}
