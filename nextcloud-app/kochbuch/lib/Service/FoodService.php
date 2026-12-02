<?php
declare(strict_types=1);

namespace OCA\Kochbuch\Service;

use OCP\Http\Client\IClientService;

/** Open Food Facts (Suche + Barcode) – läuft über den Server, weil der Browser nur Nextcloud erreichen darf. */
class FoodService {
    private const UA = 'Kochbuch-Nextcloud/0.1 (privates Projekt)';

    public function __construct(private IClientService $clients) {
    }

    private function get(string $url): array {
        $body = (string)$this->clients->newClient()->get($url, ['headers' => ['User-Agent' => self::UA], 'timeout' => 15])->getBody();
        $j = json_decode($body, true);
        return is_array($j) ? $j : [];
    }

    private static function s($v): string {
        if (is_array($v)) {
            return implode(', ', array_map(fn ($x) => preg_replace('/^[a-z]{2}:/', '', (string)$x), $v));
        }
        return trim((string)($v ?? ''));
    }

    public static function category(array $tags): string {
        $t = implode(' ', $tags);
        $has = fn (string ...$w) => array_reduce($w, fn ($c, $x) => $c || str_contains($t, $x), false);
        return match (true) {
            $has('dairies', 'cheeses', 'milks', 'yogurts') => 'Milch & Käse',
            $has('eggs') => 'Eier',
            $has('meats', 'sausages', 'hams') => 'Fleisch & Wurst',
            $has('fishes', 'seafood') => 'Fisch',
            $has('breads') => 'Brot & Backwaren',
            $has('pastas', 'rices', 'cereals', 'breakfast-cereals') => 'Nudeln, Reis & Getreide',
            $has('flours', 'sugars', 'baking') => 'Backzutaten',
            $has('canned') => 'Konserven & Gläser',
            $has('oils', 'vinegars', 'sauces', 'condiments') => 'Öl, Essig & Soßen',
            $has('legumes', 'nuts', 'seeds') => 'Hülsenfrüchte & Nüsse',
            $has('spices', 'herbs') => 'Kräuter & Gewürze',
            $has('frozen') => 'Tiefkühl',
            $has('beverages', 'drinks') => 'Getränke',
            $has('snacks', 'sweets', 'chocolates', 'biscuits') => 'Süßes & Snacks',
            $has('fruits') => 'Obst',
            $has('vegetables') => 'Gemüse',
            default => 'Sonstiges',
        };
    }

    private static function food(array $p, string $code): ?array {
        $name = self::s($p['product_name_de'] ?? null) ?: self::s($p['product_name'] ?? null) ?: self::s($p['generic_name_de'] ?? null);
        if ($name === '') {
            return null;
        }
        $img = self::s($p['image_front_small_url'] ?? null) ?: self::s($p['image_front_url'] ?? null);
        return [
            'name' => $name, 'category' => self::category(array_map('strval', (array)($p['categories_tags'] ?? []))),
            'brand' => self::s($p['brands'] ?? null), 'quantity' => self::s($p['quantity'] ?? null),
            'barcode' => $code, 'imageUrl' => $img, 'source' => 'Open Food Facts',
        ];
    }

    public function search(string $q): array {
        $url = 'https://search.openfoodfacts.org/search?' . http_build_query([
            'q' => $q, 'langs' => 'de', 'page_size' => 12,
            'fields' => 'code,product_name,product_name_de,brands,quantity,categories_tags,image_front_small_url,image_front_url',
        ]);
        $out = [];
        foreach (($this->get($url)['hits'] ?? []) as $h) {
            if (is_array($h) && ($f = self::food($h, self::s($h['code'] ?? null))) !== null) {
                $out[] = $f;
            }
        }
        return $out;
    }

    public function barcode(string $code): ?array {
        $code = preg_replace('/\D/', '', $code);
        if ($code === '') {
            return null;
        }
        $j = $this->get("https://world.openfoodfacts.org/api/v2/product/$code.json?fields=product_name,product_name_de,generic_name_de,brands,quantity,categories_tags,image_front_url,image_front_small_url");
        if ((int)($j['status'] ?? 0) !== 1 || !is_array($j['product'] ?? null)) {
            return null;
        }
        return self::food($j['product'], $code) ?? ['name' => "Produkt $code", 'category' => 'Sonstiges', 'barcode' => $code];
    }

    /** Nur Bilder von images.openfoodfacts.org durchreichen. */
    public static function allowedImage(string $url): bool {
        $p = parse_url($url);
        return ($p['scheme'] ?? '') === 'https' && ($p['host'] ?? '') === 'images.openfoodfacts.org';
    }

    public function image(string $url): string {
        return (string)$this->clients->newClient()->get($url, ['headers' => ['User-Agent' => self::UA], 'timeout' => 15])->getBody();
    }
}
