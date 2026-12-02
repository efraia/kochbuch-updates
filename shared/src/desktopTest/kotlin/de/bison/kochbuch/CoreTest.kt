package de.bison.kochbuch

import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.searchStaples
import de.bison.kochbuch.importer.isoMinutes
import de.bison.kochbuch.importer.parseRecipeHtml
import de.bison.kochbuch.plan.ingredientCore
import de.bison.kochbuch.plan.inPantry
import de.bison.kochbuch.sync.FolderBackend
import de.bison.kochbuch.sync.syncNow
import java.nio.file.Files
import kotlin.test.*

class MergeTest {
    @Test fun neuereAenderungGewinnt() {
        val a = Recipe(id = "1", title = "alt", updatedAt = 100)
        val b = a.copy(title = "neu", updatedAt = 200)
        assertEquals("neu", mergeLists(listOf(a), listOf(b)).single().title)
        assertEquals("neu", mergeLists(listOf(b), listOf(a)).single().title)
    }

    @Test fun loeschenGewinntGegenAeltereBearbeitung() {
        val edited = Recipe(id = "1", title = "bearbeitet", updatedAt = 100)
        val deleted = Recipe(id = "1", title = "x", updatedAt = 200, deleted = true)
        assertTrue(mergeLists(listOf(edited), listOf(deleted)).single().deleted)
        assertTrue(mergeLists(listOf(deleted), listOf(edited)).single().deleted)
    }

    @Test fun spaetereBearbeitungHoltGeloeschtesZurueck() {
        val deleted = Recipe(id = "1", updatedAt = 100, deleted = true)
        val edited = Recipe(id = "1", title = "wieder da", updatedAt = 200)
        assertFalse(mergeLists(listOf(deleted), listOf(edited)).single().deleted)
    }

    @Test fun gleicherZeitstempelLoeschungGewinnt() {
        val a = Recipe(id = "1", updatedAt = 100)
        val d = a.copy(deleted = true)
        assertTrue(mergeLists(listOf(a), listOf(d)).single().deleted)
        assertTrue(mergeLists(listOf(d), listOf(a)).single().deleted)
    }

    @Test fun beideSeitenBehaltenIhreNeuen() {
        val l = CookbookData(recipes = listOf(Recipe(id = "a")), pantry = listOf(PantryItem(id = "p")))
        val r = CookbookData(recipes = listOf(Recipe(id = "b")), plan = listOf(PlanEntry(id = "x")))
        val m = merge(l, r)
        assertEquals(setOf("a", "b"), m.recipes.map { it.id }.toSet())
        assertEquals(1, m.pantry.size); assertEquals(1, m.plan.size)
    }

    @Test fun zweiGeraeteUeberOrdner() {
        val cloud = Files.createTempDirectory("kb-cloud").toFile()
        val pc = Store(Files.createTempDirectory("kb-pc").toFile())
        val handy = Store(Files.createTempDirectory("kb-handy").toFile())
        val backend = FolderBackend(cloud.path)

        val foto = pc.savePhoto(byteArrayOf(1, 2, 3))
        val pcData = CookbookData(recipes = listOf(Recipe(id = "r1", title = "Lasagne", photos = listOf(foto), updatedAt = 10)))
        val r1 = syncNow(backend, pc, pcData)
        assertEquals(1, r1.uploaded)

        val handyData = CookbookData(pantry = listOf(PantryItem(id = "p1", name = "Mehl", updatedAt = 20)))
        val r2 = syncNow(backend, handy, handyData)
        assertEquals(1, r2.downloaded)
        assertTrue(handy.photoFile(foto).exists())
        assertEquals(1, r2.data.liveRecipes.size); assertEquals(1, r2.data.livePantry.size)

        // Handy löscht das Rezept, PC bearbeitet es vorher → Löschung gewinnt
        val handyDel = r2.data.copy(recipes = r2.data.recipes.map { it.copy(deleted = true, updatedAt = 40) })
        syncNow(backend, handy, handyDel)
        val pcEdit = r1.data.copy(recipes = r1.data.recipes.map { it.copy(title = "Lasagne 2", updatedAt = 30) })
        val r3 = syncNow(backend, pc, pcEdit)
        assertTrue(r3.data.liveRecipes.isEmpty())
        assertEquals(1, r3.data.livePantry.size)
    }

    @Test fun konfliktkopieWirdEingearbeitet() {
        val cloud = Files.createTempDirectory("kb-cloud").toFile()
        val pc = Store(Files.createTempDirectory("kb-pc").toFile())
        val backend = FolderBackend(cloud.path)
        syncNow(backend, pc, CookbookData(recipes = listOf(Recipe(id = "a"))))
        java.io.File(cloud, "kochbuch (conflicted copy 2026-12-01 101010).json")
            .writeBytes(encodeData(CookbookData(recipes = listOf(Recipe(id = "b")))))
        val r = syncNow(backend, pc, CookbookData(recipes = listOf(Recipe(id = "a"))))
        assertEquals(setOf("a", "b"), r.data.recipes.map { it.id }.toSet())
        assertTrue(backend.conflictCopies().isEmpty())
    }
}

class ImportTest {
    /** Gespeicherte Rezeptseiten liegen nur lokal (fremde Inhalte, nicht im Repo) – fehlen sie, wird übersprungen. */
    private fun res(n: String): String? = javaClass.getResource("/$n")?.readText()

    @Test fun chefkoch() {
        val html = res("chefkoch.html") ?: return
        val r = parseRecipeHtml(html, "https://www.chefkoch.de/x")
        println(r.recipe)
        assertTrue(r.fromStructuredData)
        assertTrue(r.recipe.title.isNotBlank())
        assertTrue(r.recipe.ingredients.size >= 3, "Zutaten: ${r.recipe.ingredients}")
        assertTrue(r.recipe.steps.length > 50)
        assertTrue(r.imageUrls.isNotEmpty())
    }

    @Test fun allrecipesMitGraph() {
        val html = res("allrecipes.html") ?: return
        val r = parseRecipeHtml(html, "https://www.allrecipes.com/x")
        println(r.recipe)
        assertTrue(r.fromStructuredData)
        assertTrue(r.recipe.ingredients.size >= 5)
        assertTrue(r.recipe.steps.startsWith("1. "))
        assertNotNull(r.recipe.timeMinutes)
    }

    @Test fun howToSectionUndGraph() {
        val html = """<html><head><script type="application/ld+json">{"@context":"https://schema.org","@graph":[
            {"@type":"WebPage","name":"x"},
            {"@type":["Recipe","Thing"],"name":"Test &amp; Co","recipeYield":["4","4 Portionen"],"totalTime":"PT1H15M",
             "recipeIngredient":["200 g Mehl","2 Eier"],
             "image":{"@type":"ImageObject","url":"https://x/bild.jpg"},
             "recipeInstructions":[{"@type":"HowToSection","name":"Teig","itemListElement":[{"@type":"HowToStep","text":"Mischen."},{"@type":"HowToStep","text":"Kneten."}]},
                                   {"@type":"HowToSection","name":"Backen","itemListElement":[{"@type":"HowToStep","text":"Backen."}]}]}]}
            </script></head></html>"""
        val r = parseRecipeHtml(html, "u")
        assertEquals("Test & Co", r.recipe.title)
        assertEquals("4", r.recipe.servings)
        assertEquals(75, r.recipe.timeMinutes)
        assertEquals(listOf("https://x/bild.jpg"), r.imageUrls)
        assertEquals("— Teig —\n\n1. Mischen.\n\n2. Kneten.\n\n— Backen —\n\n1. Backen.", r.recipe.steps)
    }

    @Test fun fallbackOhneStrukturdaten() {
        val html = """<html><head><meta property="og:title" content="Omas Kuchen"><meta property="og:image" content="https://x/k.jpg"></head></html>"""
        val r = parseRecipeHtml(html, "https://x")
        assertFalse(r.fromStructuredData)
        assertEquals("Omas Kuchen", r.recipe.title)
        assertEquals("https://x", r.recipe.sourceUrl)
    }

    @Test fun dauer() {
        assertEquals(90, isoMinutes("PT1H30M")); assertEquals(20, isoMinutes("PT20M")); assertNull(isoMinutes("PT0S"))
    }
}

class FoodTest {
    @Test fun grundliste() {
        assertEquals("Zwiebeln", searchStaples("zwieb").first().name)
        assertTrue(searchStaples("mehl").any { it.name.startsWith("Weizenmehl") })
    }

    @Test fun zutatAbgleich() {
        assertEquals("mehl", ingredientCore("200 g Mehl, gesiebt"))
        assertEquals("zwiebeln", ingredientCore("2 große Zwiebeln"))
        val pantry = listOf(PantryItem(name = "Weizenmehl Type 405"), PantryItem(name = "Zwiebeln"))
        assertNotNull(inPantry("2 große Zwiebeln, gewürfelt", pantry))
        assertNull(inPantry("1 Dose Tomaten", pantry))
        assertNotNull(inPantry("40 g Mehl", pantry))
        assertNull(inPantry("1 Dose Kokosmilch", listOf(PantryItem(name = "Milch"))))
        assertNotNull(inPantry("500 ml Milch", listOf(PantryItem(name = "Milch"))))
        assertNotNull(inPantry("1 Zwiebel", listOf(PantryItem(name = "Rote Zwiebeln"))))
    }
}
