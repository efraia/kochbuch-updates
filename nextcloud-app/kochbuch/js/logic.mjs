// Fachlogik – entspricht plan/PlanExport.kt, plan/Shopping.kt, food/FoodDb.kt der App.
import { CATEGORIES, STAPLES, EMOJI_RULES, CATEGORY_EMOJI } from './fooddata.mjs'

export { CATEGORIES }

export const uuid = () => (crypto.randomUUID ? crypto.randomUUID()
	: 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
		const r = Math.random() * 16 | 0
		return (c === 'x' ? r : (r & 0x3 | 0x8)).toString(16)
	}))

const norm = s => s.toLowerCase().replace(/ä/g, 'a').replace(/ö/g, 'o').replace(/ü/g, 'u').replace(/ß/g, 'ss')

// ------------------------------------------------------------------ Lebensmittel

export function foodEmoji(name, category) {
	const n = ' ' + name.toLowerCase() + ' '
	for (const [k, e] of EMOJI_RULES) if (n.includes(k)) return e
	return CATEGORY_EMOJI[category] || '🛒'
}
export const categoryEmoji = c => CATEGORY_EMOJI[c] || '🛒'
export const categoryOrder = c => { const i = CATEGORIES.indexOf(c); return i < 0 ? 99 : i }

export function searchStaples(q, limit = 12) {
	const n = norm(q.trim())
	if (!n) return []
	return STAPLES.map(f => {
		const name = norm(f.name)
		let score = -1
		if (name === n) score = 0
		else if (name.startsWith(n)) score = 1
		else if (name.split(/[ \-(]/).some(w => w.startsWith(n))) score = 2
		else if (name.includes(n)) score = 3
		return [score, f]
	}).filter(([s]) => s >= 0).sort((a, b) => a[0] - b[0] || a[1].name.length - b[1].name.length)
		.slice(0, limit).map(([, f]) => f)
}

export function guessCategory(name) {
	const n = norm(name)
	const exact = STAPLES.find(f => norm(f.name) === n)
	if (exact) return exact.category
	return STAPLES.find(f => f.name.length >= 4 && n.includes(norm(f.name)))?.category || 'Sonstiges'
}

// ------------------------------------------------------------------ Zutaten

const UNITS = ['g', 'kg', 'mg', 'ml', 'l', 'cl', 'dl', 'el', 'tl', 'msp', 'prise', 'prisen', 'pck', 'päckchen', 'packung',
	'dose', 'dosen', 'glas', 'gläser', 'becher', 'bund', 'stück', 'stk', 'scheibe', 'scheiben', 'zehe', 'zehen', 'tasse',
	'tassen', 'handvoll', 'etwas', 'n.b', 'nach', 'belieben', 'große', 'großer', 'großes', 'kleine', 'kleiner', 'kleines',
	'mittelgroße', 'mittelgroßer', 'frische', 'frischer', 'frisches', 'getrocknete', 'gehackte']

export function ingredientCore(line) {
	let s = line.toLowerCase().split(',')[0].split('(')[0].trim()
	s = s.replace(/^[\d.,/½¼¾⅓⅔\-–\s]+/, '')
	let words = s.split(/\s+/).filter(Boolean)
	while (words.length > 1 && UNITS.includes(words[0].replace(/\.$/, ''))) words = words.slice(1)
	return words.join(' ').trim()
}

const STOP = new Set(['und', 'oder', 'mit', 'von', 'fur', 'zum', 'zur', 'der', 'die', 'das', 'type', 'dose', 'glas'])
const words = s => norm(s).split(/[^a-z0-9]+/).filter(w => w.length >= 3 && !STOP.has(w) && /[a-z]/.test(w))

/** Steht die Zutat im Vorrat? „Mehl“ passt zu „Weizenmehl“, aber „Kokosmilch“ nicht zu „Milch“. */
export function inPantry(line, pantry) {
	const core = words(ingredientCore(line))
	if (!core.length) return null
	return pantry.find(p => {
		const pw = words(p.name)
		return core.some(c => pw.some(w => c === w
			|| ((c.startsWith(w) || w.startsWith(c)) && Math.abs(c.length - w.length) <= 2 && Math.min(c.length, w.length) >= 4)
			|| (c.length >= 4 && w.endsWith(c))))
	}) || null
}

const UNIT_RE = '(g|kg|mg|ml|l|cl|dl|el|tl|msp\\.?|prisen?|pck\\.?|päckchen|packung(en)?|dosen?|glas|gläser|becher|bund|stück|stk\\.?|scheiben?|zehen?|tassen?|handvoll|kopf|köpfe|stangen?|zweige?|blatt|blätter)'
const AMOUNT_RE = new RegExp(`^\\s*((?:\\d+[.,/]?\\d*|[½¼¾⅓⅔])(?:\\s*[-–]\\s*\\d+[.,]?\\d*)?\\s*(?:${UNIT_RE}(?![\\p{L}])\\.?)?)\\s*(.*)$`, 'iu')

export function splitAmount(line) {
	const m = AMOUNT_RE.exec(line.trim())
	if (!m) return ['', line.trim()]
	const rest = m[m.length - 1].trim()
	return rest ? [m[1].trim(), rest] : ['', line.trim()]
}

export const isHeader = l => { const t = l.trim(); return t.startsWith('—') || (t.endsWith(':') && t.length < 40) }

export function missingForRecipe(r, data, already = []) {
	const pantry = live(data.pantry)
	const onList = new Set([...live(data.shopping).filter(s => !s.done), ...already].map(s => ingredientCore(s.name).toLowerCase()))
	const out = []
	for (const line of r.ingredients || []) {
		if (!line.trim() || isHeader(line) || inPantry(line, pantry)) continue
		const [amount, name] = splitAmount(line)
		const key = ingredientCore(name).toLowerCase()
		if (!key || onList.has(key)) continue
		onList.add(key)
		out.push({ id: uuid(), name, amount, category: guessCategory(ingredientCore(line)), done: false, fromRecipe: r.title })
	}
	return out
}

export function missingForWeek(data, monday) {
	const days = new Set(weekDays(monday).map(iso))
	const seen = new Set()
	const out = []
	for (const e of live(data.plan).filter(e => days.has(e.date)).sort((a, b) => a.date.localeCompare(b.date))) {
		const r = recipe(data, e.recipeId)
		if (!r || seen.has(r.id)) continue
		seen.add(r.id)
		out.push(...missingForRecipe(r, data, out))
	}
	return out
}

// ------------------------------------------------------------------ Daten

export const live = list => (list || []).filter(x => !x.deleted)
export const recipe = (data, id) => id ? live(data.recipes).find(r => r.id === id) || null : null

/** Zubereitungstext → Schritte (Abschnittsüberschriften beginnen mit „—“). */
export function stepList(steps) {
	const parts = /\n\s*\n/.test(steps) ? steps.split(/\n\s*\n/) : steps.split('\n')
	return parts.map(s => s.trim().replace(/^\d+[.)]\s*/, '')).filter(Boolean)
}

// ------------------------------------------------------------------ Datum

const DAYS = ['Sonntag', 'Montag', 'Dienstag', 'Mittwoch', 'Donnerstag', 'Freitag', 'Samstag']
export const iso = d => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
export const parseIso = s => { const [y, m, d] = s.split('-').map(Number); return new Date(y, m - 1, d) }
export const today = () => { const d = new Date(); return new Date(d.getFullYear(), d.getMonth(), d.getDate()) }
export const addDays = (d, n) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + n)
export const mondayOf = d => addDays(d, -((d.getDay() + 6) % 7))
export const weekDays = monday => [0, 1, 2, 3, 4, 5, 6].map(i => addDays(monday, i))
export const dayName = d => DAYS[d.getDay()]
export const dayShort = d => DAYS[d.getDay()].slice(0, 2)
export const fmtDM = d => `${d.getDate()}.${d.getMonth() + 1}.`
export const fmtDMY = d => `${d.getDate()}.${d.getMonth() + 1}.${d.getFullYear()}`
export function isoWeek(d) {
	const t = new Date(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()))
	const day = t.getUTCDay() || 7
	t.setUTCDate(t.getUTCDate() + 4 - day)
	const y = new Date(Date.UTC(t.getUTCFullYear(), 0, 1))
	return Math.ceil(((t - y) / 86400000 + 1) / 7)
}
export const weekTitle = m => `KW ${isoWeek(m)} · ${fmtDM(m)} – ${fmtDMY(addDays(m, 6))}`
export const daysLeft = p => p.bestBefore ? Math.round((parseIso(p.bestBefore) - today()) / 86400000) : null

export function entriesOfDay(data, day, slots) {
	const d = iso(day)
	const idx = s => { const i = slots.indexOf(s); return i < 0 ? 99 : i }
	return live(data.plan).filter(e => e.date === d).sort((a, b) => idx(a.slot) - idx(b.slot) || a.updatedAt - b.updatedAt)
}
export const entryLabel = (e, data) => recipe(data, e.recipeId)?.title || e.text || '?'

// ------------------------------------------------------------------ Texte

export function planAsText(data, monday, slots) {
	let s = `Wochenplan ${weekTitle(monday)}\n\n`
	for (const d of weekDays(monday)) {
		const es = entriesOfDay(data, d, slots)
		s += `${dayName(d)}, ${fmtDM(d)}\n` + (es.length ? es.map(e => `  ${e.slot}: ${entryLabel(e, data)}`).join('\n') : '  –') + '\n'
	}
	return s.trim()
}

export function shoppingAsText(items) {
	const open = items.filter(i => !i.done)
	const groups = groupBy(open, i => i.category)
	let s = 'Einkaufsliste\n'
	for (const cat of Object.keys(groups).sort((a, b) => categoryOrder(a) - categoryOrder(b))) {
		s += `\n${cat}\n` + groups[cat].map(i => '☐ ' + [i.amount, i.name].filter(Boolean).join(' ')).join('\n') + '\n'
	}
	return s.trim()
}

export function recipeAsText(r) {
	const meta = [r.servings && `Portionen: ${r.servings}`, r.timeMinutes && `Zeit: ${r.timeMinutes} min`].filter(Boolean).join(' · ')
	return [r.title, meta, r.ingredients?.length ? 'Zutaten:\n' + r.ingredients.map(i => '- ' + i).join('\n') : '',
		r.steps ? 'Zubereitung:\n' + r.steps : '', r.notes, r.sourceUrl ? 'Quelle: ' + r.sourceUrl : ''].filter(Boolean).join('\n\n')
}

export function groupBy(list, key) {
	const g = {}
	for (const x of list) (g[key(x)] ||= []).push(x)
	return g
}
