<?php
declare(strict_types=1);

namespace OCA\Kochbuch\Controller;

use OCA\Kochbuch\Service\FoodService;
use OCA\Kochbuch\Service\ImportService;
use OCA\Kochbuch\Service\StoreService;
use OCP\AppFramework\Controller;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\Attribute\NoCSRFRequired;
use OCP\AppFramework\Http\DataDisplayResponse;
use OCP\AppFramework\Http\JSONResponse;
use OCP\IRequest;
use Psr\Log\LoggerInterface;

class ApiController extends Controller {
    public function __construct(
        string $appName,
        IRequest $request,
        private StoreService $store,
        private ImportService $importer,
        private FoodService $food,
        private LoggerInterface $logger,
    ) {
        parent::__construct($appName, $request);
    }

    private function fail(\Throwable $e, int $status = Http::STATUS_BAD_REQUEST): JSONResponse {
        if (!($e instanceof \InvalidArgumentException)) {
            $this->logger->warning('Kochbuch: ' . $e->getMessage(), ['exception' => $e, 'app' => 'kochbuch']);
        }
        return new JSONResponse(['error' => $e->getMessage()], $status);
    }

    #[NoAdminRequired]
    public function data(): JSONResponse {
        try {
            [$d] = $this->store->read();
            return new JSONResponse(['data' => $d, 'folder' => $this->store->folderPath()]);
        } catch (\Throwable $e) {
            return $this->fail($e, Http::STATUS_INTERNAL_SERVER_ERROR);
        }
    }

    /** Body: {"ops": [{"op":"upsert","coll":"recipes","item":{…}}, {"op":"delete","coll":"plan","id":"…"}]} */
    #[NoAdminRequired]
    public function ops(): JSONResponse {
        try {
            $ops = $this->request->getParam('ops');
            if (!is_array($ops)) {
                throw new \InvalidArgumentException('ops fehlt');
            }
            return new JSONResponse(['data' => $this->store->apply($ops)]);
        } catch (\Throwable $e) {
            return $this->fail($e);
        }
    }

    #[NoAdminRequired]
    #[NoCSRFRequired]
    public function photo(string $id): Http\Response {
        $f = $this->store->photo($id);
        if ($f === null) {
            return new JSONResponse(['error' => 'Foto nicht gefunden'], Http::STATUS_NOT_FOUND);
        }
        $r = new DataDisplayResponse($f->getContent(), Http::STATUS_OK, ['Content-Type' => 'image/jpeg']);
        $r->cacheFor(60 * 60 * 24 * 30);
        return $r;
    }

    /** Bild hochladen (Formularfeld „image“) oder aus dem Netz holen (Parameter „url“). */
    #[NoAdminRequired]
    public function upload(): JSONResponse {
        try {
            $url = (string)$this->request->getParam('url', '');
            if ($url !== '') {
                if (!preg_match('#^https?://#', $url)) {
                    throw new \InvalidArgumentException('Ungültige Bildadresse');
                }
                $bytes = $this->importer->fetchBytes($url);
                $max = (int)$this->request->getParam('max', 1600);
            } else {
                $file = $this->request->getUploadedFile('image');
                if (!is_array($file) || ($file['error'] ?? 1) !== 0) {
                    throw new \InvalidArgumentException('Kein Bild empfangen');
                }
                $bytes = (string)file_get_contents($file['tmp_name']);
                $max = 1600;
            }
            return new JSONResponse(['id' => $this->store->savePhoto($bytes, max(200, min(2400, $max)))]);
        } catch (\Throwable $e) {
            return $this->fail($e);
        }
    }

    /** Rezept von einer Webseite holen, Foto speichern und Rezept anlegen. */
    #[NoAdminRequired]
    public function importUrl(string $url): JSONResponse {
        try {
            $url = trim($url);
            if (!preg_match('#^https?://#i', $url)) {
                $url = 'https://' . $url;
            }
            [$d] = $this->store->read();
            $norm = fn (string $u) => rtrim(preg_replace(['#^https?://(www\.)?#i', '/[#?].*$/'], '', strtolower(trim($u))), '/');
            foreach ($d['recipes'] as $r) {
                if (empty($r['deleted']) && ($r['sourceUrl'] ?? '') !== '' && $norm($r['sourceUrl']) === $norm($url)) {
                    return new JSONResponse(['id' => $r['id'], 'existing' => true, 'data' => $d]);
                }
            }
            [$html, $final] = $this->importer->fetch($url);
            $imp = ImportService::parse($html, $final);
            $recipe = $imp['recipe'];
            $recipe['id'] = StoreService::uuid();
            $recipe['createdAt'] = StoreService::nowMs();
            $recipe['photos'] = [];
            $recipe['favorite'] = false;
            if ($imp['image']) {
                try {
                    $recipe['photos'][] = $this->store->savePhoto($this->importer->fetchBytes($imp['image']));
                } catch (\Throwable $e) {
                    $this->logger->info('Kochbuch: Bild konnte nicht geladen werden: ' . $e->getMessage());
                }
            }
            $data = $this->store->apply([['op' => 'upsert', 'coll' => 'recipes', 'item' => $recipe]]);
            return new JSONResponse(['id' => $recipe['id'], 'existing' => false, 'data' => $data,
                'complete' => $recipe['ingredients'] && $recipe['steps'] !== '']);
        } catch (\Throwable $e) {
            return $this->fail(new \RuntimeException('Konnte nicht geladen werden: ' . $e->getMessage()));
        }
    }

    #[NoAdminRequired]
    public function food(string $q = ''): JSONResponse {
        try {
            return new JSONResponse(['results' => mb_strlen(trim($q)) >= 3 ? $this->food->search(trim($q)) : []]);
        } catch (\Throwable $e) {
            return $this->fail(new \RuntimeException('Open Food Facts nicht erreichbar'));
        }
    }

    #[NoAdminRequired]
    public function barcode(string $code): JSONResponse {
        try {
            return new JSONResponse(['result' => $this->food->barcode($code)]);
        } catch (\Throwable $e) {
            return $this->fail(new \RuntimeException('Open Food Facts nicht erreichbar'));
        }
    }

    #[NoAdminRequired]
    #[NoCSRFRequired]
    public function offImage(string $u = ''): Http\Response {
        if (!FoodService::allowedImage($u)) {
            return new JSONResponse(['error' => 'nicht erlaubt'], Http::STATUS_FORBIDDEN);
        }
        try {
            $r = new DataDisplayResponse($this->food->image($u), Http::STATUS_OK, ['Content-Type' => 'image/jpeg']);
            $r->cacheFor(60 * 60 * 24 * 7);
            return $r;
        } catch (\Throwable) {
            return new JSONResponse(['error' => 'Bild nicht erreichbar'], Http::STATUS_NOT_FOUND);
        }
    }

    #[NoAdminRequired]
    public function getSettings(): JSONResponse {
        return new JSONResponse(['folder' => $this->store->folderPath()]);
    }

    #[NoAdminRequired]
    public function setSettings(string $folder): JSONResponse {
        try {
            $this->store->setFolderPath($folder);
            $this->store->folder();
            [$d] = $this->store->read();
            return new JSONResponse(['folder' => $this->store->folderPath(), 'data' => $d]);
        } catch (\Throwable $e) {
            return $this->fail($e);
        }
    }
}
