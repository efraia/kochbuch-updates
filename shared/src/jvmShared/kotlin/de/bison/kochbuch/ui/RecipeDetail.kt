package de.bison.kochbuch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.bison.kochbuch.data.Recipe
import de.bison.kochbuch.plan.inPantry
import de.bison.kochbuch.plan.recipeAsHtml
import de.bison.kochbuch.plan.recipeAsText

/** Zubereitungstext → einzelne Schritte (Abschnittsüberschriften beginnen mit „—“). */
fun stepList(steps: String): List<String> {
    val parts = if (steps.contains(Regex("\\n\\s*\\n"))) steps.split(Regex("\\n\\s*\\n")) else steps.split('\n')
    return parts.map { it.trim().replace(Regex("^\\d+[.)]\\s*"), "") }.filter { it.isNotBlank() }
}

private fun host(url: String) = url.removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore('/')

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(id: String) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val wide = LocalWide.current
    val pc = LocalPc.current
    val r = app.data.recipe(id)
    if (r == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var showPlan by remember { mutableStateOf(false) }
    var cooked by remember { mutableStateOf<List<de.bison.kochbuch.plan.CookUse>>(emptyList()) }
    var bigPhoto by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (wide) sidePadding(maxWidth, max = if (pc) 1320.dp else 1140.dp, min = if (pc) 28.dp else 32.dp) else 0.dp
        val scroll = rememberScrollState()
        // PC: Die Zutaten bleiben stehen, während die Schritte durchlaufen; passen sie nicht ganz ins Fenster, hält ihr unteres Ende
        var content by remember { mutableStateOf<LayoutCoordinates?>(null) }
        var rowTop by remember { mutableIntStateOf(0) }
        var rowHeight by remember { mutableIntStateOf(0) }
        var cardHeight by remember { mutableIntStateOf(0) }
        val view = constraints.maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(scroll).onPlaced { content = it }.padding(horizontal = side).padding(bottom = if (pc) 40.dp else 96.dp)) {
            DetailHero(r, wide, onBack = { nav.pop() }, onPhoto = { bigPhoto = it })

            Column(Modifier.padding(horizontal = if (wide) 0.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                // Aktionen
                FlowRow(
                    Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (pc && r.steps.isNotBlank()) PillButton("Kochmodus", Icons.Outlined.SoupKitchen, { nav.push(Screen.Cooking(r.id)) }, primary = true)
                    PillButton("Einplanen", Icons.Outlined.CalendarMonth, { showPlan = true }, primary = !pc || r.steps.isBlank())
                    PillButton("Fehlendes einkaufen", Icons.Outlined.AddShoppingCart, {
                        val add = de.bison.kochbuch.plan.missingForRecipe(r, app.data)
                        if (add.isEmpty()) app.toast("Alles da – nichts fehlt (oder steht schon auf der Liste)")
                        else { app.addShopping(add); app.toast("${add.size} Zutaten auf die Einkaufsliste gesetzt") }
                    })
                    PillButton("Aus Vorrat nehmen", Icons.Outlined.Kitchen, {
                        val uses = de.bison.kochbuch.plan.cookUses(r, app.data.livePantry)
                        if (uses.isEmpty()) app.toast("Keine Zutat dieses Rezepts ist im Vorrat") else cooked = uses
                    })
                    PillButton("Bearbeiten", Icons.Outlined.Edit, { nav.push(Screen.RecipeEdit(r, false)) })
                    PillButton(if (app.platform.isAndroid) "Teilen" else "Kopieren", Icons.Outlined.Share,
                        { app.platform.shareText(r.title, recipeAsText(r))?.let(app::toast) })
                    PillButton("Drucken", Icons.Outlined.Print, {
                        val photo = r.photos.firstOrNull()?.let { app.store.photoFile(it) }?.takeIf { it.exists() }?.readBytes()
                        app.platform.printHtml(r.title, recipeAsHtml(r, photo))
                    })
                    // PC: nur das Symbol, damit die Leiste in eine Zeile passt
                    if (pc) IconButton({ confirmDelete = true }, Modifier.pointerHoverIcon(PointerIcon.Hand)) {
                        Icon(Icons.Outlined.Delete, "Löschen", tint = MaterialTheme.colorScheme.error)
                    } else TextButton({ confirmDelete = true }, Modifier.pointerHoverIcon(PointerIcon.Hand)) {
                        Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(6.dp)); Text("Löschen", color = MaterialTheme.colorScheme.error)
                    }
                }

                if (wide) Row(
                    Modifier.onPlaced { c -> rowHeight = c.size.height; content?.let { rowTop = it.localPositionOf(c, Offset.Zero).y.toInt() } },
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                ) {
                    val gap = with(LocalDensity.current) { 24.dp.roundToPx() }
                    Column(
                        Modifier.width(380.dp).onSizeChanged { cardHeight = it.height }.offset {
                            val fits = cardHeight + 2 * gap <= view
                            val y = if (fits) scroll.value - rowTop + gap else scroll.value + view - gap - rowTop - cardHeight
                            IntOffset(0, if (pc) y.coerceIn(0, (rowHeight - cardHeight).coerceAtLeast(0)) else 0)
                        },
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) { IngredientsCard(r); ConversionsCard(r) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) { StepsBlock(r) }
                } else {
                    IngredientsCard(r)
                    ConversionsCard(r)
                    StepsBlock(r)
                }

                if (r.photos.size > 1) {
                    Text("Fotos", style = MaterialTheme.typography.titleLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(r.photos) { pid ->
                            PhotoImage(pid, Modifier.height(180.dp).aspectRatio(4f / 3f).clip(MaterialTheme.shapes.large)
                                .clickable { bigPhoto = pid }.pointerHoverIcon(PointerIcon.Hand), maxSize = 700)
                        }
                    }
                }
            }
        }
        PageScrollbar(scroll)
        if (r.steps.isNotBlank() && !pc) ExtendedFloatingActionButton(
            onClick = { nav.push(Screen.Cooking(r.id)) },
            icon = { Icon(Icons.Outlined.SoupKitchen, null) },
            text = { Text("Kochmodus") },
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp).pointerHoverIcon(PointerIcon.Hand),
        )
    }

    if (confirmDelete) ConfirmDialog("Rezept löschen?", "„${r.title}“ wird auf allen Geräten gelöscht.", onDismiss = { confirmDelete = false }) {
        app.deleteRecipe(r.id); nav.pop()
    }
    if (cooked.isNotEmpty()) CookedDialog(cooked, "Abbrechen", { cooked = emptyList() }) { cooked = emptyList() }
    if (showPlan) AddToPlanDialog(r, onDismiss = { showPlan = false })
    bigPhoto?.let { pid ->
        Dialog(onDismissRequest = { bigPhoto = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)).clickable { bigPhoto = null }) {
                PhotoImage(pid, Modifier.fillMaxSize().background(Color.Transparent), maxSize = 2000, contentScale = ContentScale.Fit)
            }
        }
    }
}

/** Großes Titelbild mit Verlauf, Titel und Eckdaten darauf. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHero(r: Recipe, wide: Boolean, onBack: () -> Unit, onPhoto: (String) -> Unit) {
    val app = LocalApp.current
    val pc = LocalPc.current
    val shape = if (pc) MaterialTheme.shapes.large else if (wide) MaterialTheme.shapes.extraLarge else RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
    Box(
        Modifier.fillMaxWidth().padding(top = if (pc) 24.dp else if (wide) 28.dp else 0.dp).height(if (pc) 320.dp else if (wide) 440.dp else 340.dp).clip(shape)
    ) {
        if (r.photos.isNotEmpty()) {
            PhotoImage(r.photos.first(), Modifier.fillMaxSize().clickable { onPhoto(r.photos.first()) }, maxSize = 1600)
        } else Box(
            Modifier.fillMaxSize().background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))
            )
        )
        // Zurück + Favorit
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(if (wide) WindowInsets(0) else WindowInsets.statusBars).padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            GlassButton(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", onBack)
            GlassButton(if (r.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder, "Favorit", { app.toggleFavorite(r) },
                tint = if (r.favorite) Color(0xFFFFC94D) else Color.White)
        }
        Column(
            Modifier.align(Alignment.BottomStart).padding(if (pc) 28.dp else if (wide) 40.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (r.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                r.tags.take(4).forEach { t ->
                    Text(
                        t, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1,
                        modifier = Modifier.background(Color.White.copy(alpha = 0.2f), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
            Text(
                r.title, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = if (wide) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                r.timeMinutes?.let { MetaItem(Icons.Outlined.Timer, "$it Minuten", Color.White) }
                if (r.servings.isNotBlank()) MetaItem(Icons.Outlined.Group, "${r.servings} Portionen", Color.White)
                if (r.sourceUrl.isNotBlank()) Row(
                    Modifier.clip(CircleShape).clickable { app.platform.openUrl(r.sourceUrl) }.pointerHoverIcon(PointerIcon.Hand),
                    verticalAlignment = Alignment.CenterVertically,
                ) { MetaItem(Icons.AutoMirrored.Outlined.OpenInNew, host(r.sourceUrl), Color.White) }
            }
        }
    }
}

@Composable
private fun GlassButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit, tint: Color = Color.White) {
    Surface(onClick = onClick, shape = CircleShape, color = Color.Black.copy(alpha = 0.35f),
        modifier = Modifier.size(44.dp).pointerHoverIcon(PointerIcon.Hand)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, desc, tint = tint) }
    }
}

@Composable
private fun IngredientsCard(r: Recipe) {
    val app = LocalApp.current
    val pantry = app.data.livePantry
    val lines = r.ingredients
    val haveCount = lines.count { !isHeader(it) && inPantry(it, pantry) != null }
    val total = lines.count { !isHeader(it) }
    SectionCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Zutaten", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (r.servings.isNotBlank()) Text("für ${r.servings}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (total > 0) {
            Spacer(Modifier.height(6.dp))
            Text("$haveCount von $total im Vorrat", style = MaterialTheme.typography.bodySmall, color = if (haveCount > 0) StatusColors.ok else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { haveCount.toFloat() / total }, Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = StatusColors.ok, trackColor = MaterialTheme.colorScheme.surfaceContainerHigh, drawStopIndicator = {},
            )
        }
        Spacer(Modifier.height(12.dp))
        if (lines.isEmpty()) Text("Keine Zutaten eingetragen.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        lines.forEachIndexed { i, line ->
            if (isHeader(line)) {
                Text(line.trim('—', ' ', ':'), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            } else {
                val have = inPantry(line, pantry)
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier.padding(top = 2.dp).size(20.dp).background(
                            if (have != null) StatusColors.ok else MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape,
                        ),
                        contentAlignment = Alignment.Center,
                    ) { if (have != null) Icon(Icons.Filled.Check, "vorrätig", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.surface) }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(line, style = MaterialTheme.typography.bodyLarge)
                        if (have != null) Text(
                            "im Vorrat: ${have.name}" + if (have.amount.isNotBlank()) " · ${have.amount}" else "",
                            style = MaterialTheme.typography.bodySmall, color = StatusColors.ok,
                        )
                    }
                }
                if (i < lines.lastIndex && !isHeader(lines[i + 1])) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
        }
    }
}

private fun isHeader(line: String) = line.trim().let { it.startsWith("—") || (it.endsWith(":") && it.length < 40) }

@Composable
private fun StepsBlock(r: Recipe) {
    val steps = stepList(r.steps)
    Text("Zubereitung", style = MaterialTheme.typography.titleLarge)
    if (steps.isEmpty()) Text("Noch keine Zubereitung eingetragen.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    var n = 0
    steps.forEach { s ->
        if (s.startsWith("—")) {
            n = 0
            Text(s.trim('—', ' '), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        } else {
            n++
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(36.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("$n", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer) }
                Spacer(Modifier.width(16.dp))
                SelectionContainer(Modifier.weight(1f).padding(top = 6.dp)) {
                    Text(s, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.15f))
                }
            }
        }
    }
    if (r.notes.isNotBlank()) SectionCard(Modifier.fillMaxWidth().padding(top = 8.dp), padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.StickyNote2, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp)); Text("Notizen", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        Text(r.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
