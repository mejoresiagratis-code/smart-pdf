<?php
/**
 * SmartPDF v2 — proxy de Claude.
 *
 * La clave de la API vive SOLO aquí (en claude.config.php, fuera del repositorio y del APK).
 * La app manda la tarea, el texto de sistema, el contenido (texto, imágenes, PDF) y el esquema
 * JSON que espera de vuelta. El modelo, el esfuerzo y los límites los fija el servidor, así que
 * esto no es un relé abierto a la API.
 *
 *   GET  claude.php   → {"ok":true,"version":"2","models":{...}}   (comprobar desde Ajustes)
 *   POST claude.php   → {"ok":true,"text":"<json>","stop_reason":"end_turn","usage":{...}}
 *                       {"ok":false,"error":"..."}
 *
 * Requisitos: PHP 7.4+ con cURL. Subir claude.php y claude.config.php a la misma carpeta y
 * proteger claude.config.php (ver README.md).
 */

declare(strict_types=1);
header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');

$cfgFile = __DIR__ . '/claude.config.php';
if (!is_file($cfgFile)) out(500, ['ok' => false, 'error' => 'Falta claude.config.php en el servidor']);
$cfg = require $cfgFile;

const TASKS = ['label_page', 'extract_doc', 'locate_fields', 'profile_doc', 'guide_doc'];
const MAX_BODY = 30 * 1024 * 1024;

if ($_SERVER['REQUEST_METHOD'] === 'GET') {
    out(200, ['ok' => true, 'version' => '2', 'models' => $cfg['models'] ?? []]);
}
if ($_SERVER['REQUEST_METHOD'] !== 'POST') out(405, ['ok' => false, 'error' => 'Método no permitido']);

// --- Token de la app (disuasorio: impide que cualquiera que encuentre la URL gaste tu saldo) ---
$token = $_SERVER['HTTP_X_APP_TOKEN'] ?? '';
if (!empty($cfg['app_token']) && !hash_equals((string)$cfg['app_token'], (string)$token)) {
    out(401, ['ok' => false, 'error' => 'Token de la app no válido']);
}

rateLimit((int)($cfg['rate_per_10min'] ?? 200));

$raw = file_get_contents('php://input', false, null, 0, MAX_BODY + 1);
if ($raw === false || strlen($raw) > MAX_BODY) out(413, ['ok' => false, 'error' => 'Petición demasiado grande (máx. 30 MB)']);
$req = json_decode($raw, true);
if (!is_array($req)) out(400, ['ok' => false, 'error' => 'JSON no válido']);

$task = (string)($req['task'] ?? '');
if (!in_array($task, TASKS, true)) out(400, ['ok' => false, 'error' => 'Tarea desconocida: ' . $task]);

$system = (string)($req['system'] ?? '');
if ($system === '' || strlen($system) > 40000) out(400, ['ok' => false, 'error' => 'Falta el texto de sistema o es demasiado largo']);

$schema = $req['schema'] ?? null;
if (!is_array($schema) || strlen(json_encode($schema)) > 30000) out(400, ['ok' => false, 'error' => 'Falta el esquema JSON o es demasiado grande']);

$content = $req['content'] ?? null;
if (!is_array($content) || count($content) === 0 || count($content) > 60) out(400, ['ok' => false, 'error' => 'Contenido vacío o con demasiados bloques']);
$blocks = [];
$images = 0;
foreach ($content as $b) {
    $type = $b['type'] ?? '';
    if ($type === 'text') {
        $blocks[] = ['type' => 'text', 'text' => (string)($b['text'] ?? '')];
    } elseif ($type === 'image') {
        $mt = $b['media_type'] ?? '';
        if (!in_array($mt, ['image/jpeg', 'image/png', 'image/webp'], true)) out(400, ['ok' => false, 'error' => 'Tipo de imagen no admitido']);
        $images++;
        $blocks[] = ['type' => 'image', 'source' => ['type' => 'base64', 'media_type' => $mt, 'data' => (string)$b['data']]];
    } elseif ($type === 'document') {
        $blocks[] = ['type' => 'document', 'source' => ['type' => 'base64', 'media_type' => 'application/pdf', 'data' => (string)$b['data']]];
    } else {
        out(400, ['ok' => false, 'error' => 'Bloque no admitido: ' . $type]);
    }
}
if ($images > 40) out(400, ['ok' => false, 'error' => 'Demasiadas imágenes en una sola petición (máx. 40)']);

$models = $cfg['models'] ?? [];
$model = $models[$task] ?? ($models['default'] ?? 'claude-opus-5-5');
$efforts = $cfg['effort'] ?? [];
$effort = $efforts[$task] ?? 'medium';
$maxTokens = min((int)($cfg['max_tokens'] ?? 16000), 32000);

$body = [
    'model' => $model,
    'max_tokens' => $maxTokens,
    // El texto de sistema (instrucciones + lista de campos) se repite entre documentos: caché.
    'system' => [['type' => 'text', 'text' => $system, 'cache_control' => ['type' => 'ephemeral']]],
    'messages' => [['role' => 'user', 'content' => $blocks]],
    'output_config' => [
        'effort' => $effort,
        'format' => ['type' => 'json_schema', 'schema' => $schema],
    ],
];
$headers = [
    'Content-Type: application/json',
    'x-api-key: ' . $cfg['api_key'],
    'anthropic-version: ' . ($cfg['api_version'] ?? '2026-10-21'),
];
if (!empty($cfg['refusal_fallback'])) {
    // Si el modelo rechaza la petición (p. ej. por un falso positivo con un documento de
    // identidad), la API la repite en otro modelo dentro de la misma llamada.
    $body['fallbacks'] = 'default';
    $headers[] = 'anthropic-beta: server-side-fallback-2026-07-01';
}

$ch = curl_init('https://api.anthropic.com/v1/messages');
curl_setopt_array($ch, [
    CURLOPT_POST => true,
    CURLOPT_RETURNTRANSFER => true,
    CURLOPT_HTTPHEADER => $headers,
    CURLOPT_POSTFIELDS => json_encode($body, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES),
    CURLOPT_CONNECTTIMEOUT => 20,
    CURLOPT_TIMEOUT => 240,
]);
@set_time_limit(260);
$resp = curl_exec($ch);
$code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
$err = curl_error($ch);
curl_close($ch);

if ($resp === false) out(502, ['ok' => false, 'error' => 'No se pudo contactar con Claude: ' . $err]);
$j = json_decode((string)$resp, true);
if ($code !== 200 || !is_array($j)) {
    $msg = is_array($j) ? ($j['error']['message'] ?? 'Error desconocido') : 'Respuesta no válida';
    out($code >= 400 ? $code : 502, ['ok' => false, 'error' => "Claude respondió $code: $msg"]);
}

$stop = $j['stop_reason'] ?? '';
$text = '';
foreach (($j['content'] ?? []) as $c) {
    if (($c['type'] ?? '') === 'text') $text .= $c['text'];
}
if ($stop === 'refusal') out(200, ['ok' => false, 'error' => 'Claude no ha querido procesar este contenido', 'stop_reason' => $stop]);
if ($stop === 'max_tokens') out(200, ['ok' => false, 'error' => 'La respuesta se cortó por longitud; prueba con menos páginas a la vez', 'stop_reason' => $stop]);
if ($text === '') out(200, ['ok' => false, 'error' => 'Claude devolvió una respuesta vacía', 'stop_reason' => $stop]);

out(200, [
    'ok' => true,
    'text' => $text,
    'stop_reason' => $stop,
    'model' => $j['model'] ?? $model,
    'usage' => $j['usage'] ?? null,
]);

// -----------------------------------------------------------------------------------------

function out(int $status, array $payload): void {
    http_response_code($status);
    echo json_encode($payload, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    exit;
}

/** Límite sencillo por IP, en ficheros temporales. No guarda el contenido de las peticiones. */
function rateLimit(int $max): void {
    if ($max <= 0) return;
    $ip = $_SERVER['REMOTE_ADDR'] ?? 'x';
    $f = sys_get_temp_dir() . '/smartpdf_rl_' . hash('sha256', $ip);
    $now = time();
    $hits = [];
    if (is_file($f)) $hits = array_filter(explode(',', (string)file_get_contents($f)), fn($t) => $now - (int)$t < 600);
    if (count($hits) >= $max) out(429, ['ok' => false, 'error' => 'Demasiadas peticiones; espera unos minutos']);
    $hits[] = $now;
    @file_put_contents($f, implode(',', $hits), LOCK_EX);
}
