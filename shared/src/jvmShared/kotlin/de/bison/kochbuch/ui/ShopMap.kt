package de.bison.kochbuch.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.bison.kochbuch.data.PantryItem
import de.bison.kochbuch.map.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.*

/** Sichtbarer Kartenausschnitt: Mitte in Web-Mercator (0..1) und Zoomstufe wie bei OSM (0 = ganze Welt). */
private class MapView {
    var cx by mutableDoubleStateOf(lonToX(10.4))
    var cy by mutableDoubleStateOf(latToY(51.0))
    var zoom by mutableDoubleStateOf(5.5)
    var size by mutableStateOf(IntSize.Zero)
    var tilePx = 256f
    /** Hat der Nutzer die Karte schon selbst bewegt? Dann nicht mehr automatisch einpassen. */
    var touched = false

    fun scale(z: Double = zoom) = tilePx * 2.0.pow(z)
    fun toScreen(x: Double, y: Double) = Offset(((x - cx) * scale() + size.width / 2).toFloat(), ((y - cy) * scale() + size.height / 2).toFloat())
    fun fromScreen(p: Offset) = (cx + (p.x - size.width / 2) / scale()) to (cy + (p.y - size.height / 2) / scale())

    /** Zoomen um einen Bildschirmpunkt (der Punkt bleibt unter dem Finger/Mauszeiger). */
    fun zoomAround(p: Offset, delta: Double) {
        touched = true
        val (px, py) = fromScreen(p)
        zoom = (zoom + delta).coerceIn(2.0, 19.0)
        cx = px - (p.x - size.width / 2) / scale()
        cy = (py - (p.y - size.height / 2) / scale()).coerceIn(0.0, 1.0)
    }
    fun pan(dx: Float, dy: Float) {
        if (dx != 0f || dy != 0f) touched = true
        cx -= dx / scale(); cy = (cy - dy / scale()).coerceIn(0.0, 1.0)
    }
    fun center(lat: Double, lon: Double, z: Double? = null) { cx = lonToX(lon); cy = latToY(lat); if (z != null) zoom = z }

    /** Alle Punkte in den Ausschnitt holen. */
    fun fit(points: List<Pair<Double, Double>>) {
        if (points.isEmpty() || size.width == 0) return
        val xs = points.map { lonToX(it.second) }; val ys = points.map { latToY(it.first) }
        cx = (xs.min() + xs.max()) / 2; cy = (ys.min() + ys.max()) / 2
        val dx = xs.max() - xs.min(); val dy = ys.max() - ys.min()
        zoom = if (dx < 1e-6 && dy < 1e-6) 14.0 else {
            val zx = log2((size.width * 0.75) / (dx * tilePx)); val zy = log2((size.height * 0.7) / (dy * tilePx))
            min(zx, zy).coerceIn(3.0, 15.0)
        }
    }
}

/**
 * Läden-Karte: jeder Laden aus „Gekauft bei“ als Markierung mit Anzahl der Produkte.
 * Antippen zeigt die Produkte; liegt eine Markierung falsch, lässt sie sich per Tipp auf die Karte versetzen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopMapDialog(items: List<PantryItem>, onOpenItem: (PantryItem) -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val wide = LocalWide.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val shops = remember(items) { shopsWithItems(items) }
    val cache = app.shopGeo
    val positions = remember { mutableStateMapOf<String, ShopPos>().apply { shops.keys.forEach { s -> cache.get(s.key)?.let { put(s.key, it) } } } }
    var status by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Shop?>(null) }
    var placing by remember { mutableStateOf(false) }
    val view = remember { MapView() }
    view.tilePx = with(density) { 256.dp.toPx() } / 1.4f  // etwas kleiner als 256 dp: mehr Überblick, Schrift noch lesbar

    // Lage unbekannter Läden nacheinander suchen (Nominatim: höchstens 1 Anfrage pro Sekunde)
    LaunchedEffect(shops.keys) {
        for (s in shops.keys) {
            if (!cache.needsLookup(s.key)) continue
            status = "Suche „${s.label}“ …"
            val r = withContext(Dispatchers.IO) { runCatching { geocodeShop(s) { delay(1100) } } }
            r.onSuccess { p -> cache.put(s.key, p); positions[s.key] = p }
                .onFailure { status = "OpenStreetMap-Suche nicht erreichbar"; return@LaunchedEffect }
            delay(1100)
        }
        status = null
    }
    val located = shops.keys.mapNotNull { s -> positions[s.key]?.takeIf { it.lat != null }?.let { s to it } }
    // Neu gefundene Läden in den Ausschnitt holen, solange der Nutzer die Karte noch nicht selbst bewegt hat
    LaunchedEffect(located.size, view.size) {
        if (!view.touched && located.isNotEmpty() && view.size.width > 0) view.fit(located.map { it.second.lat!! to it.second.lon!! })
    }

    fun place(p: Offset) {
        val s = selected ?: return
        val (x, y) = view.fromScreen(p)
        val pos = ShopPos(yToLat(y), xToLon(x), manual = true)
        cache.put(s.key, pos); positions[s.key] = pos; placing = false
        app.toast("Lage von „${s.label}“ gespeichert")
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = if (wide) Modifier.fillMaxWidth(0.92f).fillMaxHeight(0.92f) else Modifier.fillMaxSize(),
            shape = if (wide) MaterialTheme.shapes.extraLarge else RectangleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column {
                TopAppBar(
                    title = { Text("Läden-Karte") },
                    navigationIcon = { IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Schließen") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    windowInsets = if (wide) WindowInsets(0) else TopAppBarDefaults.windowInsets,
                )
                // Läden als Chips: antippen = auswählen und hinspringen
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    shops.entries.sortedByDescending { it.value.size }.forEach { (s, list) ->
                        val p = positions[s.key]
                        FilterChip(selected?.key == s.key, {
                            selected = if (selected?.key == s.key) null else s; placing = false
                            if (selected != null && p?.lat != null) view.center(p.lat, p.lon!!, max(view.zoom, 14.0))
                        }, label = { Text("${s.label} (${list.size})", maxLines = 1) }, shape = CircleShape,
                            leadingIcon = { Icon(if (p?.lat == null) Icons.Outlined.LocationOff else Icons.Outlined.Storefront, null, Modifier.size(18.dp)) })
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    MapCanvas(view, Modifier.fillMaxSize(), onTap = { p -> if (placing) place(p) else selected = null })
                    // Markierungen
                    val markerSize = 40.dp
                    val half = with(density) { (markerSize / 2).roundToPx() }
                    located.forEach { (s, p) ->
                        val o = view.toScreen(lonToX(p.lon!!), latToY(p.lat!!))
                        if (o.x < -100 || o.y < -100 || o.x > view.size.width + 100 || o.y > view.size.height + 100) return@forEach
                        val sel = selected?.key == s.key
                        Column(
                            Modifier.offset { IntOffset(o.x.roundToInt() - half * 3, o.y.roundToInt() - half) }.width(markerSize * 3),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val bg = if (p.approx) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                            Box(
                                Modifier.size(markerSize).background(bg, CircleShape)
                                    .border(if (sel) 3.dp else 2.dp, if (sel) MaterialTheme.colorScheme.onSurface else Color.White, CircleShape)
                                    .clickable { selected = if (sel) null else s; placing = false }.pointerHoverIcon(PointerIcon.Hand)
                                    .semantics { contentDescription = "${s.label}, ${shops[s]?.size ?: 0} Produkte" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${shops[s]?.size ?: 0}", color = if (p.approx) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.labelLarge)
                            }
                            Text(s.name.ifBlank { s.place }, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 2.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), CircleShape)
                                    .padding(horizontal = 6.dp, vertical = 1.dp))
                        }
                    }
                    // Zoom-Knöpfe
                    Column(Modifier.align(Alignment.TopEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val mid = Offset(view.size.width / 2f, view.size.height / 2f)
                        SmallFloatingActionButton({ view.zoomAround(mid, 1.0) }) { Icon(Icons.Outlined.Add, "Hineinzoomen") }
                        SmallFloatingActionButton({ view.zoomAround(mid, -1.0) }) { Icon(Icons.Outlined.Remove, "Herauszoomen") }
                        if (located.isNotEmpty()) SmallFloatingActionButton({ view.fit(located.map { it.second.lat!! to it.second.lon!! }) }) {
                            Icon(Icons.Outlined.ZoomOutMap, "Alle Läden zeigen")
                        }
                    }
                    // Hinweise oben links
                    val hint = when {
                        placing -> "Tippe auf die Karte, wo „${selected?.label}“ liegt"
                        status != null -> status
                        shops.isEmpty() -> "Noch keine Läden eingetragen – im Vorrat-Editor unter „Gekauft bei“."
                        else -> null
                    }
                    if (hint != null) Surface(Modifier.align(Alignment.TopStart).padding(12.dp).widthIn(max = 420.dp), shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
                        Text(hint, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("© OpenStreetMap-Mitwirkende", style = MaterialTheme.typography.labelSmall, color = Color(0xFF333333),
                        modifier = Modifier.align(Alignment.BottomEnd).background(Color.White.copy(alpha = 0.8f))
                            .clickable { app.platform.openUrl("https://www.openstreetmap.org/copyright") }.padding(horizontal = 6.dp, vertical = 2.dp))
                }
                selected?.let { s -> ShopPanel(s, shops[s].orEmpty(), positions[s.key], placing, { placing = !placing }, onOpenItem) }
            }
        }
    }
}

/** Unten: gewählter Laden mit seinen Produkten. */
@Composable
private fun ShopPanel(s: Shop, list: List<PantryItem>, pos: ShopPos?, placing: Boolean, onPlace: () -> Unit, onOpenItem: (PantryItem) -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()).navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.label, style = MaterialTheme.typography.titleMedium)
                Text(when {
                    pos?.lat == null -> "Lage nicht gefunden – setze sie selbst auf der Karte"
                    pos.manual -> "Lage von dir gesetzt · ${list.size} Produkte"
                    pos.approx -> "Nur der Ort wurde gefunden (Ortsmitte) · ${list.size} Produkte"
                    else -> "${list.size} Produkte im Vorrat"
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (placing) TextButton(onPlace) { Text("Abbrechen") }
            else OutlinedButton(onPlace) {
                Icon(Icons.Outlined.EditLocationAlt, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Lage setzen")
            }
        }
        Spacer(Modifier.height(8.dp))
        list.sortedBy { it.name.lowercase() }.forEach { p ->
            Row(Modifier.fillMaxWidth().clickable { onOpenItem(p) }.heightIn(min = 44.dp).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(de.bison.kochbuch.food.categoryEmoji(p.category), Modifier.width(32.dp))
                Text(p.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.location.isNotBlank()) Text(p.location, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** OSM-Kacheln zeichnen; Ziehen/Zwei-Finger-Zoom, Mausrad, Antippen. */
@Composable
private fun MapCanvas(view: MapView, modifier: Modifier, onTap: (Offset) -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val tiles = remember { mutableStateMapOf<String, ImageBitmap>() }
    val loading = remember { mutableSetOf<String>() }
    val gate = remember { Semaphore(2) }  // OSM-Regeln: wenige gleichzeitige Verbindungen
    val tileCache = app.tileCache
    val bg = MaterialTheme.colorScheme.surfaceVariant

    // Welche Kacheln sind sichtbar?
    val z = floor(view.zoom).toInt().coerceIn(0, 19)
    val n = 1 shl z
    val drawn = view.scale() / n  // Kachelgröße in Pixeln auf dem Bildschirm
    val w = view.size.width; val h = view.size.height
    val x0 = floor((view.cx - w / 2.0 / view.scale()) * n).toInt(); val x1 = floor((view.cx + w / 2.0 / view.scale()) * n).toInt()
    val y0 = floor((view.cy - h / 2.0 / view.scale()) * n).toInt().coerceAtLeast(0); val y1 = floor((view.cy + h / 2.0 / view.scale()) * n).toInt().coerceAtMost(n - 1)
    val needed = buildList { if (w > 0) for (ty in y0..y1) for (tx in x0..x1) add(Triple(tx, ty, Math.floorMod(tx, n))) }

    SideEffect {
        for ((_, ty, wx) in needed) {
            val key = "$z/$wx/$ty"
            if (key in tiles || !loading.add(key)) continue
            scope.launch {
                val img = gate.withPermit {
                    withContext(Dispatchers.IO) { runCatching { app.platform.decodeImageBytes(tileCache.load(z, wx, ty), 512) }.getOrNull() }
                }
                if (img != null) {
                    if (tiles.size > 200) tiles.keys.filter { !it.startsWith("$z/") }.take(60).forEach { tiles.remove(it) }
                    tiles[key] = img
                }
                loading.remove(key)
            }
        }
    }

    Canvas(
        modifier.clipToBounds().onSizeChanged { view.size = it }
            .pointerInput(Unit) { detectTransformGestures { c, pan, zoom, _ -> view.pan(pan.x, pan.y); if (zoom != 1f) view.zoomAround(c, log2(zoom.toDouble())) } }
            .pointerInput(Unit) { detectTapGestures(onTap = onTap, onDoubleTap = { view.zoomAround(it, 1.0) }) }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type == PointerEventType.Scroll) {
                            val c = e.changes.first()
                            view.zoomAround(c.position, -c.scrollDelta.y * 0.5)
                            e.changes.forEach { it.consume() }
                        }
                    }
                }
            }
            .semantics { contentDescription = "Karte" },
    ) {
        drawRect(bg)
        for ((tx, ty, wx) in needed) {
            val img = tiles["$z/$wx/$ty"] ?: continue
            val sx = ((tx.toDouble() / n - view.cx) * view.scale() + w / 2.0)
            val sy = ((ty.toDouble() / n - view.cy) * view.scale() + h / 2.0)
            drawImage(img, dstOffset = IntOffset(floor(sx).toInt(), floor(sy).toInt()),
                dstSize = IntSize(ceil(sx + drawn).toInt() - floor(sx).toInt(), ceil(sy + drawn).toInt() - floor(sy).toInt()))
        }
    }
}
