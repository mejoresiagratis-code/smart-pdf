<?php
// Copia este fichero como claude.config.php en el servidor (NUNCA lo subas al repositorio).
return [
    // Clave de la API de Anthropic (Claude Console → API keys).
    'api_key' => 'sk-ant-...',

    // Token compartido con la app (Ajustes → Token del proxy). Cualquier texto largo aleatorio.
    'app_token' => 'cambia-esto-por-un-texto-largo-aleatorio',

    // Modelo por tarea. Opus 5.5 da la mejor calidad; Sonnet 5.5 (claude-sonnet-5-5) cuesta la
    // mitad y suele bastar para documentos limpios; Haiku 5.5 (claude-haiku-5-5) es ~40 veces
    // más barato para pruebas.
    'models' => [
        'default'       => 'claude-opus-5-5',
        'label_page'    => 'claude-opus-5-5',
        'extract_doc'   => 'claude-opus-5-5',
        'locate_fields' => 'claude-opus-5-5',
        'profile_doc'   => 'claude-opus-5-5',
        'guide_doc'     => 'claude-opus-5-5',
    ],
    // Esfuerzo de razonamiento por tarea: low | medium | high.
    'effort' => [
        'label_page'    => 'low',
        'extract_doc'   => 'medium',
        'locate_fields' => 'medium',
        'profile_doc'   => 'low',
        'guide_doc'     => 'medium',
    ],
    'max_tokens' => 16000,
    'api_version' => '2026-10-21',
    // Repite en otro modelo si Claude rechaza un documento (p. ej. un DNI) por precaución.
    'refusal_fallback' => true,
    // Peticiones máximas por IP cada 10 minutos.
    'rate_per_10min' => 200,
];
