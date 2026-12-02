package de.bison.kochbuch.importer

import de.bison.kochbuch.data.Recipe
import de.bison.kochbuch.sync.http
import kotlinx.serialization.json.*
import okhttp3.Request

const val USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

data class ImportedRecipe(val recipe: Recipe, val imageUrls: List<String>, val fromStructuredData: Boolean) {
    /** Wurden Zutaten oder Zubereitung gefunden? */
    val complete get() = recipe.ingredients.isNotEmpty() && recipe.steps.isNotBlank()
}

private fun browserRequest(url: String) = Request.Builder().url(url)
    .header("User-Agent", USER_AGENT)
    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
    .header("Accept-Language", "de-DE,de;q=0.9,en;q=0.7")

fun fetchBytes(url: String, ua: String = USER_AGENT): ByteArray =
    http.newCall(browserRequest(url).header("User-Agent", ua).build()).execute().use { r ->
        if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
        r.body!!.bytes()
    }

/** Lädt eine Webseite (Zeichensatz laut Server) und macht daraus ein Rezept. */
fun importFromUrl(url: String): ImportedRecipe {
    val u = Regex("https?://\\S+").find(url.trim())?.value ?: "https://" + url.trim()
    val (html, finalUrl) = http.newCall(browserRequest(u).build()).execute().use { r ->
        if (!r.isSuccessful) throw java.io.IOException(
            when (r.code) { 403 -> "Die Seite blockiert automatische Abrufe (403)"; 404 -> "Seite nicht gefunden (404)"; else -> "HTTP ${r.code}" }
        )
        r.body!!.string() to r.request.url.toString()
    }
    return parseRecipeHtml(html, finalUrl)
}

fun parseRecipeHtml(html: String, url: String): ImportedRecipe {
    val fb by lazy { parseHtmlFallback(html, url) }
    findRecipeJson(html)?.let { (node, ids) ->
        var r = fromJsonLd(node, url, ids)
        if (r.imageUrls.isEmpty()) r = r.copy(imageUrls = listOfNotNull(fb.image))
        // Manche Seiten haben JSON-LD ohne Zutaten/Schritte → aus dem HTML ergänzen
        if (r.recipe.ingredients.isEmpty() && fb.ingredients.isNotEmpty()) r = r.copy(recipe = r.recipe.copy(ingredients = fb.ingredients))
        if (r.recipe.steps.isBlank() && fb.steps.isNotEmpty()) r = r.copy(recipe = r.recipe.copy(steps = numbered(fb.steps)))
        return r
    }
    var ing = fb.ingredients
    var steps = fb.steps
    var notes = fb.description ?: ""
    // Nichts Strukturiertes (z. B. Instagram, Blog ohne Plugin): Beschreibungstext aufteilen
    if (ing.isEmpty() && !fb.description.isNullOrBlank()) {
        val (i, st) = splitRecipeText(fb.description!!)
        if (i.size >= 2) { ing = i; if (steps.isEmpty()) steps = st; notes = "" }
    }
    return ImportedRecipe(
        Recipe(title = fb.title ?: url, sourceUrl = url, notes = notes, ingredients = ing, steps = numbered(steps)),
        listOfNotNull(fb.image), fromStructuredData = ing.isNotEmpty(),
    )
}

private fun numbered(steps: List<String>) = steps.mapIndexed { i, s ->
    if (Regex("^\\d+[.)]\\s").containsMatchIn(s)) s else "${i + 1}. $s"
}.joinToString("\n\n")

private fun meta(html: String, prop: String): String? {
    val tag = Regex("<meta[^>]+(?:property|name)=[\"']${Regex.escape(prop)}[\"'][^>]*>", RegexOption.IGNORE_CASE).find(html)?.value
        ?: return null
    return Regex("content=[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)
        ?.let(::cleanText)?.ifBlank { null }
}

private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

/** Rezeptknoten + alle Knoten mit @id (für Verweise wie "image": {"@id": …}). */
fun findRecipeJson(html: String): Pair<JsonObject, Map<String, JsonObject>>? {
    val blocks = Regex(
        "<script[^>]*type=[\"']?application/ld\\+json[\"']?[^>]*>(.*?)</script>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    ).findAll(html).map { it.groupValues[1].trim() }
    for (b in blocks) {
        val el = runCatching { lenient.parseToJsonElement(b) }.getOrNull() ?: continue
        findRecipe(el)?.let { r -> return r to buildMap { collectIds(el, this) } }
    }
    return null
}

private fun isRecipe(o: JsonObject): Boolean = when (val t = o["@type"]) {
    is JsonPrimitive -> t.content.equals("Recipe", true)
    is JsonArray -> t.any { it is JsonPrimitive && it.content.equals("Recipe", true) }
    else -> false
}

private fun collectIds(el: JsonElement, out: MutableMap<String, JsonObject>) {
    when (el) {
        is JsonObject -> {
            val id = (el["@id"] as? JsonPrimitive)?.content
            if (id != null && el.size > 1) out[id] = el
            el.values.forEach { collectIds(it, out) }
        }
        is JsonArray -> el.forEach { collectIds(it, out) }
        else -> {}
    }
}

private fun findRecipe(el: JsonElement): JsonObject? = when (el) {
    is JsonObject -> if (isRecipe(el)) el else
        (el["@graph"]?.let(::findRecipe) ?: el["mainEntity"]?.let(::findRecipe))
    is JsonArray -> el.firstNotNullOfOrNull(::findRecipe)
    else -> null
}

private fun JsonElement?.str(): String? = when (this) {
    is JsonPrimitive -> if (this is JsonNull) null else content
    is JsonArray -> firstOrNull()?.str()
    is JsonObject -> (this["name"] ?: this["text"] ?: this["@value"]).str()
    else -> null
}

private fun strings(el: JsonElement?): List<String> = when (el) {
    null, is JsonNull -> emptyList()
    is JsonPrimitive -> el.content.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    is JsonArray -> el.mapNotNull { it.str()?.trim() }.filter { it.isNotEmpty() }
    is JsonObject -> listOfNotNull(el.str())
}

private fun instructions(el: JsonElement?): List<String> = when (el) {
    null, is JsonNull -> emptyList()
    is JsonPrimitive -> cleanText(el.content).split(Regex("\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
    is JsonArray -> el.flatMap { instructions(it) }
    is JsonObject -> {
        val type = el["@type"].str() ?: ""
        if (type.equals("HowToSection", true)) {
            val name = el["name"].str()?.let(::cleanText)
            listOfNotNull(name?.let { "— $it —" }) + instructions(el["itemListElement"])
        } else listOfNotNull((el["text"] ?: el["name"]).str()?.let(::cleanText)?.ifBlank { null })
    }
}

private fun images(el: JsonElement?, ids: Map<String, JsonObject>): List<String> = when (el) {
    null, is JsonNull -> emptyList()
    is JsonPrimitive -> listOf(el.content)
    is JsonArray -> el.flatMap { images(it, ids) }
    is JsonObject -> {
        val ref = (el["@id"] as? JsonPrimitive)?.content
        val o = if (el["url"] == null && el["contentUrl"] == null && ref != null) ids[ref] ?: el else el
        listOfNotNull((o["url"] ?: o["contentUrl"]).str())
    }
}

/** ISO-8601-Dauer wie PT1H30M → Minuten. */
fun isoMinutes(s: String?): Int? {
    if (s.isNullOrBlank()) return null
    val m = Regex("P(?:(\\d+)D)?T?(?:(\\d+)H)?(?:(\\d+)M)?").find(s.trim()) ?: return null
    val (d, h, min) = m.destructured
    val total = (d.toIntOrNull() ?: 0) * 1440 + (h.toIntOrNull() ?: 0) * 60 + (min.toIntOrNull() ?: 0)
    return total.takeIf { it > 0 }
}

private fun fromJsonLd(o: JsonObject, url: String, ids: Map<String, JsonObject>): ImportedRecipe {
    var steps = instructions(o["recipeInstructions"])
    // Ein einzelner Abschnitt („Zubereitung“) braucht keine Überschrift
    if (steps.count { it.startsWith("—") } == 1 && steps.firstOrNull()?.startsWith("—") == true) steps = steps.drop(1)
    val time = isoMinutes(o["totalTime"].str())
        ?: listOf(isoMinutes(o["prepTime"].str()), isoMinutes(o["cookTime"].str())).filterNotNull().sum().takeIf { it > 0 }
    val tags = (strings(o["recipeCategory"]) + strings(o["recipeCuisine"]) + strings(o["keywords"]))
        .map(::cleanText).distinctBy { it.lowercase() }.take(8)
    val recipe = Recipe(
        title = cleanText(o["name"].str() ?: url),
        servings = cleanText(o["recipeYield"].let { if (it is JsonArray) it.firstOrNull().str() else it.str() } ?: ""),
        timeMinutes = time,
        tags = tags,
        ingredients = (o["recipeIngredient"] ?: o["ingredients"]).let { el ->
            if (el is JsonArray) el.mapNotNull { it.str()?.let(::cleanText) }.filter { it.isNotBlank() } else strings(el)
        },
        steps = renumber(steps).joinToString("\n\n"),
        notes = cleanText(o["description"].str() ?: ""),
        sourceUrl = url,
    )
    return ImportedRecipe(recipe, images(o["image"], ids).filter { it.startsWith("http") }.take(1), fromStructuredData = true)
}

/** Nummerierung pro Abschnitt neu beginnen. */
private fun renumber(lines: List<String>): List<String> {
    var n = 0
    return lines.map { l ->
        if (l.startsWith("—")) { n = 0; l } else { n++; "$n. $l" }
    }
}

private val entities = mapOf(
    "amp" to "&", "quot" to "\"", "apos" to "'", "lt" to "<", "gt" to ">", "nbsp" to " ",
    "auml" to "ä", "ouml" to "ö", "uuml" to "ü", "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü",
    "szlig" to "ß", "frac12" to "½", "frac14" to "¼", "frac34" to "¾", "deg" to "°", "ndash" to "–",
)

fun cleanText(s: String): String {
    var t = s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>]+>"), "")
    repeat(2) {
        t = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);").replace(t) { m ->
            val e = m.groupValues[1]
            when {
                e.startsWith("#x") || e.startsWith("#X") -> e.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
                e.startsWith("#") -> e.substring(1).toIntOrNull()?.let { String(Character.toChars(it)) }
                else -> entities[e]
            } ?: m.value
        }
    }
    return t.replace(Regex("[ \\t\\u00a0]+"), " ").replace(Regex(" *\\n *"), "\n").trim()
}
