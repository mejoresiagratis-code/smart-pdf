# Diseño SmartPDF v2

Identidad visual, recursos Android y ficha de Google Play. Todo está en esta carpeta para no chocar con el código de `app/` mientras se reconstruye.

## Marca
- **Símbolo:** documento con un campo relleno, una firma y una chispa ámbar (la IA).
- **Colores:** verde azulado `#0B5D63` (primario), `#084A4F` / `#0E6E75` (degradado del icono), `#5FC3C9` (primario en tema oscuro), `#E3F2F2` (fondos suaves), ámbar `#F2A33A` (acento IA y pendientes). Estados de campo: listo `#0B5D63`, revisar `#C46A00`, vacío `#B3261E`.
- **Tipografía:** Inter (texto) e Inter Display (titulares).

## Carpetas
| Carpeta | Contenido |
|---|---|
| `brand/` | SVG del icono: completo, círculo, squircle, monocromo, temático y versión Play |
| `android-res/` | Recursos listos para copiar a `app/src/main/res/` (misma estructura) |
| `illustrations/` | Ilustraciones de estados vacíos en SVG y PNG (versiones Android en `android-res/drawable/ilus_*.xml`) |
| `play/` | Icono 512, gráfico destacado 1024×500, 6 capturas 1080×1920, textos de la ficha (`ficha-google-play.md`) y plantillas HTML de las capturas |
| `_generador/` | Scripts que generan todo lo anterior (Python + Playwright) |

## Integrar en la app
1. Copiar `android-res/*` encima de `app/src/main/res/`. Sustituye `ic_launcher_foreground.xml` y los dos `mipmap-anydpi-v26/*.xml`, y añade fondo degradado, icono monocromo (iconos temáticos de Android 13+), colores, splash e ilustraciones.
2. Borrar `values/ic_launcher_background.xml` (el color antiguo): ahora el fondo es `drawable/ic_launcher_background.xml` y si quedan los dos el nombre choca.
3. Splash: añadir `androidx.core:core-splashscreen`, aplicar `Theme.SmartPDF.Splash` y llamar a `installSplashScreen()` (ver comentario en `values/splash.xml`).
4. Ilustraciones de estado vacío:
   - `ilus_empty_pdf`: inicio, «Abre un PDF para empezar»
   - `ilus_add_documents`: hoja de documentos vacía, «Añade tu DNI, un certificado del banco…»
   - `ilus_signature`: sin firma guardada, «Crea tu firma»
   - `ilus_done`: PDF firmado
   - `ilus_no_fields`: no se han encontrado campos o error de lectura

   En Compose: `Image(painterResource(R.drawable.ilus_empty_pdf), null, Modifier.width(240.dp))`.

## Regenerar
```
python3 design/_generador/icon.py salida/ && python3 design/_generador/illus.py salida/ && python3 design/_generador/play.py salida/
node design/_generador/shot.js salida/html/shot1.html captura-1.png 1080 1920
```
