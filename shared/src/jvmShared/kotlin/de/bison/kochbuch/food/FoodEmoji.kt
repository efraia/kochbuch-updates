package de.bison.kochbuch.food

/** Wortanfang/-teil → Emoji. Reihenfolge zählt: Spezielles vor Allgemeinem. */
private val EMOJI_RULES: List<Pair<String, String>> = listOf(
    "apfelsaft" to "🧃", "orangensaft" to "🧃", "saft" to "🧃", "apfelessig" to "🍶", "apfelmus" to "🍎",
    "ananas" to "🍍", "apfel" to "🍎", "banane" to "🍌", "birne" to "🍐", "orange" to "🍊", "mandarine" to "🍊",
    "zitrone" to "🍋", "limette" to "🍋", "grapefruit" to "🍊", "traube" to "🍇", "erdbeer" to "🍓", "himbeer" to "🍓",
    "heidelbeer" to "🫐", "blaubeer" to "🫐", "brombeer" to "🫐", "johannisbeer" to "🍒", "kirsch" to "🍒",
    "pflaume" to "🍑", "zwetschg" to "🍑", "aprikose" to "🍑", "pfirsich" to "🍑", "nektarine" to "🍑", "mango" to "🥭",
    "kiwi" to "🥝", "wassermelone" to "🍉", "melone" to "🍈", "kokos" to "🥥", "avocado" to "🥑", "feige" to "🟣",
    "süßkartoffel" to "🍠", "kartoffelpüree" to "🥔", "kartoffel" to "🥔", "pommes" to "🍟", "zwiebelpulver" to "🧂",
    "knoblauchpulver" to "🧂", "frühlingszwiebel" to "🧅", "zwiebel" to "🧅", "schalotte" to "🧅", "knoblauch" to "🧄",
    "lauch" to "🥬", "karotte" to "🥕", "möhre" to "🥕", "pastinake" to "🥕", "brokkoli" to "🥦", "blumenkohl" to "🥦",
    "kohl" to "🥬", "spinat" to "🥬", "mangold" to "🥬", "salat" to "🥬", "rucola" to "🥬", "gurke" to "🥒",
    "zucchini" to "🥒", "tomatenmark" to "🥫", "passierte" to "🥫", "gehackte tomaten" to "🥫", "pizzatomaten" to "🥫",
    "getrocknete tomaten" to "🍅", "tomate" to "🍅", "paprikapulver" to "🌶️", "paprika" to "🫑", "chili" to "🌶️",
    "aubergine" to "🍆", "kürbiskern" to "🎃", "kürbis" to "🎃", "champignon" to "🍄", "pilz" to "🍄", "mais" to "🌽",
    "erbse" to "🫛", "zuckerschote" to "🫛", "bohne" to "🫘", "kidney" to "🫘", "kichererbse" to "🫘", "linse" to "🫘",
    "ingwer" to "🫚", "spargel" to "🥦", "olive" to "🫒", "radieschen" to "🔴", "rote bete" to "🟣",
    "basilikum" to "🌿", "petersilie" to "🌿", "schnittlauch" to "🌿", "dill" to "🌿", "minze" to "🌿", "koriander (frisch)" to "🌿",
    "kräuter" to "🌿", "thymian" to "🌿", "rosmarin" to "🌿", "oregano" to "🌿", "bärlauch" to "🌿", "salbei" to "🌿",
    "lorbeer" to "🍃", "salz" to "🧂", "pfeffer" to "🧂", "zimt" to "🧂", "curry" to "🍛", "brühe" to "🍲", "brühwürfel" to "🍲",
    "hafermilch" to "🥛", "sojamilch" to "🥛", "mandelmilch" to "🥛", "kokosmilch" to "🥥", "buttermilch" to "🥛", "milch" to "🥛",
    "butter" to "🧈", "margarine" to "🧈", "sahne" to "🥛", "joghurt" to "🥛", "quark" to "🥣", "kefir" to "🥛",
    "frischkäse" to "🧀", "mozzarella" to "🧀", "parmesan" to "🧀", "käse" to "🧀", "feta" to "🧀", "gouda" to "🧀",
    "emmentaler" to "🧀", "camembert" to "🧀", "brie" to "🧀", "ricotta" to "🧀", "mascarpone" to "🧀", "halloumi" to "🧀",
    "cheddar" to "🧀", "eier" to "🥚", "ei " to "🥚",
    "speck" to "🥓", "bacon" to "🥓", "pancetta" to "🥓", "schinken" to "🍖", "salami" to "🍕", "wurst" to "🌭", "würstchen" to "🌭",
    "hähnchen" to "🍗", "huhn" to "🍗", "pute" to "🍗", "ente" to "🍗", "hack" to "🥩", "steak" to "🥩", "rind" to "🥩",
    "schwein" to "🥩", "schnitzel" to "🥩", "lamm" to "🥩", "kotelett" to "🥩", "kassler" to "🥩", "wild" to "🥩", "leberkäse" to "🥩",
    "garnele" to "🦐", "muschel" to "🦪", "tintenfisch" to "🦑", "lachs" to "🐟", "thunfisch" to "🐟", "fisch" to "🐟",
    "forelle" to "🐟", "kabeljau" to "🐟", "hering" to "🐟", "sardin" to "🐟", "makrele" to "🐟", "matjes" to "🐟",
    "toast" to "🍞", "baguette" to "🥖", "ciabatta" to "🥖", "brötchen" to "🥯", "brezel" to "🥨", "brot" to "🍞",
    "tortilla" to "🫓", "wrap" to "🫓", "fladenbrot" to "🫓", "pita" to "🫓", "knäcke" to "🍘", "croissant" to "🥐",
    "blätterteig" to "🥐", "pizza" to "🍕", "spaghetti" to "🍝", "nudel" to "🍝", "penne" to "🍝", "fusilli" to "🍝",
    "tagliatelle" to "🍝", "lasagne" to "🍝", "spätzle" to "🍝", "tortellini" to "🍝", "gnocchi" to "🍝", "udon" to "🍜",
    "glasnudel" to "🍜", "instantnudel" to "🍜", "reis" to "🍚", "couscous" to "🍚", "bulgur" to "🍚", "quinoa" to "🍚",
    "hafer" to "🥣", "müsli" to "🥣", "cornflakes" to "🥣", "mehl" to "🌾", "grieß" to "🌾", "stärke" to "🌾",
    "puderzucker" to "🍚", "zucker" to "🍬", "honig" to "🍯", "sirup" to "🍯", "marmelade" to "🍯", "nutella" to "🍫",
    "erdnussbutter" to "🥜", "hefe" to "🧫", "backpulver" to "🧁", "natron" to "🧁", "vanille" to "🍦", "kakao" to "🍫",
    "schokolade" to "🍫", "kuvertüre" to "🍫", "gelatine" to "🍮", "pudding" to "🍮",
    "erdnuss" to "🥜", "nuss" to "🌰", "nüsse" to "🌰", "mandel" to "🌰", "cashew" to "🌰", "pistazie" to "🌰",
    "kern" to "🌻", "samen" to "🌱", "sesam" to "🌱", "tofu" to "🧊", "tempeh" to "🧊",
    "olivenöl" to "🫒", "öl" to "🫗", "essig" to "🍶", "balsamico" to "🍶", "sojasauce" to "🍶", "sauce" to "🥫",
    "ketchup" to "🥫", "mayonnaise" to "🥫", "senf" to "🌭", "pesto" to "🌿", "kapern" to "🫒", "gewürzgurke" to "🥒",
    "sauerkraut" to "🥬", "dose" to "🥫",
    "kaffee" to "☕", "tee" to "🍵", "bier" to "🍺", "weißwein" to "🥂", "rotwein" to "🍷", "wein" to "🍷", "sekt" to "🥂",
    "wasser" to "💧", "cola" to "🥤", "limonade" to "🥤",
    "keks" to "🍪", "chips" to "🥔", "salzstange" to "🥨", "gummibär" to "🍬", "popcorn" to "🍿", "eis" to "🍨",
    "backpapier" to "📜", "alufolie" to "📜", "folie" to "📜", "beutel" to "🛍️", "babynahrung" to "🍼",
)

/** Haushaltsartikel – bei Haushalts-Kategorien zuerst geprüft („Körpermilch“ ist keine Milch). */
private val HOUSEHOLD_EMOJI_RULES: List<Pair<String, String>> = listOf(
    "spülmaschine" to "🍽️", "spülmittel" to "🧴", "klarspüler" to "🧴", "reiniger" to "🧽", "schwamm" to "🧽", "schwämme" to "🧽",
    "spültuch" to "🧽", "spültücher" to "🧽", "tücher" to "🧻", "putz" to "🧹", "müllbeutel" to "🗑️", "handschuh" to "🧤",
    "waschmittel" to "🧺", "waschpulver" to "🧺", "weichspüler" to "🧺", "wäsche" to "🧺", "flecken" to "🧺",
    "duschgel" to "🧴", "shampoo" to "🧴", "spülung" to "🧴", "lotion" to "🧴", "creme" to "🧴", "seife" to "🧼", "deo" to "🧴",
    "zahnpasta" to "🪥", "zahnbürste" to "🪥", "zahnseide" to "🪥", "mundspülung" to "🪥", "rasier" to "🪒",
    "make-up" to "💄", "lippenstift" to "💄", "mascara" to "💄", "nagellack" to "💅", "parfüm" to "🌸",
    "toilettenpapier" to "🧻", "küchenrolle" to "🧻", "taschentücher" to "🤧", "windel" to "🧷", "binden" to "🩸", "tampon" to "🩸",
    "batterie" to "🔋", "knopfzelle" to "🔋", "glühbirne" to "💡", "led-lampe" to "💡", "kabel" to "🔌", "steckdose" to "🔌",
    "katzen" to "🐈", "hunde" to "🐕", "vogelfutter" to "🐦", "fischfutter" to "🐠", "kerze" to "🕯️", "teelicht" to "🕯️",
    "streichh" to "🔥", "anzünder" to "🔥", "pflaster" to "🩹", "erste-hilfe" to "🩹", "thermometer" to "🌡️", "klebeband" to "📦",
    "staubsauger" to "🧹", "insekt" to "🦟",
)

private val CATEGORY_EMOJI = mapOf(
    "Obst" to "🍎", "Gemüse" to "🥕", "Kräuter & Gewürze" to "🌿", "Milch & Käse" to "🧀", "Eier" to "🥚",
    "Fleisch & Wurst" to "🥩", "Fisch" to "🐟", "Brot & Backwaren" to "🍞", "Nudeln, Reis & Getreide" to "🍝",
    "Backzutaten" to "🌾", "Konserven & Gläser" to "🥫", "Öl, Essig & Soßen" to "🫗", "Hülsenfrüchte & Nüsse" to "🥜",
    "Süßes & Snacks" to "🍫", "Getränke" to "🥤", "Tiefkühl" to "🧊", "Sonstiges" to "🛒",
    "Putz- & Spülmittel" to "🧽", "Wäsche" to "🧺", "Körperpflege" to "🧴", "Kosmetik" to "💄", "Papier & Hygiene" to "🧻",
    "Küchenbedarf" to "📜", "Batterien & Elektro" to "🔋", "Tierbedarf" to "🐾", "Haushalt sonstiges" to "🏠",
)

fun categoryEmoji(category: String) = CATEGORY_EMOJI[category] ?: "🛒"

/** Passendes Symbol für ein Lebensmittel (Name zuerst, sonst Kategorie). */
fun foodEmoji(name: String, category: String): String {
    val n = " " + name.lowercase() + " "
    val household = isHouseholdCategory(category)
    val rules = if (household) HOUSEHOLD_EMOJI_RULES else EMOJI_RULES + HOUSEHOLD_EMOJI_RULES
    for ((k, e) in rules) if (n.contains(k)) return e
    return categoryEmoji(category)
}
