package de.bison.kochbuch.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.bison.kochbuch.SyncStatus
import de.bison.kochbuch.food.foodEmoji
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Größte Inhaltsbreite im Website-Layout. */
val MAX_CONTENT = 1240.dp

/** Am PC dürfen Raster breiter werden. */
val MAX_PC = 1680.dp

/** Seitenabstand, damit Inhalte auf breiten Fenstern mittig mit max. [MAX_CONTENT] Breite stehen. */
fun sidePadding(available: Dp, max: Dp = MAX_CONTENT, min: Dp = 16.dp): Dp =
    maxOf(min, (available - max) / 2)

@Composable
fun SyncAction() {
    val app = LocalApp.current
    val status = app.syncStatus
    if (app.settings.syncMode == de.bison.kochbuch.data.SyncMode.AUS) return
    IconButton(onClick = { app.sync() }) {
        when (status) {
            SyncStatus.Running -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            is SyncStatus.Error -> Icon(Icons.Filled.SyncProblem, "Sync-Fehler: ${status.message}", tint = MaterialTheme.colorScheme.error)
            is SyncStatus.Ok -> Icon(Icons.Filled.CloudDone, "Synchronisiert")
            SyncStatus.Idle -> Icon(Icons.Outlined.Sync, "Jetzt synchronisieren")
        }
    }
}

/** Hover-Zustand (Desktop); auf dem Handy immer false. */
@Composable
fun rememberHover(): Pair<MutableInteractionSource, State<Boolean>> {
    val src = remember { MutableInteractionSource() }
    return src to src.collectIsHoveredAsState()
}

/** Karte mit weichem Schatten, die beim Überfahren mit der Maus leicht anhebt. */
@Composable
fun HoverCard(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.(hovered: Boolean) -> Unit) {
    val (src, hovered) = rememberHover()
    val elevation by animateDpAsState(if (hovered.value) 10.dp else 1.dp, label = "elev")
    val lift by animateDpAsState(if (hovered.value) (-3).dp else 0.dp, label = "lift")
    Card(
        onClick = onClick,
        modifier = modifier.offset(y = lift).hoverable(src).pointerHoverIcon(PointerIcon.Hand),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        interactionSource = src,
    ) { content(hovered.value) }
}

/** Bild, das beim Hover leicht hineinzoomt (Ausschnitt bleibt gleich). */
fun Modifier.zoomOnHover(hovered: Boolean, scale: Float) = this.graphicsLayer { scaleX = scale; scaleY = scale }

@Composable
fun hoverScale(hovered: Boolean) = animateFloatAsState(if (hovered) 1.06f else 1f, label = "zoom").value

/** Foto aus dem lokalen Speicher, asynchron geladen. */
@Composable
fun PhotoImage(photoId: String, modifier: Modifier = Modifier, maxSize: Int = 600, contentScale: ContentScale = ContentScale.Crop, imageModifier: Modifier = Modifier) {
    val app = LocalApp.current
    var img by remember(photoId, maxSize) { mutableStateOf<ImageBitmap?>(null) }
    var missing by remember(photoId, maxSize) { mutableStateOf(false) }
    LaunchedEffect(photoId, maxSize, app.syncStatus) {
        if (img == null) { img = app.image(photoId, maxSize); missing = img == null }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        val i = img
        if (i != null) Image(i, null, Modifier.fillMaxSize().then(imageModifier), contentScale = contentScale)
        else if (missing) Icon(Icons.Outlined.CloudDownload, "Foto noch nicht synchronisiert", tint = MaterialTheme.colorScheme.outline)
    }
}

/** Bild aus dem Netz (Produktfoto); [fallback] solange es lädt oder fehlt. */
@Composable
fun RemoteImage(url: String, modifier: Modifier = Modifier, maxSize: Int = 400, contentScale: ContentScale = ContentScale.Fit, fallback: @Composable () -> Unit = {}) {
    val app = LocalApp.current
    var img by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) { img = app.remoteImage(url, maxSize) }
    Box(modifier, contentAlignment = Alignment.Center) {
        val i = img
        if (i != null) Image(i, null, Modifier.fillMaxSize(), contentScale = contentScale) else fallback()
    }
}

/** Emoji eines Lebensmittels auf einer weichen Farbfläche. */
@Composable
fun EmojiTile(name: String, category: String, modifier: Modifier = Modifier, size: Int = 40) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
        Text(foodEmoji(name, category), fontSize = size.sp, textAlign = TextAlign.Center)
    }
}

/** Bild eines Vorrats: eigenes Foto > Produktfoto aus dem Netz > Emoji. */
@Composable
fun FoodImage(name: String, category: String, photo: String, imageUrl: String?, modifier: Modifier = Modifier, emojiSize: Int = 40) {
    when {
        photo.isNotBlank() -> PhotoImage(photo, modifier, maxSize = 500, contentScale = ContentScale.Crop)
        !imageUrl.isNullOrBlank() -> RemoteImage(imageUrl, modifier.background(androidx.compose.ui.graphics.Color.White), maxSize = 300) {
            EmojiTile(name, category, Modifier.fillMaxSize(), emojiSize)
        }
        else -> EmojiTile(name, category, modifier, emojiSize)
    }
}

/** Seitenkopf im Website-Layout: großer Titel, Untertitel, Aktionen rechts. */
@Composable
fun PageHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = if (LocalPc.current) 24.dp else 32.dp, bottom = if (LocalPc.current) 16.dp else 20.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

@Composable
fun PillButton(text: String, icon: ImageVector?, onClick: () -> Unit, primary: Boolean = false, enabled: Boolean = true) {
    val mod = Modifier.pointerHoverIcon(PointerIcon.Hand)
    if (primary) Button(onClick, mod, enabled = enabled, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text)
    } else OutlinedButton(onClick, mod, enabled = enabled, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Abgerundete Fläche für Abschnitte (Website-„Card“). */
@Composable
fun SectionCard(modifier: Modifier = Modifier, padding: Dp = 24.dp, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier, shape = MaterialTheme.shapes.large, color = cardColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) { Column(Modifier.padding(padding), content = content) }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(88.dp).background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.extraLarge), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 480.dp))
        action?.invoke()
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String = "Löschen", onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
fun BusyDialog(text: String) {
    AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator(Modifier.size(28.dp)); Text(text)
            }
        },
    )
}

private val dmy: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Deutsches Datum → ISO. Akzeptiert 24.12.2026, 24.12.26, 24.12., 2026-12-24. */
fun parseGermanDate(s: String): LocalDate? {
    val t = s.trim()
    if (t.isEmpty()) return null
    runCatching { return LocalDate.parse(t) }
    val m = Regex("^(\\d{1,2})\\.(\\d{1,2})\\.?(\\d{2,4})?$").find(t) ?: return null
    val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
    val yRaw = m.groupValues[3]
    val y = when {
        yRaw.isEmpty() -> LocalDate.now().year
        yRaw.length == 2 -> 2000 + yRaw.toInt()
        else -> yRaw.toInt()
    }
    return runCatching { LocalDate.of(y, mo, d) }.getOrNull()
}

fun formatGermanDate(iso: String): String = runCatching { LocalDate.parse(iso).format(dmy) }.getOrDefault(iso)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimpleTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück")
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

/** Schalter mit Beschriftung – die ganze Zeile ist antippbar und wird als ein Element vorgelesen. */
@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.small)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked, onCheckedChange = null)
    }
}
