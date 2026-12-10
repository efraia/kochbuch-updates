package de.bison.kochbuch.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.data.Recipe
import de.bison.kochbuch.plan.fmtDMY
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeEditScreen(initial: Recipe, isNew: Boolean) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val wide = LocalWide.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(initial.title) }
    var servings by remember { mutableStateOf(initial.servings) }
    var time by remember { mutableStateOf(initial.timeMinutes?.toString() ?: "") }
    var tags by remember { mutableStateOf(initial.tags.joinToString(", ")) }
    var ingredients by remember { mutableStateOf(initial.ingredients.joinToString("\n")) }
    var steps by remember { mutableStateOf(initial.steps) }
    var notes by remember { mutableStateOf(initial.notes) }
    var source by remember { mutableStateOf(initial.sourceUrl) }
    var photos by remember { mutableStateOf(initial.photos) }
    var busy by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var fetching by remember { mutableStateOf(false) }

    fun build() = initial.copy(
        title = title.trim().ifBlank { "Rezept vom ${fmtDMY(LocalDate.now())}" },
        servings = servings.trim(),
        timeMinutes = time.trim().toIntOrNull(),
        tags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        ingredients = ingredients.lines().map { it.trim() }.filter { it.isNotEmpty() },
        steps = steps.trim(), notes = notes.trim(), sourceUrl = source.trim(), photos = photos,
    )
    val changed = build().copy(title = title.trim()) != initial.copy(title = initial.title.trim())

    DisposableEffect(changed) {
        nav.backOverride = if (changed) ({ confirmDiscard = true }) else null
        onDispose { nav.backOverride = null }
    }

    fun save() {
        nav.backOverride = null
        val r = build()
        app.saveRecipe(r)
        if (isNew) nav.replace(Screen.RecipeDetail(r.id)) else nav.pop()
    }

    val currentSave by rememberUpdatedState(::save)
    DisposableEffect(Unit) {
        nav.saveAction = { currentSave() }
        onDispose { nav.saveAction = null }
    }

    fun addImages(list: List<ByteArray>) {
        if (list.isEmpty()) return
        busy = true
        scope.launch {
            val ids = withContext(Dispatchers.IO) { list.mapNotNull { app.addPhoto(it) } }
            photos = photos + ids; busy = false
        }
    }

    /** Leere Felder aus der Quelle (Link) nachladen. */
    fun fillFromSource() {
        val url = linkIn(source) ?: return
        fetching = true
        scope.launch {
            try {
                val imp = withContext(Dispatchers.IO) { de.bison.kochbuch.importer.importFromUrl(url) }.recipe
                if (title.isBlank()) title = imp.title
                if (ingredients.isBlank()) ingredients = imp.ingredients.joinToString("\n")
                if (steps.isBlank()) steps = imp.steps
                if (servings.isBlank()) servings = imp.servings
                if (time.isBlank()) time = imp.timeMinutes?.toString() ?: ""
                if (tags.isBlank()) tags = imp.tags.joinToString(", ")
                app.toast("Aus dem Link ergänzt: ${imp.ingredients.size} Zutaten")
            } catch (e: Exception) { app.toast("Link konnte nicht geladen werden: ${e.message}") }
            finally { fetching = false }
        }
    }

    val fieldShape = MaterialTheme.shapes.medium
    val basics = @Composable {
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Titel") }, singleLine = true, shape = fieldShape)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(servings, { servings = it }, Modifier.weight(1f), label = { Text("Portionen") }, singleLine = true, shape = fieldShape)
            OutlinedTextField(time, { time = it.filter(Char::isDigit) }, Modifier.weight(1f), label = { Text("Zeit (min)") },
                singleLine = true, shape = fieldShape, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        OutlinedTextField(tags, { tags = it }, Modifier.fillMaxWidth(), label = { Text("Stichwörter (mit Komma)") },
            placeholder = { Text("z. B. vegetarisch, schnell, Pasta") }, singleLine = true, shape = fieldShape)
        OutlinedTextField(source, { source = it }, Modifier.fillMaxWidth(), label = { Text("Quelle / Link") }, singleLine = true, shape = fieldShape,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            trailingIcon = {
                if (fetching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else if (linkIn(source) != null && (ingredients.isBlank() || steps.isBlank()))
                    TextButton(::fillFromSource) { Text("Auslesen") }
            })
        Text("Fotos", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            photos.forEachIndexed { i, pid ->
                Box {
                    PhotoImage(pid, Modifier.size(120.dp).clip(MaterialTheme.shapes.medium), maxSize = 300)
                    SmallRound(Icons.Filled.Close, "Foto entfernen", Modifier.align(Alignment.TopEnd)) { photos = photos - pid }
                    if (i > 0) SmallRound(Icons.Outlined.Star, "Als Titelbild", Modifier.align(Alignment.BottomStart)) {
                        photos = listOf(pid) + (photos - pid)
                    }
                    if (i == 0 && photos.size > 1) Text("Titelbild", style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp))
                }
            }
            if (busy) Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            if (app.platform.canTakePhoto) AddTile(Icons.Outlined.PhotoCamera, "Kamera") {
                scope.launch { app.platform.takePhoto()?.let { addImages(listOf(it)) } }
            }
            AddTile(Icons.Outlined.AddPhotoAlternate, "Bild wählen") { scope.launch { addImages(app.platform.pickImages()) } }
        }
    }
    val texts = @Composable {
        OutlinedTextField(
            ingredients, { ingredients = it }, Modifier.fillMaxWidth().heightIn(min = 180.dp), shape = fieldShape,
            label = { Text("Zutaten – eine pro Zeile") }, placeholder = { Text("200 g Mehl\n2 Eier\n1 Prise Salz") },
        )
        OutlinedTextField(steps, { steps = it }, Modifier.fillMaxWidth().heightIn(min = 220.dp), shape = fieldShape,
            label = { Text("Zubereitung – Schritte durch Leerzeile trennen") })
        OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Notizen") }, shape = fieldShape)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (wide) sidePadding(maxWidth, max = 1140.dp, min = 32.dp) else 0.dp
        Column(Modifier.fillMaxSize()) {
            if (!wide) TopAppBar(
                title = { Text(if (isNew) "Neues Rezept" else "Bearbeiten") },
                navigationIcon = { IconButton({ if (changed) confirmDiscard = true else nav.pop() }) { Icon(Icons.Filled.Close, "Abbrechen") } },
                actions = { Button(onClick = ::save, Modifier.padding(end = 8.dp)) { Text("Speichern") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) side else 16.dp)
                    .padding(bottom = 64.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (wide) PageHeader(if (isNew) "Neues Rezept" else "Rezept bearbeiten", if (isNew) null else initial.title) {
                    PillButton("Abbrechen", Icons.Filled.Close, { if (changed) confirmDiscard = true else nav.pop() })
                    PillButton("Speichern", Icons.Filled.Check, ::save, primary = true)
                }
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Top) {
                    SectionCard(Modifier.weight(0.42f)) { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { basics() } }
                    SectionCard(Modifier.weight(0.58f)) { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { texts() } }
                } else {
                    basics(); texts()
                }
            }
        }
    }
    if (confirmDiscard) ConfirmDialog("Änderungen verwerfen?", "Deine Eingaben gehen verloren.", confirm = "Verwerfen",
        onDismiss = { confirmDiscard = false }) { nav.backOverride = null; nav.pop() }
}

@Composable
private fun SmallRound(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        modifier = modifier.padding(6.dp).size(28.dp).pointerHoverIcon(PointerIcon.Hand)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, desc, Modifier.size(16.dp)) }
    }
}

@Composable
private fun AddTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, Modifier.size(120.dp).pointerHoverIcon(PointerIcon.Hand), shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}
