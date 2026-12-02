<?php
declare(strict_types=1);

return ['routes' => [
    ['name' => 'page#index', 'url' => '/', 'verb' => 'GET'],
    ['name' => 'api#data', 'url' => '/api/data', 'verb' => 'GET'],
    ['name' => 'api#ops', 'url' => '/api/ops', 'verb' => 'POST'],
    ['name' => 'api#photo', 'url' => '/api/photo/{id}', 'verb' => 'GET'],
    ['name' => 'api#upload', 'url' => '/api/photo', 'verb' => 'POST'],
    ['name' => 'api#importUrl', 'url' => '/api/import', 'verb' => 'POST'],
    ['name' => 'api#food', 'url' => '/api/food', 'verb' => 'GET'],
    ['name' => 'api#barcode', 'url' => '/api/barcode/{code}', 'verb' => 'GET'],
    ['name' => 'api#offImage', 'url' => '/api/offimg', 'verb' => 'GET'],
    ['name' => 'api#getSettings', 'url' => '/api/settings', 'verb' => 'GET'],
    ['name' => 'api#setSettings', 'url' => '/api/settings', 'verb' => 'POST'],
]];
