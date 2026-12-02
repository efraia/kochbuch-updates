<?php
declare(strict_types=1);

namespace OCA\Kochbuch\Service;

use OCP\Http\Client\IClientService;

/**
 * Rezept aus einer Webseite: schema.org/Recipe (JSON-LD) → Microdata → Rezept-Plugins →
 * „recipe-step“-Blöcke → Überschrift „Zutaten“/„Zubereitung“ → Beschreibungstext.
 * Entspricht importer/LinkImport.kt + HtmlFallback.kt der App.
 */
class ImportService {
    public const UA = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36';

    public function __construct(private IClientService $clients) {
    }

    /** @return array{0: string, 1: string} HTML + endgültige URL */
    public function fetch(string $url): array {
        $res = $this->clients->newClient()->get($url, [
            'headers' => [
                'User-Agent' => self::UA,
                'Accept' => 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
                'Accept-Language' => 'de-DE,de;q=0.9,en;q=0.7',
            ],
            'timeout' => 25,
            'nextcloud' => ['allow_local_address' => false],
        ]);
        $body = (string)$res->getBody();
        $ct = (string)$res->getHeader('Content-Type');
        if (preg_match('/charset=([\w-]+)/i', $ct, $m) && strtolower($m[1]) !== 'utf-8') {
            $body = mb_convert_encoding($body, 'UTF-8', $m[1]);
        } elseif (!mb_check_encoding($body, 'UTF-8')) {
            $body = mb_convert_encoding($body, 'UTF-8', 'ISO-8859-1');
        }
        return [$body, $url];
    }

    public function fetchBytes(string $url): string {
        return (string)$this->clients->newClient()->get($url, [
            'headers' => ['User-Agent' => self::UA], 'timeout' => 25,
        ])->getBody();
    }

    /**
     * @return array{recipe: array, image: ?string, structured: bool}
     */
    public static function parse(string $html, string $url): array {
        $fb = null;
        $fallback = function () use (&$fb, $html, $url) {
            return $fb ??= self::fallback($html, $url);
        };
        $ld = self::findRecipeJson($html);
        if ($ld !== null) {
            [$node, $ids] = $ld;
            $r = self::fromJsonLd($node, $url, $ids);
            if ($r['image'] === null) {
                $r['image'] = $fallback()['image'];
            }
            if (!$r['recipe']['ingredients'] && $fallback()['ingredients']) {
                $r['recipe']['ingredients'] = $fallback()['ingredients'];
            }
            if ($r['recipe']['steps'] === '' && $fallback()['steps']) {
                $r['recipe']['steps'] = self::numbered($fallback()['steps']);
            }
            return $r;
        }
        $f = $fallback();
        $ing = $f['ingredients'];
        $steps = $f['steps'];
        $notes = $f['description'] ?? '';
        if (!$ing && !empty($f['description'])) {
            [$i, $s] = self::splitText($f['description']);
            if (count($i) >= 2) {
                $ing = $i;
                if (!$steps) {
                    $steps = $s;
                }
                $notes = '';
            }
        }
        return [
            'recipe' => [
                'title' => $f['title'] ?? $url, 'sourceUrl' => $url, 'notes' => $notes,
                'ingredients' => $ing, 'steps' => self::numbered($steps), 'tags' => [], 'servings' => '',
            ],
            'image' => $f['image'], 'structured' => (bool)$ing,
        ];
    }

    // ------------------------------------------------------------------ Text

    public static function clean(string $s): string {
        $s = preg_replace('/<br\s*\/?>/i', "\n", $s);
        $s = strip_tags($s);
        $s = html_entity_decode(html_entity_decode($s, ENT_QUOTES | ENT_HTML5, 'UTF-8'), ENT_QUOTES | ENT_HTML5, 'UTF-8');
        $s = preg_replace('/[ \t\x{00A0}]+/u', ' ', $s);
        $s = preg_replace('/ *\n */', "\n", $s);
        return trim($s);
    }

    private static function numbered(array $steps): string {
        $out = [];
        $n = 0;
        foreach ($steps as $s) {
            if (str_starts_with($s, '—')) {
                $n = 0;
                $out[] = $s;
                continue;
            }
            $n++;
            $out[] = preg_match('/^\d+[.)]\s/', $s) ? $s : "$n. $s";
        }
        return implode("\n\n", $out);
    }

    public static function isoMinutes(?string $s): ?int {
        if ($s === null || trim($s) === '') {
            return null;
        }
        if (!preg_match('/P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?/', trim($s), $m)) {
            return null;
        }
        $t = ((int)($m[1] ?? 0)) * 1440 + ((int)($m[2] ?? 0)) * 60 + ((int)($m[3] ?? 0));
        return $t > 0 ? $t : null;
    }

    // ------------------------------------------------------------------ JSON-LD

    private static function isRecipe($o): bool {
        $t = $o['@type'] ?? null;
        if (is_string($t)) {
            return strcasecmp($t, 'Recipe') === 0;
        }
        if (is_array($t)) {
            foreach ($t as $x) {
                if (is_string($x) && strcasecmp($x, 'Recipe') === 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static function findRecipe($el): ?array {
        if (!is_array($el)) {
            return null;
        }
        if (array_is_list($el)) {
            foreach ($el as $x) {
                if (($r = self::findRecipe($x)) !== null) {
                    return $r;
                }
            }
            return null;
        }
        if (self::isRecipe($el)) {
            return $el;
        }
        return self::findRecipe($el['@graph'] ?? null) ?? self::findRecipe($el['mainEntity'] ?? null);
    }

    private static function collectIds($el, array &$out): void {
        if (!is_array($el)) {
            return;
        }
        if (!array_is_list($el) && is_string($el['@id'] ?? null) && count($el) > 1) {
            $out[$el['@id']] = $el;
        }
        foreach ($el as $v) {
            self::collectIds($v, $out);
        }
    }

    /** @return array{0: array, 1: array}|null */
    public static function findRecipeJson(string $html): ?array {
        preg_match_all('/<script[^>]*type=["\']?application\/ld\+json["\']?[^>]*>(.*?)<\/script>/is', $html, $m);
        foreach ($m[1] as $block) {
            $j = json_decode(trim($block), true);
            if ($j === null) {
                $j = json_decode(preg_replace('/[\x00-\x1F]/', ' ', trim($block)), true);
            }
            if (($r = self::findRecipe($j)) !== null) {
                $ids = [];
                self::collectIds($j, $ids);
                return [$r, $ids];
            }
        }
        return null;
    }

    private static function str($v): ?string {
        if ($v === null) {
            return null;
        }
        if (is_string($v) || is_numeric($v)) {
            return (string)$v;
        }
        if (is_array($v)) {
            if (array_is_list($v)) {
                return $v ? self::str($v[0]) : null;
            }
            return self::str($v['name'] ?? $v['text'] ?? $v['@value'] ?? null);
        }
        return null;
    }

    private static function strings($v): array {
        if ($v === null) {
            return [];
        }
        if (is_string($v)) {
            return array_values(array_filter(array_map('trim', explode(',', $v))));
        }
        if (is_array($v) && array_is_list($v)) {
            return array_values(array_filter(array_map(fn ($x) => trim((string)self::str($x)), $v)));
        }
        $s = self::str($v);
        return $s ? [$s] : [];
    }

    private static function instructions($v): array {
        if ($v === null) {
            return [];
        }
        if (is_string($v)) {
            return array_values(array_filter(array_map('trim', preg_split('/\n+/', self::clean($v)))));
        }
        if (is_array($v) && array_is_list($v)) {
            $out = [];
            foreach ($v as $x) {
                $out = array_merge($out, self::instructions($x));
            }
            return $out;
        }
        if (is_array($v)) {
            $type = self::str($v['@type'] ?? '') ?? '';
            if (strcasecmp($type, 'HowToSection') === 0) {
                $name = isset($v['name']) ? self::clean((string)self::str($v['name'])) : '';
                return array_merge($name !== '' ? ["— $name —"] : [], self::instructions($v['itemListElement'] ?? null));
            }
            $t = self::clean((string)self::str($v['text'] ?? $v['name'] ?? ''));
            return $t !== '' ? [$t] : [];
        }
        return [];
    }

    private static function images($v, array $ids): array {
        if ($v === null) {
            return [];
        }
        if (is_string($v)) {
            return [$v];
        }
        if (is_array($v) && array_is_list($v)) {
            $out = [];
            foreach ($v as $x) {
                $out = array_merge($out, self::images($x, $ids));
            }
            return $out;
        }
        if (is_array($v)) {
            $o = $v;
            if (!isset($v['url']) && !isset($v['contentUrl']) && is_string($v['@id'] ?? null) && isset($ids[$v['@id']])) {
                $o = $ids[$v['@id']];
            }
            $u = self::str($o['url'] ?? $o['contentUrl'] ?? null);
            return $u ? [$u] : [];
        }
        return [];
    }

    private static function fromJsonLd(array $o, string $url, array $ids): array {
        $steps = self::instructions($o['recipeInstructions'] ?? null);
        $heads = array_filter($steps, fn ($s) => str_starts_with($s, '—'));
        if (count($heads) === 1 && isset($steps[0]) && str_starts_with($steps[0], '—')) {
            array_shift($steps);
        }
        $time = self::isoMinutes(self::str($o['totalTime'] ?? null));
        if ($time === null) {
            $sum = (self::isoMinutes(self::str($o['prepTime'] ?? null)) ?? 0) + (self::isoMinutes(self::str($o['cookTime'] ?? null)) ?? 0);
            $time = $sum > 0 ? $sum : null;
        }
        $tags = [];
        foreach (array_merge(self::strings($o['recipeCategory'] ?? null), self::strings($o['recipeCuisine'] ?? null), self::strings($o['keywords'] ?? null)) as $t) {
            $t = self::clean($t);
            if ($t !== '' && !in_array(mb_strtolower($t), array_map('mb_strtolower', $tags), true)) {
                $tags[] = $t;
            }
        }
        $yield = $o['recipeYield'] ?? null;
        $ingRaw = $o['recipeIngredient'] ?? $o['ingredients'] ?? null;
        $ing = is_array($ingRaw) && array_is_list($ingRaw)
            ? array_values(array_filter(array_map(fn ($x) => self::clean((string)self::str($x)), $ingRaw)))
            : self::strings($ingRaw);
        $imgs = array_values(array_filter(self::images($o['image'] ?? null, $ids), fn ($u) => str_starts_with($u, 'http')));
        $recipe = [
            'title' => self::clean((string)(self::str($o['name'] ?? null) ?? $url)),
            'servings' => self::clean((string)(self::str($yield) ?? '')),
            'tags' => array_slice($tags, 0, 8),
            'ingredients' => $ing,
            'steps' => self::numbered($steps),
            'notes' => self::clean((string)(self::str($o['description'] ?? null) ?? '')),
            'sourceUrl' => $url,
        ];
        if ($time !== null) {
            $recipe['timeMinutes'] = $time;
        }
        return ['recipe' => $recipe, 'image' => $imgs[0] ?? null, 'structured' => true];
    }

    // ------------------------------------------------------------------ HTML-Fallback

    private static function text(\DOMNode $n): string {
        return self::clean($n->textContent ?? '');
    }

    /** „<span>250 g</span><strong>Kartoffeln</strong> geschält“ → „250 g Kartoffeln (geschält)“ */
    private static function ingredientText(\DOMXPath $x, \DOMNode $li): string {
        $full = self::clean(preg_replace('/\s+/u', ' ', $li->textContent ?? ''));
        $strong = $x->query('.//strong|.//b', $li)->item(0);
        if ($strong === null) {
            return $full;
        }
        $name = self::clean($strong->textContent ?? '');
        $i = $name === '' ? false : mb_strpos($full, $name);
        if ($i === false) {
            return $full;
        }
        $before = trim(mb_substr($full, 0, $i));
        $after = trim(trim(mb_substr($full, $i + mb_strlen($name))), '(), ');
        return trim($before . ' ' . $name) . ($after !== '' ? " ($after)" : '');
    }

    private static function texts(\DOMXPath $x, \DOMNodeList|array $nodes): array {
        $out = [];
        foreach ($nodes as $n) {
            $t = self::ingredientText($x, $n);
            if ($t !== '' && mb_strlen($t) < 400) {
                $out[] = $t;
            }
        }
        return $out;
    }

    private static function cls(string $c): string {
        return "contains(concat(' ', normalize-space(@class), ' '), ' $c ')";
    }

    public static function fallback(string $html, string $url): array {
        $doc = new \DOMDocument();
        libxml_use_internal_errors(true);
        $doc->loadHTML('<?xml encoding="UTF-8">' . $html, LIBXML_NOWARNING | LIBXML_NOERROR);
        libxml_clear_errors();
        $x = new \DOMXPath($doc);
        $meta = function (string $p) use ($x): ?string {
            $n = $x->query("//meta[@property='$p' or @name='$p']/@content")->item(0);
            $v = $n ? self::clean($n->nodeValue ?? '') : '';
            return $v !== '' ? $v : null;
        };
        $titleNode = $x->query('//title')->item(0);
        $title = $meta('og:title') ?? ($titleNode ? self::text($titleNode) : null);
        $image = $meta('og:image');
        if ($image !== null && !str_starts_with($image, 'http')) {
            $p = parse_url($url);
            $image = ($p['scheme'] ?? 'https') . '://' . ($p['host'] ?? '') . '/' . ltrim($image, '/');
        }
        $desc = $meta('og:description') ?? $meta('description');
        $res = fn (array $ing, array $steps, ?string $t = null) => [
            'title' => $t ?? $title, 'ingredients' => $ing, 'steps' => $steps, 'image' => $image, 'description' => $desc,
        ];

        // 1) Microdata
        $md = $x->query("//*[contains(translate(@itemtype,'RECIPE','recipe'), 'schema.org/recipe')]")->item(0);
        if ($md !== null) {
            $ing = self::texts($x, $x->query(".//*[@itemprop='recipeIngredient' or @itemprop='ingredients']", $md));
            $steps = [];
            foreach ($x->query(".//*[@itemprop='recipeInstructions']", $md) as $e) {
                $lis = $x->query('.//li', $e);
                if ($lis->length) {
                    foreach ($lis as $li) {
                        $steps[] = self::text($li);
                    }
                } else {
                    foreach (preg_split('/\n+/', self::text($e)) as $s) {
                        if (mb_strlen(trim($s)) > 3) {
                            $steps[] = trim($s);
                        }
                    }
                }
            }
            if ($ing || $steps) {
                $n = $x->query(".//*[@itemprop='name']", $md)->item(0);
                return $res($ing, array_values(array_filter($steps)), $n ? self::text($n) : null);
            }
        }

        // 2) Bekannte Rezept-Plugins
        $plugins = [
            ['wprm-recipe-ingredient', null, 'wprm-recipe-instruction-text', null],
            ['tasty-recipes-ingredients', 'li', 'tasty-recipes-instructions', 'li'],
            ['mv-create-ingredients', 'li', 'mv-create-instructions', 'li'],
            ['ingredients', 'li', 'instructions', 'li'],
            ['zutaten', 'li', 'zubereitung', 'li'],
        ];
        foreach ($plugins as [$ic, $ili, $sc, $sli]) {
            $ing = self::texts($x, $x->query('//*[' . self::cls($ic) . ']' . ($ili ? '//li' : '')));
            if (count($ing) >= 2) {
                $steps = array_map(fn ($n) => self::text($n), iterator_to_array($x->query('//*[' . self::cls($sc) . ']' . ($sli ? '//li' : ''))));
                $steps = array_values(array_filter($steps));
                return $res($ing, $steps ?: self::stepBlocks($x));
            }
        }

        // 3) Überschriften
        $ing = self::listAfterHeading($x, '/^(zutaten|ingredients|du brauchst|das brauchst du|für den teig|für die)/iu');
        $steps = self::stepBlocks($x) ?: self::stepsAfterHeading($x, '/^(zubereitung|anleitung|so geht|so wird|instructions|directions|method|schritt)/iu');
        return $res($ing, $steps);
    }

    private static function headings(\DOMXPath $x, string $re): array {
        $out = [];
        foreach ($x->query('//h1|//h2|//h3|//h4|//h5|//h6|//strong|//b|//legend') as $h) {
            $t = self::text($h);
            if (mb_strlen($t) <= 60 && preg_match($re, $t)) {
                $out[] = $h;
            }
        }
        return $out;
    }

    private static function block(\DOMNode $e): \DOMNode {
        while (in_array(strtolower($e->nodeName), ['strong', 'b', 'span', 'em'], true) && $e->parentNode instanceof \DOMElement) {
            $e = $e->parentNode;
        }
        return $e;
    }

    private static function nextEl(?\DOMNode $n): ?\DOMElement {
        $n = $n?->nextSibling;
        while ($n !== null && !($n instanceof \DOMElement)) {
            $n = $n->nextSibling;
        }
        return $n;
    }

    private static function listAfterHeading(\DOMXPath $x, string $re): array {
        foreach (self::headings($x, $re) as $h) {
            $el = self::block($h);
            for ($i = 0; $i < 6; $i++) {
                $el = self::nextEl($el);
                if ($el === null) {
                    break;
                }
                $lis = in_array(strtolower($el->nodeName), ['ul', 'ol'], true) ? $x->query('./li', $el) : $x->query('.//li', $el);
                if ($lis->length >= 2) {
                    return self::texts($x, $lis);
                }
            }
            // Liste weiter unten im selben Kasten
            $anc = $h;
            for ($i = 0; $i < 4 && $anc->parentNode instanceof \DOMElement; $i++) {
                $anc = $anc->parentNode;
                foreach ($x->query('.//ul|.//ol', $anc) as $l) {
                    $lis = $x->query('./li', $l);
                    // Liste muss im Dokument nach der Überschrift kommen
                    if ($lis->length >= 2 && self::isAfter($h, $l)) {
                        return self::texts($x, $lis);
                    }
                }
            }
        }
        return [];
    }

    /** Liegt $b im Dokument nach $a? */
    private static function isAfter(\DOMNode $a, \DOMNode $b): bool {
        return strcmp(self::path($b), self::path($a)) > 0;
    }

    private static function path(\DOMNode $n): string {
        $p = [];
        while ($n->parentNode !== null) {
            $i = 0;
            $s = $n;
            while ($s = $s->previousSibling) {
                $i++;
            }
            array_unshift($p, sprintf('%06d', $i));
            $n = $n->parentNode;
        }
        return implode('/', $p);
    }

    private static function stepsAfterHeading(\DOMXPath $x, string $re): array {
        foreach (self::headings($x, $re) as $h) {
            $el = self::block($h);
            $paras = [];
            for ($i = 0; $i < 15; $i++) {
                $el = self::nextEl($el);
                if ($el === null) {
                    break;
                }
                $tag = strtolower($el->nodeName);
                if (preg_match('/^h[1-4]$/', $tag) && $paras) {
                    break;
                }
                if ($tag === 'ol' || $tag === 'ul') {
                    $lis = array_values(array_filter(array_map(fn ($n) => self::text($n), iterator_to_array($x->query('./li', $el)))));
                    if ($lis) {
                        return $lis;
                    }
                }
                if ($tag === 'p' || $tag === 'div') {
                    $t = self::text($el);
                    if (mb_strlen($t) >= 15 && mb_strlen($t) <= 1500) {
                        $paras[] = $t;
                    }
                }
            }
            if ($paras) {
                return $paras;
            }
        }
        return [];
    }

    /** Schritte als eigene Blöcke (class „recipe-step“, „step“, „instruction“). */
    private static function stepBlocks(\DOMXPath $x): array {
        $re = '/(^|\s)(recipe-)?(step|instruction)s?(-item)?(\s|$)/';
        $blocks = [];
        foreach ($x->query('//*[@class]') as $e) {
            if (!preg_match($re, (string)$e->getAttribute('class'))) {
                continue;
            }
            $nested = false;
            for ($p = $e->parentNode; $p instanceof \DOMElement; $p = $p->parentNode) {
                if (preg_match($re, (string)$p->getAttribute('class'))) {
                    $nested = true;
                    break;
                }
            }
            if (!$nested) {
                $blocks[] = $e;
            }
        }
        if (count($blocks) < 2) {
            return [];
        }
        $label = '/^(Schritt|Step)\s*\d+\s*:?\s*/iu';
        $out = [];
        foreach ($blocks as $b) {
            $hn = $x->query('.//h2|.//h3|.//h4|.//h5|.//strong', $b)->item(0);
            $head = $hn ? self::text($hn) : '';
            if (mb_strlen($head) >= 120) {
                $head = '';
            }
            $paras = [];
            foreach ($x->query('.//p', $b) as $p) {
                $t = preg_replace($label, '', self::text($p));
                if (mb_strlen($t) > 3) {
                    $paras[] = $t;
                }
            }
            $body = $paras ? implode(' ', $paras) : trim(str_replace($head, '', self::text($b)));
            $t = implode(': ', array_filter([$head, trim($body)]));
            $t = trim(preg_replace($label, '', $t));
            if (mb_strlen($t) > 5) {
                $out[] = $t;
            }
        }
        return $out;
    }

    // ------------------------------------------------------------------ Freitext

    public static function splitText(string $text): array {
        $amount = '/^([-•*·▪]\s*)?(\d+([.,\/]\d+)?\s*(g|kg|mg|ml|l|cl|dl|el|tl|stk\.?|stück|prise|prisen|pck\.?|päckchen|dose|dosen|bund|zehe|zehen|becher|tasse|tassen|scheiben?|handvoll|msp\.?)?\b|½|¼|¾|⅓|etwas |eine? |ein paar|n\.\s?b\.|salz|pfeffer)/iu';
        $stepStart = '/^(\d+[.)]|schritt\s*\d+|[-•*]\s)/iu';
        $ing = [];
        $steps = [];
        $mode = 0;
        foreach (preg_split('/\n/', str_replace("\r", '', $text)) as $l) {
            $l = trim($l);
            if ($l === '') {
                continue;
            }
            $low = rtrim(mb_strtolower($l), ': ');
            if (mb_strlen($l) < 40 && preg_match('/^(zutaten|ingredients|du brauchst|einkaufsliste)/u', $low)) {
                $mode = 1;
                continue;
            }
            if (mb_strlen($l) < 40 && preg_match('/^(zubereitung|anleitung|so geht|so wird|instructions|directions)/u', $low)) {
                $mode = 2;
                continue;
            }
            $looks = mb_strlen($l) <= 70 && preg_match($amount, $l) && !str_ends_with($l, '.');
            $strip = fn ($s) => trim(preg_replace('/^[-•]\s*/u', '', $s));
            if ($mode === 2) {
                $steps[] = trim(preg_replace($stepStart, '', $l));
            } elseif ($mode === 1 && ($looks || mb_strlen($l) <= 50)) {
                $ing[] = $strip($l);
            } elseif ($mode === 1) {
                $mode = 2;
                $steps[] = $l;
            } elseif ($looks && !$steps) {
                $ing[] = $strip($l);
            } elseif ($ing) {
                $steps[] = trim(preg_replace($stepStart, '', $l));
            }
        }
        return [$ing, array_values(array_filter($steps))];
    }
}
