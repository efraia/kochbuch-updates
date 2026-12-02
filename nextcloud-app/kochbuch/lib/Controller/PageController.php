<?php
declare(strict_types=1);

namespace OCA\Kochbuch\Controller;

use OCA\Kochbuch\Service\StoreService;
use OCP\AppFramework\Controller;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\Attribute\NoCSRFRequired;
use OCP\AppFramework\Http\TemplateResponse;
use OCP\IRequest;
use OCP\Util;

class PageController extends Controller {
    public function __construct(string $appName, IRequest $request, private StoreService $store) {
        parent::__construct($appName, $request);
    }

    #[NoAdminRequired]
    #[NoCSRFRequired]
    public function index(): TemplateResponse {
        Util::addStyle($this->appName, 'style');
        Util::addScript($this->appName, 'main');
        return new TemplateResponse($this->appName, 'main', ['folder' => $this->store->folderPath()]);
    }
}
