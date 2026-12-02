package de.bison.kochbuch.importer

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/** Was sich ohne schema.org-JSON aus einer Seite herauslesen lässt. */
data class HtmlParts(
    val title: String? = null,
    val ingredients: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val image: String? = null,
    val description: String? = null,
)

private fun Element.cleanText() = cleanText(text())

private fun texts(els: List<Element>) = els.map { it.ingredientText() }.filter { it.isNotBlank() && it.length < 400 }

/** „<span>250 g</span><strong>Kartoffeln</strong> geschält“ → „250 g Kartoffeln (geschält)“. */
private fun Element.ingredientText(): String {
    val strong = selectFirst("strong, b") ?: return cleanText()
    val full = cleanText()
    val name = strong.cleanText()
    val i = full.indexOf(name)
    if (name.isBlank() || i < 0) return full
    val before = full.substring(0, i).trim()
    val after = full.substring(i + name.length).trim().trim('(', ')', ',', ' ')
    return listOf(before, name).filter { it.isNotBlank() }.joinToString(" ") + if (after.isNotBlank()) " ($after)" else ""
}

/**
 * Ausweg für Seiten ohne JSON-LD: Microdata, bekannte WordPress-Rezept-Plugins und
 * zuletzt die Überschriften „Zutaten“ / „Zubereitung“ mit der Liste danach.
 */
fun parseHtmlFallback(html: String, url: String): HtmlParts {
    val doc = Jsoup.parse(html, url)
    val og = { p: String -> doc.selectFirst("meta[property=$p], meta[name=$p]")?.attr("content")?.let(::cleanText)?.ifBlank { null } }
    val title = og("og:title") ?: doc.title().ifBlank { null }
    val image = og("og:image")?.let { doc.selectFirst("meta[property=og:image]")?.absUrl("content")?.ifBlank { it } ?: it }
    val desc = og("og:description") ?: og("description")

    // 1) Microdata (itemprop=…)
    val md = doc.selectFirst("[itemtype~=(?i)schema.org/Recipe]")
    if (md != null) {
        val ing = texts(md.select("[itemprop=recipeIngredient], [itemprop=ingredients]"))
        val instEl = md.select("[itemprop=recipeInstructions]")
        val steps = instEl.flatMap { e ->
            val lis = e.select("li")
            if (lis.isNotEmpty()) texts(lis) else splitSteps(e.wholeText())
        }
        if (ing.isNotEmpty() || steps.isNotEmpty()) return HtmlParts(
            md.selectFirst("[itemprop=name]")?.cleanText() ?: title, ing, steps,
            md.selectFirst("img[itemprop=image]")?.absUrl("src")?.ifBlank { null } ?: image, desc,
        )
    }

    // 2) Bekannte Rezept-Plugins
    val plugins = listOf(
        ".wprm-recipe-ingredient" to ".wprm-recipe-instruction-text",
        ".tasty-recipes-ingredients li" to ".tasty-recipes-instructions li",
        ".mv-create-ingredients li" to ".mv-create-instructions li",
        ".ingredients li" to ".instructions li, .preparation li, .directions li",
        ".zutaten li" to ".zubereitung li",
    )
    for ((ingSel, stepSel) in plugins) {
        val ing = texts(doc.select(ingSel))
        val steps = texts(doc.select(stepSel))
        if (ing.size >= 2) return HtmlParts(title, ing, steps.ifEmpty { stepBlocks(doc) }, image, desc)
    }

    // 3) Überschriften „Zutaten“ … „Zubereitung“
    val ing = listAfterHeading(doc, Regex("^(zutaten|ingredients|du brauchst|das brauchst du|für den teig|für die)", RegexOption.IGNORE_CASE))
    val steps = stepBlocks(doc).ifEmpty {
        stepsAfterHeading(doc, Regex("^(zubereitung|anleitung|so geht|so wird|instructions|directions|method|schritt)", RegexOption.IGNORE_CASE))
    }
    return HtmlParts(title, ing, steps, image, desc)
}

/**
 * Schritte als eigene Blöcke (class „recipe-step“, „step“, „instruction“ …), oft mit
 * kurzer Überschrift + Text. „Schritt 3“-Beschriftungen werden entfernt.
 */
private fun stepBlocks(doc: Document): List<String> {
    val blocks = doc.select("[class~=(^|\\s|-)(recipe-)?(step|instruction)(s)?(-item)?(\\s|$)]")
        .filter { b -> b.parents().none { p -> p.className().split(' ').any { c -> c.matches(Regex("(recipe-)?(step|instruction)(s)?(-item)?")) } } }
    if (blocks.size < 2) return emptyList()
    return blocks.mapNotNull { b ->
        val head = b.selectFirst("h2, h3, h4, h5, strong")?.cleanText()?.takeIf { it.length < 120 }
        val label = Regex("^(Schritt|Step)\\s*\\d+\\s*:?\\s*", RegexOption.IGNORE_CASE)
        val paras = b.select("p").map { it.cleanText().replace(label, "") }.filter { it.length > 3 }
        val body = if (paras.isNotEmpty()) paras.joinToString(" ")
        else b.ownText().ifBlank { b.cleanText().replace(head ?: "", "") }
        val text = listOfNotNull(head?.ifBlank { null }, body.trim().ifBlank { null }).joinToString(": ")
            .replace(Regex("^(Schritt|Step)\\s*\\d+\\s*:?\\s*", RegexOption.IGNORE_CASE), "").trim()
        text.ifBlank { null }
    }.filter { it.length > 5 }
}

private fun headings(doc: Document, re: Regex) =
    doc.select("h1, h2, h3, h4, h5, h6, strong, b, p > span, .title, legend")
        .filter { val t = it.cleanText(); t.length <= 60 && re.containsMatchIn(t) }

/** Die erste Liste (ul/ol) nach einer passenden Überschrift. */
private fun listAfterHeading(doc: Document, re: Regex): List<String> {
    for (h in headings(doc, re)) {
        var el: Element? = h.closestBlock()
        repeat(6) {
            el = el?.nextElementSibling() ?: return@repeat
            val e = el!!
            val lis = if (e.tagName() in setOf("ul", "ol")) e.select("> li") else e.select("li")
            if (lis.size >= 2) return texts(lis)
            if (e.tagName().matches(Regex("h[1-4]"))) return@repeat
        }
        // Liste steckt weiter unten im selben Kasten (Portionswähler o. Ä. dazwischen)
        for (anc in h.parents().take(4)) {
            val all = anc.allElements
            val hi = all.indexOf(h)
            val list = anc.select("ul, ol").firstOrNull { l -> all.indexOf(l) > hi && l.select("> li").size >= 2 }
            if (list != null) return texts(list.select("> li"))
        }
    }
    return emptyList()
}

private fun stepsAfterHeading(doc: Document, re: Regex): List<String> {
    for (h in headings(doc, re)) {
        var el: Element? = h.closestBlock()
        val paras = mutableListOf<String>()
        for (i in 0 until 15) {
            el = el?.nextElementSibling() ?: break
            val e = el!!
            if (e.tagName().matches(Regex("h[1-4]")) && paras.isNotEmpty()) break
            if (e.tagName() == "ol" || e.tagName() == "ul") {
                val lis = texts(e.select("> li"))
                if (lis.isNotEmpty()) return lis
            }
            if (e.tagName() == "p" || e.tagName() == "div") {
                val t = e.cleanText()
                if (t.length in 15..1500) paras += t
            }
        }
        if (paras.isNotEmpty()) return paras
    }
    return emptyList()
}

/** Bei <strong>/<span>-Überschriften den umgebenden Block nehmen, damit nextElementSibling sinnvoll ist. */
private fun Element.closestBlock(): Element {
    var e = this
    while (e.tagName() in setOf("strong", "b", "span", "em") && e.parent() != null) e = e.parent()!!
    return e
}

private fun splitSteps(text: String): List<String> =
    cleanText(text).split(Regex("\\n+")).map { it.trim() }.filter { it.length > 3 }

// ---------------------------------------------------------------- Freitext (Social Media, OCR)

private val AMOUNT = Regex(
    "^([-•*·▪]\\s*)?(\\d+([.,/]\\d+)?\\s*(g|kg|mg|ml|l|cl|dl|el|tl|stk\\.?|stück|prise|prisen|pck\\.?|päckchen|dose|dosen|bund|zehe|zehen|becher|tasse|tassen|scheiben?|handvoll|msp\\.?)?\\b|½|¼|¾|⅓|etwas |eine? |ein paar|n\\.\\s?b\\.|salz|pfeffer)",
    RegexOption.IGNORE_CASE,
)
private val STEP_START = Regex("^(\\d+[.)]|schritt\\s*\\d+|[-•*]\\s)", RegexOption.IGNORE_CASE)

/**
 * Teilt freien Text (Bildunterschrift, OCR) in Zutaten und Zubereitung.
 * Zeilen nach „Zutaten“ mit Mengenangabe → Zutaten, nach „Zubereitung“ → Schritte.
 */
fun splitRecipeText(text: String): Pair<List<String>, List<String>> {
    val lines = text.replace("\r", "").split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    val ing = mutableListOf<String>()
    val steps = mutableListOf<String>()
    var mode = 0 // 0 = unbekannt, 1 = Zutaten, 2 = Zubereitung
    for (l in lines) {
        val low = l.lowercase().trimEnd(':', ' ')
        when {
            Regex("^(zutaten|ingredients|du brauchst|einkaufsliste)").containsMatchIn(low) && l.length < 40 -> { mode = 1; continue }
            Regex("^(zubereitung|anleitung|so geht|so wird|instructions|directions)").containsMatchIn(low) && l.length < 40 -> { mode = 2; continue }
        }
        val looksIngredient = l.length <= 70 && AMOUNT.containsMatchIn(l) && !l.endsWith(".")
        when {
            mode == 2 -> steps += l.replace(STEP_START, "").trim()
            mode == 1 && (looksIngredient || l.length <= 50) -> ing += l.removePrefix("-").removePrefix("•").trim()
            mode == 1 -> { mode = 2; steps += l }
            looksIngredient && steps.isEmpty() -> ing += l.removePrefix("-").removePrefix("•").trim()
            ing.isNotEmpty() -> steps += l.replace(STEP_START, "").trim()
        }
    }
    return ing to steps.filter { it.isNotBlank() }
}
