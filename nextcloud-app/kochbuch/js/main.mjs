// Kochbuch – Weboberfläche für Nextcloud. Ohne Build-Schritt, reines ES-Modul.
import * as L from './logic.mjs'

const root = document.getElementById('kochbuch-app')
const BASE = location.pathname.replace(/\/apps\/kochbuch.*$/, '/apps/kochbuch')
const TOKEN = document.head.dataset.requesttoken || (window.OC && window.OC.requestToken) || ''

// ================================================================== Zustand

const S = {
	data: { format: 1, recipes: [], pantry: [], plan: [], shopping: [] },
	folder: root.dataset.folder || 'Dokumente/Kochbuch',
	loaded: false,
	error: null,
	query: '', onlyFav: false, tag: null,
	importing: false, importError: null,
	monday: L.mondayOf(L.today()),
	pantryFilter: null,
	edit: null, // { recipe, isNew, photos }
	dialog: null,
	slots: ['Frühstück', 'Mittag', 'Abend'],
}

// ================================================================== Server

async function api(method, path, body, isForm = false) {
	const opt = { method, headers: { requesttoken: TOKEN, Accept: 'application/json' }, credentials: 'same-origin' }
	if (body !== undefined) {
		if (isForm) opt.body = body
		else { opt.headers['Content-Type'] = 'application/json'; opt.body = JSON.stringify(body) }
	}
	const r = await fetch(BASE + path, opt)
	let j = {}
	try { j = await r.json() } catch { /* leer */ }
	if (!r.ok) throw new Error(j.error || j.message || `Fehler ${r.status}`)
	return j
}

async function load() {
	try {
		const j = await api('GET', '/api/data')
		S.data = j.data; S.folder = j.folder; S.loaded = true; S.error = null
	} catch (e) { S.error = e.message }
	render()
}

/** Änderungen speichern; der Server führt sie in die Sync-Datei ein. */
async function ops(list, msg) {
	try {
		const j = await api('POST', '/api/ops', { ops: list })
		S.data = j.data
		if (msg) toast(msg)
	} catch (e) { toast('Speichern fehlgeschlagen: ' + e.message, true) }
	render()
}
const upsert = (coll, item, msg) => ops([{ op: 'upsert', coll, item }], msg)
const del = (coll, id, msg) => ops([{ op: 'delete', coll, id }], msg)

async function uploadFiles(files) {
	const ids = []
	for (const f of files) {
		const fd = new FormData()
		fd.append('image', f)
		try { ids.push((await api('POST', '/api/photo', fd, true)).id) } catch (e) { toast('Bild „' + f.name + '“: ' + e.message, true) }
	}
	return ids
}

const photoUrl = id => `${BASE}/api/photo/${encodeURIComponent(id)}`
const offUrl = u => `${BASE}/api/offimg?u=${encodeURIComponent(u)}`

// ================================================================== Helfer

const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]))
const D = () => S.data
const recipes = () => L.live(D().recipes)
const pantry = () => L.live(D().pantry)
const shopping = () => L.live(D().shopping)
const go = h => { location.hash = h }
const route = () => (location.hash || '#/').slice(1).split('/').filter(Boolean)

const ICON = {
	book: '<path d="M4 5a2 2 0 0 1 2-2h5v17H6a2 2 0 0 0-2 2zM20 5a2 2 0 0 0-2-2h-5v17h5a2 2 0 0 1 2 2z"/>',
	cal: '<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M3 10h18M8 3v4M16 3v4"/>',
	cart: '<path d="M3 4h2l2.4 11h11l2-8H6.2"/><circle cx="9" cy="19.5" r="1.5"/><circle cx="17" cy="19.5" r="1.5"/>',
	kitchen: '<rect x="5" y="2" width="14" height="20" rx="2"/><path d="M5 10h14M9 5v2M9 13v3"/>',
	gear: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/>',
	search: '<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>',
	link: '<path d="M10 13a5 5 0 0 0 7.5.5l3-3a5 5 0 0 0-7-7l-1.7 1.7"/><path d="M14 11a5 5 0 0 0-7.5-.5l-3 3a5 5 0 0 0 7 7l1.7-1.7"/>',
	plus: '<path d="M12 5v14M5 12h14"/>',
	star: '<path d="m12 3 2.8 5.7 6.2.9-4.5 4.4 1 6.2L12 17.3 6.5 20.2l1-6.2L3 9.6l6.2-.9z"/>',
	timer: '<circle cx="12" cy="13" r="8"/><path d="M12 9v4l2 2M9 2h6"/>',
	people: '<circle cx="9" cy="8" r="3.5"/><path d="M2.5 20a6.5 6.5 0 0 1 13 0M16 4.5a3.5 3.5 0 0 1 0 7M21.5 20a6.5 6.5 0 0 0-4-6"/>',
	egg: '<path d="M12 3c3.5 0 7 6 7 11a7 7 0 0 1-14 0c0-5 3.5-11 7-11z"/>',
	back: '<path d="M19 12H5M12 19l-7-7 7-7"/>',
	edit: '<path d="M4 20h4L19 9l-4-4L4 16z"/>',
	trash: '<path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3"/>',
	print: '<path d="M7 9V3h10v6M7 18H5a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2"/><rect x="7" y="14" width="10" height="7"/>',
	copy: '<rect x="9" y="9" width="12" height="12" rx="2"/><path d="M5 15V5a2 2 0 0 1 2-2h10"/>',
	close: '<path d="M6 6l12 12M18 6 6 18"/>',
	check: '<path d="m5 12 5 5 9-10"/>',
	left: '<path d="m15 18-6-6 6-6"/>',
	right: '<path d="m9 18 6-6-6-6"/>',
	photo: '<rect x="3" y="5" width="18" height="15" rx="2"/><circle cx="12" cy="12.5" r="3.5"/><path d="M8 5l1.5-2h5L16 5"/>',
	open: '<path d="M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5"/>',
	addcart: '<path d="M3 4h2l2.4 11h11l2-8H6.2"/><circle cx="9" cy="19.5" r="1.5"/><circle cx="17" cy="19.5" r="1.5"/><path d="M13 8v4M11 10h4"/>',
	note: '<path d="M5 3h10l4 4v14H5z"/><path d="M9 12h6M9 16h4"/>',
	clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
	cloud: '<path d="M7 18a5 5 0 1 1 .7-9.95A6 6 0 0 1 19 10a4 4 0 0 1-1 8z"/>',
	dish: '<path d="M3 13h18a9 9 0 0 1-18 0zM12 4v3M8 6l1 2M16 6l-1 2"/>',
}
const icon = (n, cls = '') => `<svg class="kb-i ${cls}" viewBox="0 0 24 24" aria-hidden="true">${ICON[n] || ''}</svg>`

let toastTimer
function toast(msg, bad = false) {
	let t = document.getElementById('kb-toast')
	if (!t) { t = document.createElement('div'); t.id = 'kb-toast'; document.body.appendChild(t) }
	t.className = 'kb-toast show' + (bad ? ' bad' : '')
	t.textContent = msg
	clearTimeout(toastTimer)
	toastTimer = setTimeout(() => { t.className = 'kb-toast' }, 4500)
}

async function copy(text, what) {
	try { await navigator.clipboard.writeText(text); toast(what + ' in die Zwischenablage kopiert') }
	catch { toast('Kopieren nicht möglich', true) }
}

/** Druckansicht: Inhalt in einen eigenen Bereich, der nur beim Drucken sichtbar ist. */
function printHtml(html, landscape = false) {
	let p = document.getElementById('kb-print')
	if (!p) { p = document.createElement('div'); p.id = 'kb-print'; document.body.appendChild(p) }
	p.innerHTML = html
	document.body.classList.add('kb-printing')
	document.body.classList.toggle('kb-landscape', landscape)
	setTimeout(() => { window.print(); document.body.classList.remove('kb-printing') }, 50)
}

/** Nextcloud-Theme (hell/dunkel) an der Hintergrundfarbe des Themes erkennen. */
function isDark() {
	const probe = document.createElement('div')
	probe.style.cssText = 'position:absolute;visibility:hidden;background:var(--color-main-background, transparent)'
	document.body.appendChild(probe)
	const c = getComputedStyle(probe).backgroundColor.match(/[\d.]+/g)
	probe.remove()
	if (!c || (c.length > 3 && Number(c[3]) === 0)) return matchMedia('(prefers-color-scheme: dark)').matches
	const [r, g, b] = c.map(Number)
	return (0.299 * r + 0.587 * g + 0.114 * b) < 128
}

// ================================================================== Grundgerüst

const TABS = [
	['', 'Rezepte', 'book'], ['plan', 'Wochenplan', 'cal'], ['einkauf', 'Einkauf', 'cart'],
	['vorrat', 'Vorrat', 'kitchen'], ['einstellungen', 'Einstellungen', 'gear'],
]

function header(active) {
	const open = shopping().filter(s => !s.done).length
	return `<header class="kb-head">
		<a class="kb-logo" href="#/"><span class="kb-logo-mark">${icon('dish')}</span>Kochbuch</a>
		<nav class="kb-nav">${TABS.map(([h, label, ic]) => `<a href="#/${h}" class="kb-pill ${active === h ? 'on' : ''}">${icon(ic)}${label}${h === 'einkauf' && open ? ` <b class="kb-badge">${open}</b>` : ''}</a>`).join('')}</nav>
		<span class="kb-sync" title="Sync-Datei">${icon('cloud')}${esc(S.folder)}</span>
	</header>`
}

function render() {
	root.classList.toggle('kb-dark', isDark())
	if (!S.loaded) {
		root.innerHTML = S.error ? `<div class="kb-page"><div class="kb-empty"><h2>Kochbuch konnte nicht geladen werden</h2><p>${esc(S.error)}</p></div></div>` : '<div class="kb-loading">Kochbuch wird geladen …</div>'
		return
	}
	const [page, arg] = route()
	let body
	switch (page) {
		case 'rezept': body = recipeDetail(arg); break
		case 'bearbeiten': body = recipeEdit(arg); break
		case 'plan': body = planPage(); break
		case 'einkauf': body = shoppingPage(); break
		case 'vorrat': body = pantryPage(); break
		case 'einstellungen': body = settingsPage(); break
		default: body = recipesPage()
	}
	const tab = ['rezept', 'bearbeiten'].includes(page) || !page ? '' : page
	const scroll = root.querySelector('.kb-scroll')?.scrollTop || 0
	const keepScroll = S.keepScroll
	root.innerHTML = header(tab) + `<div class="kb-scroll">${body}</div>` + (S.dialog ? dialogHtml() : '')
	if (keepScroll) root.querySelector('.kb-scroll').scrollTop = scroll
	S.keepScroll = false
	afterRender(page)
}

function afterRender(page) {
	if (!page) bindRecipeSearch()
	if (page === 'einkauf') bindFoodSearch(f => upsert('shopping', { id: L.uuid(), name: f.name, amount: f.source === 'Open Food Facts' ? (f.quantity || '') : '', category: f.category, done: false, fromRecipe: '' }, `„${f.name}“ auf der Liste`))
	if (page === 'vorrat') bindFoodSearch(f => openPantryDialog({ id: L.uuid(), name: f.name, category: f.category, brand: f.brand || '', amount: f.quantity || '', barcode: f.barcode || '', bestBefore: '', note: '', photo: '' }, f.imageUrl || null))
	if (S.dialog?.after) S.dialog.after()
}

// ================================================================== Rezepte: Übersicht

const linkIn = t => { const m = t.trim().match(/https?:\/\/\S+|www\.\S+\.\S+/); return m && t.trim().length - m[0].length < 40 ? m[0] : null }

function filteredRecipes() {
	const q = linkIn(S.query) ? '' : S.query.trim().toLowerCase()
	return recipes().filter(r => (!S.onlyFav || r.favorite) && (!S.tag || (r.tags || []).some(t => t.toLowerCase() === S.tag.toLowerCase()))
		&& (!q || r.title.toLowerCase().includes(q) || (r.tags || []).some(t => t.toLowerCase().includes(q)) || (r.ingredients || []).some(i => i.toLowerCase().includes(q))))
		.sort((a, b) => (b.favorite - a.favorite) || ((b.createdAt || 0) - (a.createdAt || 0)))
}

function recipesPage() {
	const all = recipes()
	const monday = L.mondayOf(L.today())
	const planned = L.live(D().plan).filter(e => { const d = L.parseIso(e.date); return d >= monday && d < L.addDays(monday, 7) }).length
	const tags = Object.entries(all.flatMap(r => r.tags || []).reduce((m, t) => (m[t.trim()] = (m[t.trim()] || 0) + 1, m), {}))
		.sort((a, b) => b[1] - a[1]).slice(0, 14).map(([t]) => t)
	return `<div class="kb-page">
		<section class="kb-hero">
			<div class="kb-eyebrow">GUTEN APPETIT</div>
			<h1>Was kochen wir heute?</h1>
			<p class="kb-hero-sub">${all.length} Rezepte · ${all.filter(r => r.favorite).length} Favoriten · ${planned} diese Woche geplant</p>
			<label class="kb-search big">${icon('search')}<input id="kb-q" type="text" autocomplete="off" placeholder="Rezept suchen – oder Link einfügen, um es automatisch zu übernehmen" value="${esc(S.query)}">${S.importing ? '<span class="kb-spin"></span>' : ''}</label>
			<p class="kb-hero-msg" id="kb-import-msg">${S.importing ? 'Rezept wird übernommen … Zutaten, Zubereitung und Foto werden ausgelesen.' : S.importError ? `<span class="bad">${esc(S.importError)}</span>` : ''}</p>
			<div class="kb-row">
				<button class="kb-btn primary" data-act="new-recipe">${icon('plus')}Neues Rezept</button>
				<button class="kb-btn soft" data-act="link-dialog">${icon('link')}Aus Link</button>
				<button class="kb-btn soft" data-act="photo-recipe">${icon('photo')}Aus Foto</button>
				<input type="file" id="kb-photo-recipe" accept="image/*" multiple hidden>
			</div>
		</section>
		${all.length ? `<div class="kb-chips">
			<button class="kb-chip ${S.onlyFav ? 'on' : ''}" data-act="fav-filter">${icon('star')}Favoriten</button>
			${tags.map(t => `<button class="kb-chip ${S.tag === t ? 'on' : ''}" data-act="tag" data-v="${esc(t)}">${esc(t)}</button>`).join('')}
		</div>` : ''}
		<div id="kb-grid">${recipeGrid()}</div>
	</div>`
}

function recipeGrid() {
	const all = recipes()
	if (!all.length) return `<div class="kb-empty">${icon('book', 'big')}<h2>Dein Kochbuch ist noch leer</h2><p>Füge oben einfach einen Link zu einem Rezept ein (z. B. von Chefkoch) – Zutaten, Zubereitung und Foto werden automatisch übernommen.</p></div>`
	const list = filteredRecipes()
	if (!list.length) return `<div class="kb-empty"><h2>Nichts gefunden</h2><p>Andere Suche oder Filter probieren.</p></div>`
	return `<h2 class="kb-h2">${list.length === all.length ? `Alle Rezepte · ${list.length}` : `${list.length} von ${all.length} Rezepten`}</h2>
		<div class="kb-grid">${list.map(recipeCard).join('')}</div>`
}

function recipeCard(r) {
	const img = r.photos?.length ? `<img src="${photoUrl(r.photos[0])}" alt="" loading="lazy">` : `<div class="kb-noimg">${icon('dish')}</div>`
	return `<a class="kb-card" href="#/rezept/${esc(r.id)}">
		<div class="kb-card-img">${img}<button class="kb-fav ${r.favorite ? 'on' : ''}" data-act="fav" data-id="${esc(r.id)}" title="Favorit">${icon('star')}</button></div>
		<div class="kb-card-body">
			<div class="kb-tagline">${esc((r.tags || []).slice(0, 2).join(' · ').toUpperCase()) || '&nbsp;'}</div>
			<h3>${esc(r.title || 'Ohne Titel')}</h3>
			<div class="kb-meta">${r.timeMinutes ? `<span>${icon('timer')}${r.timeMinutes} min</span>` : ''}${r.servings ? `<span>${icon('people')}${esc(r.servings.slice(0, 12))}</span>` : ''}${r.ingredients?.length ? `<span>${icon('egg')}${r.ingredients.length} Zutaten</span>` : ''}</div>
		</div>
	</a>`
}

function bindRecipeSearch() {
	const q = document.getElementById('kb-q')
	if (!q) return
	if (S.focusSearch) { q.focus(); q.setSelectionRange(q.value.length, q.value.length); S.focusSearch = false }
	q.addEventListener('input', () => {
		S.query = q.value; S.importError = null
		const link = linkIn(S.query)
		if (link) startImport(link)
		else document.getElementById('kb-grid').innerHTML = recipeGrid()
	})
	q.addEventListener('keydown', e => { if (e.key === 'Enter' && linkIn(q.value)) startImport(linkIn(q.value)) })
	const file = document.getElementById('kb-photo-recipe')
	file?.addEventListener('change', async () => {
		const ids = await uploadFiles([...file.files])
		if (!ids.length) return
		S.edit = { recipe: emptyRecipe({ photos: ids }), isNew: true }
		go('#/bearbeiten/neu')
	})
}

async function startImport(url) {
	if (S.importing) return
	S.importing = true; S.importError = null; render()
	try {
		const j = await api('POST', '/api/import', { url })
		S.data = j.data; S.query = ''
		if (j.existing) toast('Dieses Rezept ist schon in deinem Kochbuch')
		else {
			const r = L.recipe(S.data, j.id)
			const steps = L.stepList(r?.steps || '').filter(s => !s.startsWith('—')).length
			toast(j.complete ? `„${r.title}“ übernommen: ${r.ingredients.length} Zutaten, ${steps} Schritte` : 'Teilweise übernommen – bitte prüfen und ergänzen')
		}
		S.importing = false
		if (S.dialog?.kind === 'link') S.dialog = null
		go(j.complete === false ? `#/bearbeiten/${j.id}` : `#/rezept/${j.id}`)
	} catch (e) {
		S.importing = false; S.importError = e.message
		if (S.dialog?.kind === 'link') S.dialog.error = e.message
		render()
	}
}

const emptyRecipe = (extra = {}) => ({ id: L.uuid(), title: '', servings: '', tags: [], ingredients: [], steps: '', notes: '', sourceUrl: '', photos: [], favorite: false, createdAt: Date.now(), ...extra })

// ================================================================== Rezept: Detail

function recipeDetail(id) {
	const r = L.recipe(D(), id)
	if (!r) return `<div class="kb-page"><div class="kb-empty"><h2>Rezept nicht gefunden</h2><p><a href="#/">Zurück zur Übersicht</a></p></div></div>`
	const pan = pantry()
	const lines = r.ingredients || []
	const real = lines.filter(l => !L.isHeader(l))
	const have = real.filter(l => L.inPantry(l, pan)).length
	const host = r.sourceUrl ? r.sourceUrl.replace(/^https?:\/\/(www\.)?/, '').split('/')[0] : ''
	let n = 0
	const steps = L.stepList(r.steps || '').map(s => {
		if (s.startsWith('—')) { n = 0; return `<h3 class="kb-section">${esc(s.replace(/^—\s*|\s*—$/g, ''))}</h3>` }
		n++
		return `<div class="kb-step"><span class="kb-num">${n}</span><p>${esc(s)}</p></div>`
	}).join('')
	return `<div class="kb-page narrow">
		<section class="kb-dhero">
			${r.photos?.length ? `<img src="${photoUrl(r.photos[0])}" alt="">` : '<div class="kb-dhero-grad"></div>'}
			<div class="kb-dhero-shade"></div>
			<div class="kb-dhero-top"><a class="kb-glass" href="#/" title="Zurück">${icon('back')}</a><button class="kb-glass ${r.favorite ? 'gold' : ''}" data-act="fav" data-id="${esc(r.id)}" title="Favorit">${icon('star')}</button></div>
			<div class="kb-dhero-text">
				${r.tags?.length ? `<div class="kb-row">${r.tags.slice(0, 4).map(t => `<span class="kb-glasstag">${esc(t)}</span>`).join('')}</div>` : ''}
				<h1>${esc(r.title)}</h1>
				<div class="kb-meta light">${r.timeMinutes ? `<span>${icon('timer')}${r.timeMinutes} Minuten</span>` : ''}${r.servings ? `<span>${icon('people')}${esc(r.servings)} Portionen</span>` : ''}${host ? `<a href="${esc(r.sourceUrl)}" target="_blank" rel="noopener noreferrer">${icon('open')}${esc(host)}</a>` : ''}</div>
			</div>
		</section>
		<div class="kb-row kb-actions">
			<button class="kb-btn primary" data-act="plan-recipe" data-id="${esc(r.id)}">${icon('cal')}Einplanen</button>
			<button class="kb-btn" data-act="missing" data-id="${esc(r.id)}">${icon('addcart')}Fehlendes einkaufen</button>
			<a class="kb-btn" href="#/bearbeiten/${esc(r.id)}">${icon('edit')}Bearbeiten</a>
			<button class="kb-btn" data-act="copy-recipe" data-id="${esc(r.id)}">${icon('copy')}Kopieren</button>
			<button class="kb-btn" data-act="print-recipe" data-id="${esc(r.id)}">${icon('print')}Drucken</button>
			<button class="kb-btn text bad" data-act="delete-recipe" data-id="${esc(r.id)}">${icon('trash')}Löschen</button>
		</div>
		<div class="kb-twocol">
			<aside class="kb-box">
				<div class="kb-box-head"><h2>Zutaten</h2>${r.servings ? `<span class="kb-muted">für ${esc(r.servings)}</span>` : ''}</div>
				${real.length ? `<div class="kb-have ${have ? 'ok' : ''}">${have} von ${real.length} im Vorrat</div><div class="kb-bar"><i style="width:${Math.round(100 * have / real.length)}%"></i></div>` : '<p class="kb-muted">Keine Zutaten eingetragen.</p>'}
				<ul class="kb-ing">${lines.map(l => {
		if (L.isHeader(l)) return `<li class="hdr">${esc(l.replace(/^—\s*|\s*—$|:$/g, ''))}</li>`
		const p = L.inPantry(l, pan)
		return `<li class="${p ? 'have' : ''}"><span class="kb-dot">${p ? icon('check') : ''}</span><div>${esc(l)}${p ? `<small>im Vorrat: ${esc(p.name)}${p.amount ? ' · ' + esc(p.amount) : ''}</small>` : ''}</div></li>`
	}).join('')}</ul>
			</aside>
			<div class="kb-steps">
				<h2>Zubereitung</h2>
				${steps || '<p class="kb-muted">Noch keine Zubereitung eingetragen.</p>'}
				${r.notes ? `<div class="kb-box kb-notes"><h3>${icon('note')}Notizen</h3><p>${esc(r.notes)}</p></div>` : ''}
			</div>
		</div>
		${r.photos?.length > 1 ? `<h2 class="kb-h2">Fotos</h2><div class="kb-gallery">${r.photos.map(p => `<a href="${photoUrl(p)}" target="_blank"><img src="${photoUrl(p)}" alt="" loading="lazy"></a>`).join('')}</div>` : ''}
	</div>`
}

function recipePrint(r) {
	return `<h1>${esc(r.title)}</h1><p class="meta">${[r.servings && 'Portionen: ' + esc(r.servings), r.timeMinutes && `Zeit: ${r.timeMinutes} min`].filter(Boolean).join(' · ')}</p>
		<h2>Zutaten</h2><ul>${(r.ingredients || []).map(i => `<li>${esc(i)}</li>`).join('')}</ul>
		<h2>Zubereitung</h2>${L.stepList(r.steps || '').map((s, i) => `<p>${s.startsWith('—') ? `<b>${esc(s)}</b>` : `${i + 1}. ${esc(s)}`}</p>`).join('')}
		${r.notes ? `<h2>Notizen</h2><p>${esc(r.notes)}</p>` : ''}${r.sourceUrl ? `<p class="meta">Quelle: ${esc(r.sourceUrl)}</p>` : ''}`
}

// ================================================================== Rezept: Bearbeiten

function recipeEdit(id) {
	if (!S.edit || (id !== 'neu' && S.edit.recipe.id !== id)) {
		const r = id === 'neu' ? emptyRecipe() : L.recipe(D(), id)
		if (!r) return recipeDetail(id)
		S.edit = { recipe: JSON.parse(JSON.stringify(r)), isNew: id === 'neu' }
	}
	const r = S.edit.recipe
	return `<div class="kb-page narrow">
		<div class="kb-pagehead"><div><h1>${S.edit.isNew ? 'Neues Rezept' : 'Rezept bearbeiten'}</h1>${S.edit.isNew ? '' : `<p>${esc(r.title)}</p>`}</div>
			<div class="kb-row"><button class="kb-btn" data-act="edit-cancel">${icon('close')}Abbrechen</button><button class="kb-btn primary" data-act="edit-save">${icon('check')}Speichern</button></div></div>
		<form class="kb-twocol form" id="kb-form">
			<div class="kb-box">
				<label class="kb-field"><span>Titel</span><input name="title" value="${esc(r.title)}"></label>
				<div class="kb-row2"><label class="kb-field"><span>Portionen</span><input name="servings" value="${esc(r.servings)}"></label>
				<label class="kb-field"><span>Zeit (min)</span><input name="timeMinutes" inputmode="numeric" value="${esc(r.timeMinutes ?? '')}"></label></div>
				<label class="kb-field"><span>Stichwörter (mit Komma)</span><input name="tags" placeholder="z. B. vegetarisch, schnell, Pasta" value="${esc((r.tags || []).join(', '))}"></label>
				<label class="kb-field"><span>Quelle / Link</span><input name="sourceUrl" value="${esc(r.sourceUrl)}"></label>
				<span class="kb-label">Fotos</span>
				<div class="kb-photos" id="kb-photos">${editPhotos()}</div>
			</div>
			<div class="kb-box">
				<label class="kb-field"><span>Zutaten – eine pro Zeile</span><textarea name="ingredients" rows="9" placeholder="200 g Mehl&#10;2 Eier&#10;1 Prise Salz">${esc((r.ingredients || []).join('\n'))}</textarea></label>
				<label class="kb-field"><span>Zubereitung – Schritte durch Leerzeile trennen</span><textarea name="steps" rows="12">${esc(r.steps)}</textarea></label>
				<label class="kb-field"><span>Notizen</span><textarea name="notes" rows="3">${esc(r.notes)}</textarea></label>
			</div>
		</form>
	</div>`
}

function editPhotos() {
	const ph = S.edit.recipe.photos || []
	return ph.map((p, i) => `<div class="kb-thumb"><img src="${photoUrl(p)}" alt="">
		<button type="button" class="kb-mini" data-act="photo-remove" data-i="${i}" title="Entfernen">${icon('close')}</button>
		${i > 0 ? `<button type="button" class="kb-mini left" data-act="photo-cover" data-i="${i}" title="Als Titelbild">${icon('star')}</button>` : (ph.length > 1 ? '<span class="kb-cover">Titelbild</span>' : '')}</div>`).join('')
		+ `<label class="kb-addtile">${icon('photo')}<span>Bild hinzufügen</span><input type="file" accept="image/*" multiple hidden id="kb-photo-add"></label>`
}

function readForm() {
	const f = document.getElementById('kb-form')
	if (!f) return
	const v = n => f.elements[n].value
	Object.assign(S.edit.recipe, {
		title: v('title'), servings: v('servings').trim(), timeMinutes: parseInt(v('timeMinutes'), 10) || null,
		tags: v('tags').split(',').map(t => t.trim()).filter(Boolean),
		ingredients: v('ingredients').split('\n').map(t => t.trim()).filter(Boolean),
		steps: v('steps').trim(), notes: v('notes').trim(), sourceUrl: v('sourceUrl').trim(),
	})
}

function bindEditPhotos() {
	document.getElementById('kb-photo-add')?.addEventListener('change', async e => {
		readForm()
		const ids = await uploadFiles([...e.target.files])
		S.edit.recipe.photos = [...(S.edit.recipe.photos || []), ...ids]
		document.getElementById('kb-photos').innerHTML = editPhotos(); bindEditPhotos()
	})
}

// ================================================================== Wochenplan

function planPage() {
	const days = L.weekDays(S.monday)
	const t = L.iso(L.today())
	return `<div class="kb-page wide">
		<div class="kb-pagehead"><div><h1>Wochenplan</h1><p>Plane deine Gerichte – und schick fehlende Zutaten direkt auf die Einkaufsliste.</p></div>
			<div class="kb-row"><button class="kb-btn" data-act="copy-plan">${icon('copy')}Kopieren</button><button class="kb-btn" data-act="print-plan">${icon('print')}Drucken</button><button class="kb-btn primary" data-act="week-missing">${icon('addcart')}Fehlendes einkaufen</button></div></div>
		<div class="kb-row"><div class="kb-week"><button data-act="week" data-v="-1" title="Vorige Woche">${icon('left')}</button><span>${L.weekTitle(S.monday)}</span><button data-act="week" data-v="1" title="Nächste Woche">${icon('right')}</button></div>
			${L.iso(S.monday) !== L.iso(L.mondayOf(L.today())) ? '<button class="kb-btn text" data-act="week" data-v="0">Diese Woche</button>' : ''}</div>
		<div class="kb-cal">${days.map(d => {
		const es = L.entriesOfDay(D(), d, S.slots)
		return `<div class="kb-day ${L.iso(d) === t ? 'today' : ''}">
				<div class="kb-dayhead"><small>${L.dayShort(d).toUpperCase()}</small><b>${d.getDate()}</b></div>
				${es.map(e => {
			const r = L.recipe(D(), e.recipeId)
			return `<div class="kb-meal" ${r ? `data-act="open" data-h="#/rezept/${esc(r.id)}"` : ''}>
						${r?.photos?.length ? `<img src="${photoUrl(r.photos[0])}" alt="" loading="lazy">` : ''}
						<div class="kb-meal-body"><small>${esc(e.slot.toUpperCase())}</small><span>${esc(L.entryLabel(e, D()))}</span></div>
						<button class="kb-x" data-act="plan-del" data-id="${esc(e.id)}" title="Entfernen">${icon('close')}</button></div>`
		}).join('')}
				<button class="kb-add" data-act="plan-add" data-d="${L.iso(d)}">${icon('plus')}Hinzufügen</button>
			</div>`
	}).join('')}</div>
	</div>`
}

function planPrint() {
	const days = L.weekDays(S.monday)
	const used = S.slots.filter(s => days.some(d => L.entriesOfDay(D(), d, S.slots).some(e => e.slot === s)))
	return `<h1>Wochenplan · ${L.weekTitle(S.monday)}</h1><table><thead><tr><th></th>${days.map(d => `<th>${L.dayName(d)}<br><small>${L.fmtDM(d)}</small></th>`).join('')}</tr></thead>
		<tbody>${(used.length ? used : S.slots).map(s => `<tr><td class="slot">${esc(s)}</td>${days.map(d => `<td>${L.entriesOfDay(D(), d, S.slots).filter(e => e.slot === s).map(e => `<div>${esc(L.entryLabel(e, D()))}</div>`).join('')}</td>`).join('')}</tr>`).join('')}</tbody></table>`
}

// ================================================================== Einkaufsliste

function shoppingPage() {
	const items = shopping()
	const open = items.filter(i => !i.done)
	const done = items.filter(i => i.done)
	const groups = L.groupBy(open, i => i.category || 'Sonstiges')
	const cats = Object.keys(groups).sort((a, b) => L.categoryOrder(a) - L.categoryOrder(b))
	const row = i => `<div class="kb-shop ${i.done ? 'done' : ''}">
		<button class="kb-check ${i.done ? 'on' : ''}" data-act="shop-toggle" data-id="${esc(i.id)}" title="Abhaken">${i.done ? icon('check') : ''}</button>
		<div class="kb-shop-text" data-act="shop-toggle" data-id="${esc(i.id)}">${i.amount ? `<b>${esc(i.amount)}</b>` : ''}<span>${esc(i.name)}</span>${i.fromRecipe ? `<small>für ${esc(i.fromRecipe)}</small>` : ''}</div>
		<button class="kb-x" data-act="shop-edit" data-id="${esc(i.id)}" title="Bearbeiten">${icon('edit')}</button>
		<button class="kb-x" data-act="shop-del" data-id="${esc(i.id)}" title="Entfernen">${icon('close')}</button></div>`
	return `<div class="kb-page narrow">
		<div class="kb-pagehead"><div><h1>Einkaufsliste</h1><p>${items.length ? `${open.length} offen · ${done.length} erledigt` : 'Noch leer'}</p></div>
			<div class="kb-row"><button class="kb-btn" data-act="week-missing">${icon('cal')}Aus Wochenplan</button><button class="kb-btn" data-act="copy-shop" ${open.length ? '' : 'disabled'}>${icon('copy')}Kopieren</button><button class="kb-btn" data-act="print-shop" ${open.length ? '' : 'disabled'}>${icon('print')}Drucken</button></div></div>
		${foodSearchHtml('Was brauchst du? – z. B. „Milch“, „Tomaten“')}
		${!items.length ? `<div class="kb-empty">${icon('cart', 'big')}<h2>Die Einkaufsliste ist leer</h2><p>Tippe oben ein, was du brauchst, oder hol dir mit „Aus Wochenplan“ alle Zutaten, die für die geplanten Gerichte noch fehlen.</p></div>` : ''}
		<div class="kb-shopgrid">${cats.map(c => `<div class="kb-box"><div class="kb-box-head"><h3>${L.categoryEmoji(c)} ${esc(c)}</h3><span class="kb-muted">${groups[c].length}</span></div>${groups[c].map(row).join('')}</div>`).join('')}</div>
		${done.length ? `<div class="kb-box kb-donebox"><div class="kb-box-head"><h3>${icon('check')} Erledigt (${done.length})</h3><div class="kb-row"><button class="kb-btn text" data-act="done-to-pantry">${icon('kitchen')}In den Vorrat legen</button><button class="kb-btn text bad" data-act="done-clear">Entfernen</button></div></div>${done.map(row).join('')}</div>` : ''}
	</div>`
}

function shoppingPrint() {
	const groups = L.groupBy(shopping().filter(i => !i.done), i => i.category || 'Sonstiges')
	return `<h1>Einkaufsliste</h1><div class="cols">${Object.keys(groups).sort((a, b) => L.categoryOrder(a) - L.categoryOrder(b)).map(c => `<div class="grp"><h2>${esc(c)}</h2><ul>${groups[c].map(i => `<li>☐ <span class="amt">${esc(i.amount)}</span> ${esc(i.name)}</li>`).join('')}</ul></div>`).join('')}</div>`
}

// ================================================================== Lebensmittel-Suche (Vorrat + Einkauf)

function foodSearchHtml(placeholder, extra = '') {
	return `<div class="kb-foodsearch"><div class="kb-row nowrap"><label class="kb-search">${icon('search')}<input id="kb-food" type="text" autocomplete="off" placeholder="${esc(placeholder)}"><span class="kb-spin hidden" id="kb-food-spin"></span></label>${extra}</div><div id="kb-food-res"></div></div>`
}

let foodPick = null
let foodTimer = null
let foodResults = []

function bindFoodSearch(onPick) {
	foodPick = onPick
	const inp = document.getElementById('kb-food')
	if (!inp) return
	const res = document.getElementById('kb-food-res')
	const spin = document.getElementById('kb-food-spin')
	const show = (q, off, state) => {
		if (!q) { res.innerHTML = ''; return }
		const own = { name: q, category: L.guessCategory(q), source: 'eigen' }
		const st = L.searchStaples(q, 10)
		foodResults = [own, ...st, ...off]
		const row = (f, i, sub) => `<button class="kb-sugg" data-act="food-pick" data-i="${i}">${foodThumb(f)}<span><b>${esc(f.name)}</b><small>${esc(sub)}</small></span>${icon('plus', 'add')}</button>`
		res.innerHTML = `<div class="kb-box kb-suggbox">
			${row(own, 0, `„${q}“ als eigenen Eintrag hinzufügen`)}
			${st.length ? `<div class="kb-label">GRUNDLEBENSMITTEL</div><div class="kb-suggs">${st.map((f, i) => row(f, i + 1, f.category)).join('')}</div>` : ''}
			${off.length || state ? `<div class="kb-label">MARKENPRODUKTE · OPEN FOOD FACTS${state === 'lädt' ? ' – lädt …' : ''}</div>${state && state !== 'lädt' ? `<p class="bad">${esc(state)}</p>` : ''}<div class="kb-suggs">${off.map((f, i) => row(f, i + 1 + st.length, [f.brand, f.quantity].filter(Boolean).join(' · ') || f.category)).join('')}</div>` : ''}
		</div>`
	}
	inp.addEventListener('input', () => {
		const q = inp.value.trim()
		show(q, [], '')
		clearTimeout(foodTimer)
		if (q.length < 3) return
		foodTimer = setTimeout(async () => {
			show(q, [], 'lädt'); spin.classList.remove('hidden')
			try {
				const j = await api('GET', '/api/food?q=' + encodeURIComponent(q))
				if (inp.value.trim() === q) show(q, j.results || [], '')
			} catch (e) { if (inp.value.trim() === q) show(q, [], e.message) }
			spin.classList.add('hidden')
		}, 650)
	})
	inp.addEventListener('keydown', e => { if (e.key === 'Enter' && inp.value.trim()) pickFood(0) })
}

function pickFood(i) {
	const f = foodResults[i]
	if (!f || !foodPick) return
	const inp = document.getElementById('kb-food')
	if (inp) inp.value = ''
	document.getElementById('kb-food-res').innerHTML = ''
	foodPick(f)
}

function foodThumb(f, cls = '') {
	if (f.photo) return `<span class="kb-ft ${cls}"><img src="${photoUrl(f.photo)}" alt=""></span>`
	if (f.imageUrl) return `<span class="kb-ft ${cls}">${L.foodEmoji(f.name, f.category)}<img class="over" src="${offUrl(f.imageUrl)}" alt="" data-emoji="1"></span>`
	return `<span class="kb-ft ${cls}">${L.foodEmoji(f.name, f.category)}</span>`
}

// ================================================================== Vorrat

function pantryPage() {
	const all = pantry()
	const soon = all.filter(p => { const d = L.daysLeft(p); return d !== null && d <= 7 })
	const shown = S.pantryFilter === 'bald' ? soon : S.pantryFilter ? all.filter(p => p.category === S.pantryFilter) : all
	const cats = [...new Set(all.map(p => p.category))].sort((a, b) => L.categoryOrder(a) - L.categoryOrder(b))
	const sorted = [...shown].sort((a, b) => {
		const da = L.daysLeft(a), db = L.daysLeft(b)
		const sa = da !== null && da <= 7 ? da : 1e9, sb = db !== null && db <= 7 ? db : 1e9
		return sa - sb || L.categoryOrder(a.category) - L.categoryOrder(b.category) || a.name.localeCompare(b.name, 'de')
	})
	return `<div class="kb-page">
		<div class="kb-pagehead"><div><h1>Vorratsschrank</h1><p>${all.length} Lebensmittel${soon.length ? ` · ${soon.length} laufen bald ab` : ''}</p></div></div>
		${foodSearchHtml('Lebensmittel suchen und hinzufügen – z. B. „Haferflocken“', `<button class="kb-btn" data-act="barcode">Barcode</button>`)}
		${all.length ? `<div class="kb-chips">
			<button class="kb-chip ${!S.pantryFilter ? 'on' : ''}" data-act="pfilter" data-v="">Alle</button>
			${soon.length ? `<button class="kb-chip ${S.pantryFilter === 'bald' ? 'on' : ''}" data-act="pfilter" data-v="bald">${icon('clock')}Läuft bald ab (${soon.length})</button>` : ''}
			${cats.map(c => `<button class="kb-chip ${S.pantryFilter === c ? 'on' : ''}" data-act="pfilter" data-v="${esc(c)}">${L.categoryEmoji(c)} ${esc(c)}</button>`).join('')}
		</div>` : `<div class="kb-empty">${icon('kitchen', 'big')}<h2>Der Vorratsschrank ist leer</h2><p>Tippe oben ein Lebensmittel ein – Vorschläge kommen aus der eingebauten Grundliste und aus Open Food Facts (mit Produktfoto).</p></div>`}
		<div class="kb-tiles">${sorted.map(p => {
		const d = L.daysLeft(p)
		const badge = d === null || d > 7 ? '' : `<span class="kb-mhd ${d <= 0 ? 'bad' : 'warn'}">${d < 0 ? 'abgelaufen' : d === 0 ? 'heute' : `noch ${d} Tg.`}</span>`
		return `<button class="kb-tile" data-act="pantry-edit" data-id="${esc(p.id)}">
				<div class="kb-tile-img">${p.photo ? `<img src="${photoUrl(p.photo)}" alt="" loading="lazy">` : `<span>${L.foodEmoji(p.name, p.category)}</span>`}${badge}</div>
				<div class="kb-tile-body"><small>${esc(p.category.toUpperCase())}</small><b>${esc(p.name)}</b><span>${esc([p.amount, p.brand].filter(Boolean).join(' · ')) || '&nbsp;'}</span>${d !== null && d > 7 ? `<em>MHD ${L.fmtDMY(L.parseIso(p.bestBefore))}</em>` : ''}</div>
			</button>`
	}).join('')}</div>
		<p class="kb-muted small">Produktdaten und -fotos: Open Food Facts (openfoodfacts.org), Lizenz ODbL.</p>
	</div>`
}

function openPantryDialog(item, imageUrl = null) {
	S.dialog = { kind: 'pantry', item: { ...item }, imageUrl, isNew: !pantry().some(p => p.id === item.id) }
	render()
}

// ================================================================== Einstellungen

function settingsPage() {
	const d = D()
	return `<div class="kb-page narrow">
		<div class="kb-pagehead"><div><h1>Einstellungen</h1><p>Ordner der Sync-Datei und Infos</p></div></div>
		<div class="kb-box">
			<h2>Sync-Ordner</h2>
			<p class="kb-muted">Hier liegen <code>kochbuch.json</code> und der Ordner <code>bilder</code>. Trage denselben Ordner in der Android- und PC-App ein (Einstellungen → Nextcloud → „Ordner in der Nextcloud“) – dann siehst du überall dieselben Rezepte.</p>
			<div class="kb-row nowrap"><label class="kb-field grow"><span>Ordner in deinen Dateien</span><input id="kb-folder" value="${esc(S.folder)}"></label><button class="kb-btn primary" data-act="save-folder">Übernehmen</button></div>
		</div>
		<div class="kb-box">
			<h2>Über</h2>
			<p>${L.live(d.recipes).length} Rezepte · ${L.live(d.pantry).length} Vorräte · ${L.live(d.plan).length} Planeinträge · ${L.live(d.shopping).length} auf der Einkaufsliste</p>
			<p class="kb-muted">Änderungen hier werden direkt in die Sync-Datei geschrieben; die Apps übernehmen sie beim nächsten Synchronisieren. Frühere Stände findest du in Nextcloud unter Dateien → kochbuch.json → Versionen.</p>
			<p class="kb-muted">Lebensmittel-Vorschläge: eingebaute Grundliste und Open Food Facts (openfoodfacts.org, ODbL-Lizenz).</p>
		</div>
	</div>`
}

// ================================================================== Dialoge

function dialogHtml() {
	const d = S.dialog
	let title = '', body = '', foot = ''
	if (d.kind === 'link') {
		title = 'Rezept aus Link'
		body = `<p>Link einfügen – Zutaten, Zubereitung und Foto werden automatisch übernommen.</p>
			<label class="kb-field"><span>Adresse (https://…)</span><input id="kb-link" value="${esc(d.url || '')}" ${S.importing ? 'disabled' : ''}></label>
			${S.importing ? '<div class="kb-progress"><i></i></div><p class="kb-muted">Rezept wird ausgelesen …</p>' : ''}${d.error ? `<p class="bad">${esc(d.error)}</p>` : ''}`
		foot = `<button class="kb-btn text" data-act="dlg-close">Abbrechen</button><button class="kb-btn primary" data-act="link-go" ${S.importing ? 'disabled' : ''}>Übernehmen</button>`
	} else if (d.kind === 'plan-recipe') {
		const r = L.recipe(D(), d.id)
		title = `„${esc(r?.title)}“ einplanen`
		body = `<div class="kb-week small"><button data-act="dlg-week" data-v="-1">${icon('left')}</button><span>${L.weekTitle(d.monday)}</span><button data-act="dlg-week" data-v="1">${icon('right')}</button></div>
			<div class="kb-chips">${L.weekDays(d.monday).map(x => `<button class="kb-chip ${L.iso(x) === d.day ? 'on' : ''}" data-act="dlg-day" data-v="${L.iso(x)}">${L.dayShort(x)} ${L.fmtDM(x)}</button>`).join('')}</div>
			<div class="kb-chips">${S.slots.map(s => `<button class="kb-chip ${s === d.slot ? 'on' : ''}" data-act="dlg-slot" data-v="${esc(s)}">${esc(s)}</button>`).join('')}</div>`
		foot = `<button class="kb-btn text" data-act="dlg-close">Abbrechen</button><button class="kb-btn primary" data-act="plan-recipe-go">Einplanen</button>`
	} else if (d.kind === 'plan-add') {
		const day = L.parseIso(d.day)
		title = `${L.dayName(day)}, ${L.fmtDM(day)}`
		body = `<div class="kb-chips">${S.slots.map(s => `<button class="kb-chip ${s === d.slot ? 'on' : ''}" data-act="dlg-slot" data-v="${esc(s)}">${esc(s)}</button>`).join('')}</div>
			<label class="kb-search">${icon('search')}<input id="kb-plan-q" placeholder="Rezept suchen oder freier Text" value="${esc(d.q || '')}" autocomplete="off"></label>
			<div id="kb-plan-res" class="kb-planlist">${planAddList()}</div>`
		foot = `<button class="kb-btn text" data-act="dlg-close">Schließen</button>`
		d.after = () => {
			const q = document.getElementById('kb-plan-q')
			q.focus(); q.setSelectionRange(q.value.length, q.value.length)
			q.addEventListener('input', () => { d.q = q.value; document.getElementById('kb-plan-res').innerHTML = planAddList() })
		}
	} else if (d.kind === 'pantry') {
		const it = d.item
		title = d.isNew ? 'In den Vorrat' : 'Vorrat bearbeiten'
		body = `<div class="kb-row nowrap kb-pantryhead">${foodThumb({ ...it, imageUrl: it.photo ? null : d.imageUrl }, 'big')}
				<div class="kb-col"><label class="kb-btn text">${icon('photo')}Bild wählen<input type="file" accept="image/*" hidden id="kb-pphoto"></label>
				${it.photo || d.imageUrl ? `<button class="kb-btn text" data-act="pphoto-clear">Symbol statt Foto</button>` : ''}</div></div>
			<label class="kb-field"><span>Name</span><input id="kb-p-name" value="${esc(it.name)}"></label>
			${it.brand || it.barcode ? `<p class="kb-muted small">${esc([it.brand, it.barcode && 'EAN ' + it.barcode].filter(Boolean).join(' · '))}</p>` : ''}
			<label class="kb-field"><span>Kategorie</span><select id="kb-p-cat">${L.CATEGORIES.map(c => `<option ${c === it.category ? 'selected' : ''}>${esc(c)}</option>`).join('')}</select></label>
			<label class="kb-field"><span>Menge</span><input id="kb-p-amount" placeholder="z. B. 500 g, 2 Stück, 1 Packung" value="${esc(it.amount)}"></label>
			<label class="kb-field"><span>Mindesthaltbar bis</span><input id="kb-p-mhd" type="date" value="${esc(it.bestBefore)}"></label>
			<div class="kb-chips">${[['+3 Tage', 3], ['+1 Woche', 7], ['+1 Monat', 30], ['+6 Monate', 182], ['+1 Jahr', 365]].map(([l, n]) => `<button class="kb-chip" data-act="mhd" data-v="${n}">${l}</button>`).join('')}</div>
			<label class="kb-field"><span>Notiz (z. B. Lagerort)</span><input id="kb-p-note" value="${esc(it.note)}"></label>`
		foot = `${d.isNew ? '' : `<button class="kb-btn text" data-act="pantry-empty">Leer → einkaufen</button><button class="kb-btn text bad" data-act="pantry-del">Aufgebraucht</button>`}<span class="grow"></span><button class="kb-btn text" data-act="dlg-close">Abbrechen</button><button class="kb-btn primary" data-act="pantry-save">Speichern</button>`
		d.after = () => {
			document.getElementById('kb-pphoto')?.addEventListener('change', async e => {
				readPantry()
				const ids = await uploadFiles([...e.target.files])
				if (ids[0]) { d.item.photo = ids[0]; d.imageUrl = null; render() }
			})
		}
	} else if (d.kind === 'shop-edit') {
		title = 'Eintrag bearbeiten'
		body = `<label class="kb-field"><span>Menge</span><input id="kb-s-amount" value="${esc(d.item.amount)}"></label><label class="kb-field"><span>Artikel</span><input id="kb-s-name" value="${esc(d.item.name)}"></label>`
		foot = `<button class="kb-btn text" data-act="dlg-close">Abbrechen</button><button class="kb-btn primary" data-act="shop-save">Speichern</button>`
	} else if (d.kind === 'barcode') {
		title = 'Barcode (EAN)'
		body = `<p>Ziffern unter dem Strichcode eintippen – ein USB-Barcodescanner funktioniert hier auch.</p><label class="kb-field"><span>EAN</span><input id="kb-ean" inputmode="numeric"></label>${d.error ? `<p class="bad">${esc(d.error)}</p>` : ''}`
		foot = `<button class="kb-btn text" data-act="dlg-close">Abbrechen</button><button class="kb-btn primary" data-act="barcode-go">Suchen</button>`
		d.after = () => {
			const i = document.getElementById('kb-ean'); i.focus()
			i.addEventListener('keydown', e => { if (e.key === 'Enter') actions['barcode-go']() })
		}
	} else if (d.kind === 'confirm') {
		title = d.title; body = `<p>${esc(d.text)}</p>`
		foot = `<button class="kb-btn text" data-act="dlg-close">Abbrechen</button><button class="kb-btn primary bad" data-act="confirm-go">${esc(d.ok || 'Löschen')}</button>`
	}
	return `<div class="kb-overlay" data-act="dlg-backdrop"><div class="kb-dialog" role="dialog" aria-modal="true"><h2>${title}</h2><div class="kb-dlg-body">${body}</div><div class="kb-dlg-foot">${foot}</div></div></div>`
}

function planAddList() {
	const d = S.dialog
	const q = (d.q || '').trim().toLowerCase()
	const list = recipes().filter(r => !q || r.title.toLowerCase().includes(q) || (r.tags || []).some(t => t.toLowerCase().includes(q)))
		.sort((a, b) => (b.favorite - a.favorite) || a.title.localeCompare(b.title, 'de'))
	return (q ? `<button class="kb-sugg" data-act="plan-add-text">${icon('note')}<span><b>„${esc(d.q.trim())}“ als Notiz eintragen</b></span></button>` : '')
		+ list.map(r => `<button class="kb-sugg" data-act="plan-add-recipe" data-id="${esc(r.id)}">${r.photos?.length ? `<span class="kb-ft"><img src="${photoUrl(r.photos[0])}" alt=""></span>` : `<span class="kb-ft">${icon('dish')}</span>`}<span><b>${esc(r.title)}</b>${r.timeMinutes ? `<small>${r.timeMinutes} min</small>` : ''}</span>${r.favorite ? icon('star', 'gold') : ''}</button>`).join('')
		+ (!list.length && !q ? '<p class="kb-muted">Noch keine Rezepte – du kannst aber freien Text eintragen.</p>' : '')
}

function readPantry() {
	const d = S.dialog
	const v = id => document.getElementById(id)?.value ?? ''
	Object.assign(d.item, { name: v('kb-p-name'), category: v('kb-p-cat'), amount: v('kb-p-amount'), bestBefore: v('kb-p-mhd'), note: v('kb-p-note') })
}

// ================================================================== Aktionen

const actions = {
	'fav': el => { const r = L.recipe(D(), el.dataset.id); if (r) { S.keepScroll = true; upsert('recipes', { id: r.id, favorite: !r.favorite }) } },
	'fav-filter': () => { S.onlyFav = !S.onlyFav; S.keepScroll = true; render() },
	'tag': el => { S.tag = S.tag === el.dataset.v ? null : el.dataset.v; S.keepScroll = true; render() },
	'new-recipe': () => { S.edit = null; go('#/bearbeiten/neu') },
	'link-dialog': () => { S.dialog = { kind: 'link', url: '' }; render(); setTimeout(() => {
		const i = document.getElementById('kb-link'); i?.focus()
		i?.addEventListener('input', () => { S.dialog.url = i.value; if (linkIn(i.value)) startImport(linkIn(i.value)) })
	}) },
	'link-go': () => { const u = document.getElementById('kb-link')?.value || ''; if (u.trim()) startImport(linkIn(u) || u.trim()) },
	'photo-recipe': () => document.getElementById('kb-photo-recipe')?.click(),
	'open': el => go(el.dataset.h),

	// Detail
	'plan-recipe': el => { S.dialog = { kind: 'plan-recipe', id: el.dataset.id, monday: L.mondayOf(L.today()), day: L.iso(L.today()), slot: S.slots.includes('Abend') ? 'Abend' : S.slots.at(-1) }; render() },
	'dlg-week': el => { const d = S.dialog; d.monday = L.addDays(d.monday, 7 * Number(el.dataset.v)); render() },
	'dlg-day': el => { S.dialog.day = el.dataset.v; render() },
	'dlg-slot': el => { S.dialog.slot = el.dataset.v; const q = document.getElementById('kb-plan-q'); if (q) S.dialog.q = q.value; render() },
	'plan-recipe-go': () => {
		const d = S.dialog; S.dialog = null
		upsert('plan', { id: L.uuid(), date: d.day, slot: d.slot, recipeId: d.id, text: '' }, `Eingeplant: ${L.dayName(L.parseIso(d.day))}, ${L.fmtDM(L.parseIso(d.day))} · ${d.slot}`)
	},
	'missing': el => {
		const r = L.recipe(D(), el.dataset.id)
		const add = L.missingForRecipe(r, D())
		if (!add.length) toast('Alles da – nichts fehlt (oder steht schon auf der Liste)')
		else ops(add.map(item => ({ op: 'upsert', coll: 'shopping', item })), `${add.length} Zutaten auf die Einkaufsliste gesetzt`)
	},
	'copy-recipe': el => copy(L.recipeAsText(L.recipe(D(), el.dataset.id)), 'Rezept'),
	'print-recipe': el => printHtml(recipePrint(L.recipe(D(), el.dataset.id))),
	'delete-recipe': el => {
		const r = L.recipe(D(), el.dataset.id)
		S.dialog = { kind: 'confirm', title: 'Rezept löschen?', text: `„${r.title}“ wird auf allen Geräten gelöscht.`, go: () => { go('#/'); del('recipes', r.id, 'Rezept gelöscht') } }
		render()
	},

	// Bearbeiten
	'edit-cancel': () => { const e = S.edit; S.edit = null; go(e && !e.isNew ? `#/rezept/${e.recipe.id}` : '#/') },
	'edit-save': () => {
		readForm()
		const r = S.edit.recipe
		if (!r.title.trim()) r.title = `Rezept vom ${L.fmtDMY(L.today())}`
		const item = { ...r, timeMinutes: r.timeMinutes || null }
		S.edit = null
		go(`#/rezept/${r.id}`)
		upsert('recipes', item, 'Gespeichert')
	},
	'photo-remove': el => { readForm(); S.edit.recipe.photos.splice(Number(el.dataset.i), 1); document.getElementById('kb-photos').innerHTML = editPhotos(); bindEditPhotos() },
	'photo-cover': el => { readForm(); const p = S.edit.recipe.photos; p.unshift(...p.splice(Number(el.dataset.i), 1)); document.getElementById('kb-photos').innerHTML = editPhotos(); bindEditPhotos() },

	// Plan
	'week': el => { const v = Number(el.dataset.v); S.monday = v === 0 ? L.mondayOf(L.today()) : L.addDays(S.monday, 7 * v); render() },
	'plan-add': el => { S.dialog = { kind: 'plan-add', day: el.dataset.d, slot: S.slots.includes('Abend') ? 'Abend' : S.slots.at(-1), q: '' }; render() },
	'plan-add-recipe': el => { const d = S.dialog; S.dialog = null; S.keepScroll = true; upsert('plan', { id: L.uuid(), date: d.day, slot: d.slot, recipeId: el.dataset.id, text: '' }) },
	'plan-add-text': () => { const d = S.dialog; S.dialog = null; S.keepScroll = true; upsert('plan', { id: L.uuid(), date: d.day, slot: d.slot, text: d.q.trim() }) },
	'plan-del': (el, e) => { e.stopPropagation(); S.keepScroll = true; del('plan', el.dataset.id) },
	'copy-plan': () => copy(L.planAsText(D(), S.monday, S.slots), 'Wochenplan'),
	'print-plan': () => printHtml(planPrint(), true),
	'week-missing': () => {
		const add = L.missingForWeek(D(), route()[0] === 'plan' ? S.monday : L.mondayOf(L.today()))
		if (!add.length) toast('Für diese Woche fehlt nichts – alles im Vorrat oder schon auf der Liste')
		else ops(add.map(item => ({ op: 'upsert', coll: 'shopping', item })), `${add.length} Zutaten auf die Einkaufsliste gesetzt`)
	},

	// Einkauf
	'food-pick': el => pickFood(Number(el.dataset.i)),
	'shop-toggle': el => { const i = shopping().find(s => s.id === el.dataset.id); if (i) { S.keepScroll = true; upsert('shopping', { id: i.id, done: !i.done }) } },
	'shop-del': el => { S.keepScroll = true; del('shopping', el.dataset.id) },
	'shop-edit': el => { S.dialog = { kind: 'shop-edit', item: { ...shopping().find(s => s.id === el.dataset.id) } }; render() },
	'shop-save': () => {
		const d = S.dialog; S.dialog = null; S.keepScroll = true
		upsert('shopping', { id: d.item.id, amount: document.getElementById('kb-s-amount').value.trim(), name: document.getElementById('kb-s-name').value.trim() })
	},
	'copy-shop': () => copy(L.shoppingAsText(shopping()), 'Einkaufsliste'),
	'print-shop': () => printHtml(shoppingPrint()),
	'done-to-pantry': () => {
		const done = shopping().filter(s => s.done)
		ops([...done.map(s => ({ op: 'upsert', coll: 'pantry', item: { id: L.uuid(), name: s.name, category: s.category || 'Sonstiges', amount: s.amount || '', bestBefore: '', barcode: '', brand: '', note: '', photo: '' } })),
			...done.map(s => ({ op: 'delete', coll: 'shopping', id: s.id }))], `${done.length} Einkäufe in den Vorrat gelegt`)
	},
	'done-clear': () => {
		const done = shopping().filter(s => s.done)
		S.dialog = { kind: 'confirm', title: 'Erledigte entfernen?', text: `${done.length} abgehakte Einträge werden von der Liste genommen (nicht in den Vorrat).`, ok: 'Entfernen', go: () => ops(done.map(s => ({ op: 'delete', coll: 'shopping', id: s.id }))) }
		render()
	},

	// Vorrat
	'pfilter': el => { S.pantryFilter = el.dataset.v || null; render() },
	'pantry-edit': el => openPantryDialog(pantry().find(p => p.id === el.dataset.id)),
	'pphoto-clear': () => { readPantry(); S.dialog.item.photo = ''; S.dialog.imageUrl = null; render() },
	'mhd': el => { readPantry(); S.dialog.item.bestBefore = L.iso(L.addDays(L.today(), Number(el.dataset.v))); render() },
	'pantry-save': async () => {
		readPantry()
		const d = S.dialog
		if (!d.item.name.trim()) { toast('Bitte einen Namen eingeben', true); return }
		if (d.imageUrl && !d.item.photo) {
			try { d.item.photo = (await api('POST', '/api/photo', { url: d.imageUrl, max: 800 })).id } catch { /* ohne Foto weiter */ }
		}
		S.dialog = null; S.keepScroll = true
		upsert('pantry', { ...d.item, name: d.item.name.trim() }, d.isNew ? `„${d.item.name.trim()}“ im Vorrat` : 'Gespeichert')
	},
	'pantry-del': () => { const id = S.dialog.item.id; S.dialog = null; S.keepScroll = true; del('pantry', id) },
	'pantry-empty': () => {
		const it = S.dialog.item; S.dialog = null; S.keepScroll = true
		ops([{ op: 'upsert', coll: 'shopping', item: { id: L.uuid(), name: it.name, amount: '', category: it.category, done: false, fromRecipe: '' } }, { op: 'delete', coll: 'pantry', id: it.id }],
			`„${it.name}“ aufgebraucht und auf die Einkaufsliste gesetzt`)
	},
	'barcode': () => { S.dialog = { kind: 'barcode' }; render() },
	'barcode-go': async () => {
		const code = (document.getElementById('kb-ean')?.value || '').replace(/\D/g, '')
		if (code.length < 8) return
		try {
			const j = await api('GET', '/api/barcode/' + code)
			const f = j.result
			if (!f) { S.dialog.error = `Barcode ${code} nicht in Open Food Facts – bitte Namen eintippen`; render(); return }
			openPantryDialog({ id: L.uuid(), name: f.name, category: f.category, brand: f.brand || '', amount: f.quantity || '', barcode: code, bestBefore: '', note: '', photo: '' }, f.imageUrl || null)
		} catch (e) { S.dialog.error = e.message; render() }
	},

	// Einstellungen
	'save-folder': async () => {
		const folder = document.getElementById('kb-folder').value.trim()
		try { const j = await api('POST', '/api/settings', { folder }); S.folder = j.folder; S.data = j.data; toast('Ordner übernommen: ' + j.folder) }
		catch (e) { toast(e.message, true) }
		render()
	},

	// Dialog
	'dlg-close': () => { S.dialog = null; render() },
	'dlg-backdrop': (el, e) => { if (e.target === el && !S.importing) { S.dialog = null; render() } },
	'confirm-go': () => { const g = S.dialog.go; S.dialog = null; g() },
}

root.addEventListener('submit', e => e.preventDefault())

root.addEventListener('click', e => {
	const el = e.target.closest('[data-act]')
	if (!el || !root.contains(el)) return
	const a = actions[el.dataset.act]
	if (!a) return
	if (el.tagName === 'BUTTON' || el.dataset.act === 'fav') e.preventDefault()
	if (el.dataset.act === 'fav') e.stopPropagation()
	a(el, e)
})

// Produktbild nicht ladbar → Symbol zeigen (kein Inline-onerror wegen CSP)
root.addEventListener('error', e => {
	const img = e.target
	if (img.tagName === 'IMG' && img.dataset.emoji) img.remove()
}, true)

document.addEventListener('keydown', e => { if (e.key === 'Escape' && S.dialog && !S.importing) { S.dialog = null; render() } })

window.addEventListener('hashchange', () => {
	S.dialog = null
	const [page] = route()
	if (page !== 'bearbeiten') S.edit = null
	render()
	root.querySelector('.kb-scroll')?.scrollTo(0, 0)
	if (page === 'bearbeiten') bindEditPhotos()
})

// Beim Zurückkehren in den Tab neu laden (Änderungen der Apps sehen)
document.addEventListener('visibilitychange', () => { if (!document.hidden && S.loaded && !S.dialog && route()[0] !== 'bearbeiten') load() })

load().then(() => { if (route()[0] === 'bearbeiten') bindEditPhotos() })
