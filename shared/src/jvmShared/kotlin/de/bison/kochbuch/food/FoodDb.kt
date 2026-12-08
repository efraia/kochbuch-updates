package de.bison.kochbuch.food

import de.bison.kochbuch.sync.http
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** Ein Vorschlag aus der Lebensmittel-Datenbank. */
data class Food(
    val name: String,
    val category: String,
    val brand: String = "",
    val quantity: String = "",
    val barcode: String = "",
    val source: String = "Grundliste",
    /** Produktbild (Open Food Facts) */
    val imageUrl: String = "",
)

val CATEGORIES = listOf(
    "Obst", "Gemüse", "Kräuter & Gewürze", "Milch & Käse", "Eier", "Fleisch & Wurst", "Fisch",
    "Brot & Backwaren", "Nudeln, Reis & Getreide", "Backzutaten", "Konserven & Gläser",
    "Öl, Essig & Soßen", "Hülsenfrüchte & Nüsse", "Süßes & Snacks", "Getränke", "Tiefkühl", "Sonstiges",
)

/** Kategorien des Haushaltsvorrats (alles, was man nicht isst). */
val HOUSEHOLD_CATEGORIES = listOf(
    "Putz- & Spülmittel", "Wäsche", "Körperpflege", "Kosmetik", "Papier & Hygiene", "Küchenbedarf",
    "Batterien & Elektro", "Tierbedarf", "Haushalt sonstiges",
)
const val HOUSEHOLD_OTHER = "Haushalt sonstiges"

/** Lebensmittel zuerst, dann Haushalt – Reihenfolge für Einkaufsliste und Druck. */
val ALL_CATEGORIES = CATEGORIES + HOUSEHOLD_CATEGORIES

fun isHouseholdCategory(c: String) = c in HOUSEHOLD_CATEGORIES

/** Grundliste gängiger Haushaltsartikel (offline, ohne Marken). */
private val HOUSEHOLD_RAW = mapOf(
    "Putz- & Spülmittel" to "Spülmittel,Spülmaschinentabs,Klarspüler,Spülmaschinensalz,Maschinenpfleger,Allzweckreiniger,Glasreiniger,Badreiniger,WC-Reiniger,WC-Steine,Entkalker,Essigreiniger,Scheuermilch,Backofenreiniger,Bodenreiniger,Holzpflege,Edelstahlpflege,Rohrreiniger,Desinfektionsmittel,Schwämme,Spültücher,Mikrofasertücher,Putzlappen,Gummihandschuhe,Spülbürste,Müllbeutel,Biomüllbeutel",
    "Wäsche" to "Waschmittel,Colorwaschmittel,Feinwaschmittel,Wollwaschmittel,Waschpulver,Waschmittel-Caps,Weichspüler,Fleckenentferner,Gallseife,Hygienespüler,Farbfangtücher,Wäschestärke,Entkalker für Waschmaschine,Waschmaschinenreiniger,Wäscheklammern",
    "Körperpflege" to "Duschgel,Shampoo,Spülung,Haarkur,Seife,Flüssigseife,Zahnpasta,Zahnbürste,Zahnseide,Mundspülung,Deo,Bodylotion,Handcreme,Gesichtscreme,Sonnencreme,Lippenpflege,Rasierschaum,Rasierklingen,Rasierer,Haargel,Haarspray,Wattepads,Wattestäbchen,Nagelfeile,Babyöl",
    "Kosmetik" to "Make-up,Puder,Mascara,Lippenstift,Nagellack,Nagellackentferner,Abschminktücher,Mizellenwasser,Parfüm,Haarfarbe",
    "Papier & Hygiene" to "Toilettenpapier,Küchenrolle,Taschentücher,Servietten,Feuchttücher,Damenbinden,Tampons,Slipeinlagen,Windeln,Feuchtes Toilettenpapier,Kosmetiktücher",
    "Küchenbedarf" to "Backpapier,Alufolie,Frischhaltefolie,Gefrierbeutel,Butterbrotpapier,Muffinförmchen,Zahnstocher,Grillanzünder,Streichhölzer,Kerzen,Teelichter,Kaffeefilter,Entkalker für Kaffeemaschine",
    "Batterien & Elektro" to "Batterien AA,Batterien AAA,Knopfzellen,9-Volt-Batterie,Glühbirne,LED-Lampe,Verlängerungskabel,Mehrfachsteckdose,Ladekabel",
    "Tierbedarf" to "Katzenfutter,Hundefutter,Katzenstreu,Leckerlis,Vogelfutter,Fischfutter,Kotbeutel",
    "Haushalt sonstiges" to "Klebeband,Pflaster,Erste-Hilfe-Set,Fieberthermometer,Schuhcreme,Nähgarn,Sekundenkleber,Staubsaugerbeutel,Luftfilter,Insektenspray,Mottenschutz,Duftkerze,Raumduft",
)

/** Grundliste gängiger Lebensmittel (offline, ohne Marken). */
private val STAPLES_RAW = mapOf(
    "Obst" to "Apfel,Banane,Birne,Orange,Mandarine,Zitrone,Limette,Grapefruit,Weintrauben,Erdbeeren,Himbeeren,Heidelbeeren,Brombeeren,Johannisbeeren,Kirschen,Pflaumen,Zwetschgen,Aprikosen,Pfirsich,Nektarine,Mango,Ananas,Kiwi,Melone,Wassermelone,Granatapfel,Avocado,Rhabarber,Feigen,Datteln,Rosinen,Cranberries (getrocknet),Kokosnuss",
    "Gemüse" to "Kartoffeln,Süßkartoffeln,Zwiebeln,Rote Zwiebeln,Schalotten,Frühlingszwiebeln,Knoblauch,Lauch,Karotten,Petersilienwurzel,Pastinaken,Sellerie (Knolle),Staudensellerie,Rote Bete,Radieschen,Rettich,Kohlrabi,Brokkoli,Blumenkohl,Rosenkohl,Weißkohl,Rotkohl,Wirsing,Spitzkohl,Grünkohl,Chinakohl,Spinat,Mangold,Rucola,Feldsalat,Kopfsalat,Eisbergsalat,Romanasalat,Gurke,Tomaten,Kirschtomaten,Paprika rot,Paprika gelb,Paprika grün,Chili,Zucchini,Aubergine,Kürbis (Hokkaido),Butternusskürbis,Champignons,Braune Champignons,Pilze gemischt,Mais,Erbsen,Grüne Bohnen,Zuckerschoten,Spargel weiß,Spargel grün,Fenchel,Ingwer,Meerrettich,Okra,Artischocken",
    "Kräuter & Gewürze" to "Salz,Pfeffer schwarz,Pfeffer weiß,Paprikapulver edelsüß,Paprikapulver rosenscharf,Geräuchertes Paprikapulver,Chiliflocken,Cayennepfeffer,Curry,Kurkuma,Kreuzkümmel,Kümmel,Koriander (gemahlen),Zimt,Muskatnuss,Nelken,Lorbeerblätter,Piment,Wacholderbeeren,Sternanis,Kardamom,Vanilleschote,Vanillezucker,Oregano,Thymian,Rosmarin,Basilikum,Majoran,Salbei,Estragon,Dill,Petersilie,Schnittlauch,Koriander (frisch),Minze,Bärlauch,Italienische Kräuter,Kräuter der Provence,Garam Masala,Ras el Hanout,Gemüsebrühe,Hühnerbrühe,Rinderbrühe,Senfkörner,Fenchelsamen,Bockshornklee,Sumach,Za'atar,Knoblauchpulver,Zwiebelpulver",
    "Milch & Käse" to "Milch,Hafermilch,Sojamilch,Mandelmilch,Butter,Margarine,Sahne,Schmand,Saure Sahne,Crème fraîche,Joghurt,Griechischer Joghurt,Quark,Magerquark,Frischkäse,Mascarpone,Ricotta,Mozzarella,Burrata,Feta,Halloumi,Parmesan,Grana Padano,Pecorino,Gouda,Emmentaler,Bergkäse,Cheddar,Gruyère,Camembert,Brie,Gorgonzola,Reibekäse,Hüttenkäse,Kefir,Buttermilch,Kondensmilch,Ziegenkäse",
    "Eier" to "Eier",
    "Fleisch & Wurst" to "Hähnchenbrust,Hähnchenschenkel,Ganzes Hähnchen,Putenbrust,Hackfleisch gemischt,Rinderhack,Rindersteak,Rindergulasch,Rinderbraten,Schweinefilet,Schweinenacken,Schweinegulasch,Schnitzel,Kotelett,Lammkeule,Lammhack,Speck,Bacon,Schinken gekocht,Schinken roh,Salami,Chorizo,Bratwurst,Wiener Würstchen,Leberkäse,Kassler,Pancetta,Hähnchenflügel,Entenbrust,Wild (Reh)",
    "Fisch" to "Lachs,Lachsfilet,Räucherlachs,Thunfisch (Dose),Kabeljau,Seelachs,Forelle,Dorade,Wolfsbarsch,Garnelen,Muscheln,Tintenfisch,Sardinen (Dose),Makrele,Hering,Matjes,Sardellen",
    "Brot & Backwaren" to "Brot,Vollkornbrot,Toastbrot,Brötchen,Baguette,Ciabatta,Fladenbrot,Tortilla-Wraps,Pita,Knäckebrot,Semmelbrösel,Paniermehl,Croutons,Blätterteig,Pizzateig,Yufkateig,Filoteig,Strudelteig,Hefezopf",
    "Nudeln, Reis & Getreide" to "Spaghetti,Penne,Fusilli,Tagliatelle,Lasagneplatten,Bandnudeln,Eiernudeln,Spätzle,Gnocchi,Tortellini,Reisnudeln,Glasnudeln,Udon,Mie-Nudeln,Basmatireis,Jasminreis,Langkornreis,Risottoreis,Milchreis,Sushireis,Vollkornreis,Couscous,Bulgur,Quinoa,Hirse,Polenta,Haferflocken,Müsli,Cornflakes,Grieß,Graupen,Buchweizen",
    "Backzutaten" to "Weizenmehl Type 405,Weizenmehl Type 550,Dinkelmehl,Vollkornmehl,Roggenmehl,Speisestärke,Zucker,Brauner Zucker,Puderzucker,Honig,Ahornsirup,Agavendicksaft,Backpulver,Natron,Trockenhefe,Frische Hefe,Kakaopulver,Zartbitterschokolade,Vollmilchschokolade,Kuvertüre,Gelatine,Agar-Agar,Mandeln gemahlen,Haselnüsse gemahlen,Kokosraspeln,Vanillepudding-Pulver,Sahnesteif,Lebensmittelfarbe,Streusel",
    "Konserven & Gläser" to "Gehackte Tomaten,Passierte Tomaten,Tomatenmark,Pizzatomaten,Kokosmilch,Mais (Dose),Kidneybohnen (Dose),Kichererbsen (Dose),Weiße Bohnen (Dose),Linsen (Dose),Erbsen & Möhren (Dose),Champignons (Dose),Oliven,Kapern,Gewürzgurken,Sauerkraut,Rote Bete (Glas),Getrocknete Tomaten,Pesto,Ajvar,Apfelmus,Pfirsiche (Dose),Ananas (Dose),Marmelade,Erdnussbutter,Nutella,Tahini",
    "Öl, Essig & Soßen" to "Olivenöl,Rapsöl,Sonnenblumenöl,Sesamöl,Kokosöl,Balsamico,Weißweinessig,Apfelessig,Reisessig,Sojasauce,Fischsauce,Austernsauce,Worcestersauce,Tabasco,Sriracha,Sambal Oelek,Ketchup,Mayonnaise,Senf,Dijonsenf,Süßer Senf,BBQ-Sauce,Sweet-Chili-Sauce,Hoisin-Sauce,Currypaste rot,Currypaste grün,Miso,Teriyaki-Sauce,Zitronensaft,Weißwein (Kochen),Rotwein (Kochen)",
    "Hülsenfrüchte & Nüsse" to "Rote Linsen,Braune Linsen,Belugalinsen,Kichererbsen getrocknet,Weiße Bohnen getrocknet,Kidneybohnen getrocknet,Tofu,Räuchertofu,Tempeh,Sojagranulat,Mandeln,Haselnüsse,Walnüsse,Cashewkerne,Erdnüsse,Pistazien,Pinienkerne,Sonnenblumenkerne,Kürbiskerne,Sesam,Leinsamen,Chiasamen",
    "Süßes & Snacks" to "Kekse,Chips,Salzstangen,Gummibärchen,Schokoriegel,Popcorn,Cracker,Studentenfutter,Müsliriegel,Eiscreme",
    "Getränke" to "Wasser,Mineralwasser,Apfelsaft,Orangensaft,Kaffee,Kaffeebohnen,Tee schwarz,Tee grün,Kräutertee,Kakao,Bier,Weißwein,Rotwein,Sekt,Cola,Limonade",
    "Tiefkühl" to "TK-Erbsen,TK-Spinat,TK-Brokkoli,TK-Beeren,TK-Gemüsemischung,TK-Kräuter,TK-Pommes,TK-Pizza,TK-Fischstäbchen,TK-Garnelen,TK-Blätterteig,TK-Hähnchen",
    "Sonstiges" to "Brühwürfel,Hefeflocken,Semmelknödel,Kartoffelpüree-Pulver,Instantnudeln,Babynahrung",
)

val STAPLES: List<Food> = (STAPLES_RAW + HOUSEHOLD_RAW).flatMap { (cat, names) -> names.split(',').map { Food(it.trim(), cat) } }

private fun norm(s: String) = s.lowercase().replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")

/**
 * Offline-Suche in der Grundliste (Anfang des Worts zählt mehr als irgendwo im Wort).
 * [household]: true = nur Haushalt, false = nur Lebensmittel, null = beides.
 */
fun searchStaples(q: String, limit: Int = 12, household: Boolean? = null): List<Food> {
    val n = norm(q.trim())
    if (n.isEmpty()) return emptyList()
    return STAPLES.filter { household == null || isHouseholdCategory(it.category) == household }.mapNotNull { f ->
        val name = norm(f.name)
        val score = when {
            name == n -> 0
            name.startsWith(n) -> 1
            name.split(' ', '-', '(').any { it.startsWith(n) } -> 2
            name.contains(n) -> 3
            else -> return@mapNotNull null
        }
        score to f
    }.sortedWith(compareBy({ it.first }, { it.second.name.length })).take(limit).map { it.second }
}

/** Kategorie aus der Grundliste raten (für Einträge, die nur einen Namen haben). */
fun guessCategory(name: String, fallback: String = "Sonstiges"): String {
    val n = norm(name)
    STAPLES.firstOrNull { norm(it.name) == n }?.let { return it.category }
    return STAPLES.filter { n.contains(norm(it.name)) && it.name.length >= 4 }.maxByOrNull { it.name.length }?.category ?: fallback
}

// ---------------------------------------------------------------- Open Food Facts

private const val OFF_UA = "Kochbuch-App/0.6 (privates Projekt)"

/** Die Open-…-Facts-Datenbanken; alle haben dieselbe Schnittstelle. */
enum class FactsDb(val host: String, val label: String, val household: Boolean) {
    FOOD("world.openfoodfacts.org", "Open Food Facts", false),
    BEAUTY("world.openbeautyfacts.org", "Open Beauty Facts", true),
    PRODUCTS("world.openproductsfacts.org", "Open Products Facts", true),
}

/** Haushaltsartikel: erst am Namen erkennen, sonst an den Kategorie-Stichworten der Datenbank. */
private fun householdCategory(db: FactsDb, name: String, tags: List<String>): String {
    guessCategory(name, "").takeIf { isHouseholdCategory(it) }?.let { return it }
    val t = tags.joinToString(" ")
    return when {
        "make-up" in t || "makeup" in t || "lipstick" in t || "nail" in t || "mascara" in t || "perfume" in t -> "Kosmetik"
        "laundry" in t || "detergent" in t && "dish" !in t -> "Wäsche"
        "dish" in t || "cleaning" in t || "cleaner" in t -> "Putz- & Spülmittel"
        "toilet-paper" in t || "tissues" in t || "diapers" in t || "sanitary" in t || "menstrual" in t -> "Papier & Hygiene"
        "batter" in t || "light-bulbs" in t || "electronics" in t -> "Batterien & Elektro"
        "pet" in t -> "Tierbedarf"
        db == FactsDb.BEAUTY || "hygiene" in t || "shower" in t || "shampoo" in t || "toothpaste" in t || "deodorant" in t -> "Körperpflege"
        else -> HOUSEHOLD_OTHER
    }
}

private fun offCategory(tags: List<String>): String {
    val t = tags.joinToString(" ")
    return when {
        "dairies" in t || "cheeses" in t || "milks" in t || "yogurts" in t -> "Milch & Käse"
        "eggs" in t -> "Eier"
        "meats" in t || "sausages" in t || "hams" in t -> "Fleisch & Wurst"
        "fishes" in t || "seafood" in t -> "Fisch"
        "breads" in t -> "Brot & Backwaren"
        "pastas" in t || "rices" in t || "cereals" in t || "breakfast-cereals" in t -> "Nudeln, Reis & Getreide"
        "flours" in t || "sugars" in t || "baking" in t -> "Backzutaten"
        "canned" in t -> "Konserven & Gläser"
        "oils" in t || "vinegars" in t || "sauces" in t || "condiments" in t -> "Öl, Essig & Soßen"
        "legumes" in t || "nuts" in t || "seeds" in t -> "Hülsenfrüchte & Nüsse"
        "spices" in t || "herbs" in t -> "Kräuter & Gewürze"
        "frozen" in t -> "Tiefkühl"
        "beverages" in t || "drinks" in t -> "Getränke"
        "snacks" in t || "sweets" in t || "chocolates" in t || "biscuits" in t -> "Süßes & Snacks"
        "fruits" in t -> "Obst"
        "vegetables" in t -> "Gemüse"
        else -> "Sonstiges"
    }
}

private fun JsonElement?.s(): String = when (this) {
    is JsonPrimitive -> if (this is JsonNull) "" else content
    is JsonArray -> joinToString(", ") { it.s().substringAfter(':') }
    else -> ""
}

private fun offGet(url: String, label: String = "Open Food Facts"): JsonObject =
    http.newCall(Request.Builder().url(url).header("User-Agent", OFF_UA).build()).execute().use { r ->
        if (!r.isSuccessful) throw java.io.IOException("$label: HTTP ${r.code}")
        Json.parseToJsonElement(r.body!!.string()).jsonObject
    }

/** Ein Produkt aus einer der Datenbanken → Food (Kategorie passend zur Datenbank). */
private fun productToFood(db: FactsDb, p: JsonObject, code: String): Food? {
    val name = p["product_name_de"].s().ifBlank { p["product_name"].s() }.ifBlank { p["generic_name_de"].s() }
    val tags = (p["categories_tags"] as? JsonArray)?.map { it.s() } ?: emptyList()
    val n = name.ifBlank { "Produkt $code" }
    return Food(
        name = n, category = if (db.household) householdCategory(db, n, tags) else offCategory(tags),
        brand = p["brands"].s(), quantity = p["quantity"].s(), barcode = code, source = db.label,
        imageUrl = p["image_front_url"].s().ifBlank { p["image_front_small_url"].s() },
    )
}

private const val PRODUCT_FIELDS = "code,product_name,product_name_de,generic_name_de,brands,quantity,categories_tags,image_front_url,image_front_small_url"

/**
 * Produkt per Barcode (EAN): nacheinander in Open Food, Beauty und Products Facts.
 * [householdFirst] = Haushaltsdatenbanken zuerst fragen (im Haushaltsvorrat).
 * Fehler einer einzelnen Datenbank werden übergangen; nur wenn keine erreichbar ist, kommt die Ausnahme.
 */
fun lookupBarcode(code: String, householdFirst: Boolean = false): Food? {
    val c = code.filter { it.isDigit() }
    if (c.isEmpty()) return null
    val order = if (householdFirst) listOf(FactsDb.BEAUTY, FactsDb.PRODUCTS, FactsDb.FOOD) else FactsDb.entries
    var error: Exception? = null
    var reached = false
    for (db in order) {
        val o = try { offGet("https://${db.host}/api/v2/product/$c.json?fields=$PRODUCT_FIELDS", db.label) }
        catch (e: Exception) { error = e; continue }
        reached = true
        if (o["status"]?.jsonPrimitive?.intOrNull != 1) continue
        val p = o["product"]?.jsonObject ?: continue
        return productToFood(db, p, c)
    }
    if (!reached && error != null) throw error
    return null
}

/** Textsuche in Open Beauty Facts und Open Products Facts (Haushaltsartikel). */
fun searchHousehold(q: String, limit: Int = 8): List<Food> {
    var error: Exception? = null
    val out = listOf(FactsDb.BEAUTY, FactsDb.PRODUCTS).flatMap { db ->
        val url = "https://${db.host}/cgi/search.pl".toHttpUrl().newBuilder()
            .addQueryParameter("search_terms", q.trim()).addQueryParameter("search_simple", "1")
            .addQueryParameter("action", "process").addQueryParameter("json", "1")
            .addQueryParameter("page_size", limit.toString()).addQueryParameter("fields", PRODUCT_FIELDS)
            .build().toString()
        val o = try { offGet(url, db.label) } catch (e: Exception) { error = e; return@flatMap emptyList() }
        (o["products"] as? JsonArray).orEmpty().mapNotNull { e ->
            val p = e.jsonObject
            if (p["product_name_de"].s().isBlank() && p["product_name"].s().isBlank()) return@mapNotNull null
            productToFood(db, p, p["code"].s())
        }
    }
    if (out.isEmpty() && error != null) throw error!!
    return out.distinctBy { it.barcode.ifBlank { it.name } }
}

/** Volltextsuche in Open Food Facts (Markenprodukte). */
fun searchOff(q: String, limit: Int = 15): List<Food> {
    val url = "https://search.openfoodfacts.org/search".toHttpUrl().newBuilder()
        .addQueryParameter("q", q.trim())
        .addQueryParameter("langs", "de")
        .addQueryParameter("page_size", limit.toString())
        .addQueryParameter("fields", "code,product_name,product_name_de,brands,quantity,categories_tags,image_front_small_url,image_front_url")
        .build().toString()
    val hits = offGet(url)["hits"] as? JsonArray ?: return emptyList()
    return hits.mapNotNull { h ->
        val p = h.jsonObject
        val name = p["product_name_de"].s().ifBlank { p["product_name"].s() }
        if (name.isBlank()) return@mapNotNull null
        val tags = (p["categories_tags"] as? JsonArray)?.map { it.s() } ?: emptyList()
        Food(name, offCategory(tags), p["brands"].s(), p["quantity"].s(), p["code"].s(), "Open Food Facts",
            imageUrl = p["image_front_small_url"].s().ifBlank { p["image_front_url"].s() })
    }
}

