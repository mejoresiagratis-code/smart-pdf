# Proxy de Claude para SmartPDF v2

La app nunca lleva la clave de la API. Llama a `claude.php`, que añade la clave y fija modelo,
esfuerzo y límites.

## Instalar

1. Sube `claude.php` a la carpeta del servidor (por ejemplo `https://datingtrck.com/pdf/`).
2. Copia `claude.config.example.php` como `claude.config.php` en la misma carpeta y rellena
   `api_key` y `app_token`.
3. Protege el fichero de configuración. Con Apache, un `.htaccess` en esa carpeta:

   ```
   <Files "claude.config.php">
     Require all denied
   </Files>
   ```

4. Abre `https://tu-dominio/pdf/claude.php` en el navegador: debe responder `{"ok":true,"version":"2",...}`.
5. En la app: Ajustes → URL del proxy y Token del proxy (el mismo `app_token`).

## Tareas

| Tarea | Para qué | Contenido |
|---|---|---|
| `label_page` | Decir qué significa cada campo detectado en una página | Imagen de la página con los campos numerados + lista JSON |
| `locate_fields` | Encontrar campos en páginas escaneadas sin texto | Imagen de la página |
| `profile_doc` | Decir qué documento es y qué documentación hay que aportar | El PDF del formulario |
| `guide_doc` | Decir qué trámites permite el formulario y qué campos hacen falta en cada caso | El PDF del formulario + lista de campos |
| `extract_doc` | Buscar los datos de todos los campos en UN documento | Fotos o PDF del documento |

Cada respuesta es JSON validado contra el esquema que manda la app (`output_config.format`).

## Privacidad

- El proxy no guarda el contenido de las peticiones.
- La API de Anthropic no garantiza procesar en la UE: la app pide consentimiento antes de
  enviar documentos con datos personales.
