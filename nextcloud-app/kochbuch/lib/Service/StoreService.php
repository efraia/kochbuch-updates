<?php
declare(strict_types=1);

namespace OCA\Kochbuch\Service;

use OCP\Files\File;
use OCP\Files\Folder;
use OCP\Files\IRootFolder;
use OCP\Files\NotFoundException;
use OCP\IConfig;
use OCP\IUserSession;

/**
 * Liest und schreibt die Sync-Datei kochbuch.json im Nextcloud-Ordner des Benutzers –
 * im selben Format wie die Android-/PC-App (Kotlin). Einträge werden nie entfernt,
 * sondern als gelöscht markiert (deleted + updatedAt), damit der Abgleich funktioniert.
 */
class StoreService {
    public const FILE = 'kochbuch.json';
    public const PHOTOS = 'bilder';
    public const COLLECTIONS = ['recipes', 'pantry', 'plan', 'shopping'];

    public function __construct(
        private IRootFolder $root,
        private IConfig $config,
        private IUserSession $session,
    ) {
    }

    private function uid(): string {
        $u = $this->session->getUser();
        if ($u === null) {
            throw new \RuntimeException('Nicht angemeldet');
        }
        return $u->getUID();
    }

    public function folderPath(): string {
        return $this->config->getUserValue($this->uid(), 'kochbuch', 'folder', 'Dokumente/Kochbuch');
    }

    public function setFolderPath(string $path): void {
        $path = trim(str_replace('\\', '/', $path), "/ \t");
        if ($path === '' || str_contains($path, '..')) {
            throw new \InvalidArgumentException('Ungültiger Ordner');
        }
        $this->config->setUserValue($this->uid(), 'kochbuch', 'folder', $path);
    }

    /** Ordner holen und fehlende Teile anlegen. */
    public function folder(): Folder {
        $node = $this->root->getUserFolder($this->uid());
        foreach (array_filter(explode('/', $this->folderPath()), fn ($p) => $p !== '') as $part) {
            try {
                $next = $node->get($part);
            } catch (NotFoundException) {
                $next = $node->newFolder($part);
            }
            if (!($next instanceof Folder)) {
                throw new \RuntimeException("„{$part}“ ist kein Ordner");
            }
            $node = $next;
        }
        return $node;
    }

    public function photoFolder(): Folder {
        $f = $this->folder();
        try {
            $p = $f->get(self::PHOTOS);
            if ($p instanceof Folder) {
                return $p;
            }
            throw new \RuntimeException('„bilder“ ist kein Ordner');
        } catch (NotFoundException) {
            return $f->newFolder(self::PHOTOS);
        }
    }

    private function dataFile(): ?File {
        try {
            $n = $this->folder()->get(self::FILE);
            return $n instanceof File ? $n : null;
        } catch (NotFoundException) {
            return null;
        }
    }

    public static function emptyData(): array {
        return ['format' => 1, 'recipes' => [], 'pantry' => [], 'plan' => [], 'shopping' => []];
    }

    /** Daten so normalisieren, dass Kotlin sie sicher dekodieren kann (Listen bleiben Listen). */
    public static function normalize(array $d): array {
        $d['format'] = (int)($d['format'] ?? 1);
        foreach (self::COLLECTIONS as $c) {
            $list = $d[$c] ?? [];
            $d[$c] = is_array($list) ? array_values(array_filter($list, 'is_array')) : [];
        }
        return $d;
    }

    /** @return array{0: array, 1: ?string} Daten + ETag */
    public function read(): array {
        $f = $this->dataFile();
        if ($f === null) {
            return [self::emptyData(), null];
        }
        $raw = $f->getContent();
        $d = json_decode($raw, true);
        if (!is_array($d)) {
            throw new \RuntimeException('Die Sync-Datei ist beschädigt (kein gültiges JSON)');
        }
        return [self::normalize($d), $f->getEtag()];
    }

    public static function encode(array $d): string {
        return json_encode(self::normalize($d), JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_PRETTY_PRINT);
    }

    public static function nowMs(): int {
        return (int)floor(microtime(true) * 1000);
    }

    public static function uuid(): string {
        $b = random_bytes(16);
        $b[6] = chr((ord($b[6]) & 0x0f) | 0x40);
        $b[8] = chr((ord($b[8]) & 0x3f) | 0x80);
        return vsprintf('%s%s-%s-%s-%s-%s%s%s', str_split(bin2hex($b), 4));
    }

    /**
     * Änderungen anwenden: lesen → ändern → nur schreiben, wenn die Datei in der
     * Zwischenzeit nicht von einer App geändert wurde (sonst neu versuchen).
     *
     * @param array<array{op: string, coll?: string, item?: array, id?: string}> $ops
     */
    public function apply(array $ops): array {
        for ($attempt = 0; $attempt < 5; $attempt++) {
            [$data, $etag] = $this->read();
            $data = self::applyOps($data, $ops);
            $f = $this->dataFile();
            if ($f !== null && $etag !== null && $f->getEtag() !== $etag) {
                usleep(200000 * ($attempt + 1));
                continue;
            }
            if ($f === null) {
                $this->folder()->newFile(self::FILE, self::encode($data));
            } else {
                $f->putContent(self::encode($data));
            }
            return $data;
        }
        throw new \RuntimeException('Die Sync-Datei wird gerade von einem anderen Gerät geschrieben – bitte nochmal versuchen');
    }

    /** Reine Funktion (testbar): Operationen auf die Daten anwenden. */
    public static function applyOps(array $data, array $ops): array {
        $data = self::normalize($data);
        foreach ($ops as $op) {
            $coll = $op['coll'] ?? '';
            if (!in_array($coll, self::COLLECTIONS, true)) {
                throw new \InvalidArgumentException('Unbekannte Liste: ' . $coll);
            }
            if (($op['op'] ?? '') === 'upsert') {
                $item = $op['item'] ?? null;
                if (!is_array($item) || !is_string($item['id'] ?? null) || $item['id'] === '') {
                    throw new \InvalidArgumentException('Eintrag ohne id');
                }
                $data[$coll] = self::upsert($data[$coll], $item, $coll);
            } elseif (($op['op'] ?? '') === 'delete') {
                $id = (string)($op['id'] ?? '');
                $data[$coll] = self::tombstone($data[$coll], $id, $coll === 'recipes' ? ['photos' => []] : []);
                if ($coll === 'recipes') {
                    // Planeinträge des Rezepts mit löschen (wie AppState.deleteRecipe)
                    foreach ($data['plan'] as $i => $p) {
                        if (($p['recipeId'] ?? null) === $id && empty($p['deleted'])) {
                            $data['plan'][$i]['deleted'] = true;
                            $data['plan'][$i]['updatedAt'] = self::bump($p);
                        }
                    }
                }
            } else {
                throw new \InvalidArgumentException('Unbekannte Operation');
            }
        }
        return self::normalize($data);
    }

    private static function bump(array $existing): int {
        return max(self::nowMs(), (int)($existing['updatedAt'] ?? 0) + 1);
    }

    private static function upsert(array $list, array $item, string $coll): array {
        // Ausdrücklich geleerte optionale Felder (null) auch im gespeicherten Eintrag entfernen
        $remove = array_keys(array_filter($item, fn ($v, $k) => in_array($k, ['timeMinutes', 'recipeId'], true)
            && ($v === null || $v === '' || $v === 0), ARRAY_FILTER_USE_BOTH));
        $item = self::clean($item, $coll);
        foreach ($list as $i => $e) {
            if (($e['id'] ?? null) === $item['id']) {
                $merged = array_merge($e, $item);
                foreach ($remove as $k) {
                    unset($merged[$k]);
                }
                $merged['updatedAt'] = self::bump($e);
                $merged['deleted'] = (bool)($item['deleted'] ?? false);
                $list[$i] = $merged;
                return array_values($list);
            }
        }
        $item['updatedAt'] = self::nowMs();
        $item['deleted'] = false;
        if ($coll === 'recipes' && !isset($item['createdAt'])) {
            $item['createdAt'] = self::nowMs();
        }
        $list[] = $item;
        return array_values($list);
    }

    private static function tombstone(array $list, string $id, array $extra): array {
        foreach ($list as $i => $e) {
            if (($e['id'] ?? null) === $id) {
                $list[$i] = array_merge($e, $extra, ['deleted' => true, 'updatedAt' => self::bump($e)]);
            }
        }
        return array_values($list);
    }

    /** Typen so erzwingen, wie die Kotlin-Klassen sie erwarten. */
    private static function clean(array $it, string $coll): array {
        $str = ['id', 'title', 'servings', 'steps', 'notes', 'sourceUrl', 'name', 'category', 'amount', 'bestBefore',
            'barcode', 'brand', 'note', 'photo', 'date', 'slot', 'text', 'fromRecipe'];
        foreach ($str as $k) {
            if (array_key_exists($k, $it)) {
                $it[$k] = (string)($it[$k] ?? '');
            }
        }
        foreach (['tags', 'ingredients', 'photos'] as $k) {
            if (array_key_exists($k, $it)) {
                $it[$k] = array_values(array_map('strval', array_filter((array)$it[$k], fn ($v) => $v !== null && $v !== '')));
            }
        }
        foreach (['favorite', 'done', 'deleted'] as $k) {
            if (array_key_exists($k, $it)) {
                $it[$k] = (bool)$it[$k];
            }
        }
        if (array_key_exists('timeMinutes', $it)) {
            $t = $it['timeMinutes'];
            if ($t === null || $t === '' || (int)$t <= 0) {
                unset($it['timeMinutes']);
            } else {
                $it['timeMinutes'] = (int)$t;
            }
        }
        if (array_key_exists('recipeId', $it) && ($it['recipeId'] === null || $it['recipeId'] === '')) {
            unset($it['recipeId']);
        }
        if (array_key_exists('createdAt', $it)) {
            $it['createdAt'] = (int)$it['createdAt'];
        }
        unset($it['updatedAt']);
        return $it;
    }

    // ------------------------------------------------------------------ Fotos

    public static function validPhotoId(string $id): bool {
        return (bool)preg_match('/^[A-Za-z0-9_-]{1,80}$/', $id);
    }

    public function photo(string $id): ?File {
        if (!self::validPhotoId($id)) {
            return null;
        }
        try {
            $n = $this->photoFolder()->get($id . '.jpg');
            return $n instanceof File ? $n : null;
        } catch (NotFoundException) {
            return null;
        }
    }

    /** Beliebiges Bild → JPEG (max. 1600 px, Qualität 85, Transparenz auf Weiß) in bilder/ ablegen. */
    public function savePhoto(string $bytes, int $max = 1600): string {
        $jpeg = self::toJpeg($bytes, $max);
        $id = self::uuid();
        $this->photoFolder()->newFile($id . '.jpg', $jpeg);
        return $id;
    }

    public static function toJpeg(string $bytes, int $max): string {
        $src = @imagecreatefromstring($bytes);
        if ($src === false) {
            throw new \InvalidArgumentException('Bildformat wird nicht unterstützt');
        }
        $w = imagesx($src);
        $h = imagesy($src);
        $f = min(1.0, $max / max($w, $h));
        $nw = max(1, (int)round($w * $f));
        $nh = max(1, (int)round($h * $f));
        $dst = imagecreatetruecolor($nw, $nh);
        imagefill($dst, 0, 0, imagecolorallocate($dst, 255, 255, 255));
        imagecopyresampled($dst, $src, 0, 0, 0, 0, $nw, $nh, $w, $h);
        ob_start();
        imagejpeg($dst, null, 85);
        return (string)ob_get_clean();
    }
}
