# SmartPDF v2

App Android (Kotlin + Jetpack Compose) para **rellenar y firmar cualquier PDF**: con
formulario (AcroForm) o plano. Sin formularios predefinidos ni campos fijos.

## Con IA o sin IA

La primera vez, al terminar la guía, la app pide elegir y lo recuerda. Con IA, comprueba la conexión antes de seguir. Se cambia después en Ajustes, y un indicador dice siempre cuál está activa.

- **Con IA:** hace falta una clave de Claude, ChatGPT o Grok (o un servidor propio). Son los pasos de abajo.
- **Sin IA:** nada sale del móvil. Se detectan los huecos de los PDF rellenables y planos, se escriben los
  valores a mano, se validan y se firma. En los PDF escaneados hay que añadir los huecos a mano, y los
  documentos aportados solo se guardan para consultarlos.

## Cómo funciona («lienzo vivo»)

1. **Abrir un PDF.** El PDF es la pantalla. Los huecos salen del propio PDF, sin IA:
   campos AcroForm, líneas «____», puntos, cajas y casillas dibujadas, etiquetas «Nombre:»
   seguidas de un hueco, y huecos de firma («Firma», «Fdo.», campos /Sig).
2. **Claude pone nombre a cada hueco.** Se le manda cada página con los huecos numerados
   («set-of-marks») y devuelve qué dato va, su formato y de quién es. Puede proponer huecos que
   el detector no vio. La persona puede corregir qué es cada campo, quitarlo o añadir uno nuevo
   manteniendo pulsado sobre la página. Lo corregido se recuerda por la huella del PDF.
   El PDF se abre sin esperar a la IA: los nombres van saliendo página a página y, después, qué casillas
   hacen falta. Lo que la persona escriba o corrija mientras tanto manda (`core/Reading.kt`). Los documentos
   que añada esperan a que los campos tengan nombre, para buscar en ellos con el mismo acierto.
3. **Añadir documentos** (DNI, recibos, escrituras… en PDF o foto). Antes se dice de qué tipo es (DNI, NIE,
   CIF…) y la lista de lo que falta se queda con lo de ese tipo (`core/DocKinds.kt`). Una llamada a Claude por
   documento, en paralelo. El cruce entre documentos se hace **en código** (`core/Merger.kt`):
   normaliza, valida DNI/NIE/CIF/IBAN, detecta conflictos y nunca pisa lo escrito a mano.
   Cada valor muestra de qué documento y página sale.
   Al revisar, el PDF se acerca y se centra en la celda, con la ficha debajo sin taparla
   (`core/Framing.kt`). Una casilla sin marcar no cuenta como pendiente (`core/Progress.kt`).
   **Qué casillas te tocan** (`core/Relevance.kt`). Según el trámite elegido y unas preguntas cortas, lo que no hace
   falta sale en gris y deja de contar; no se borra ni se esconde nada. Con IA, las reglas salen del propio PDF
   (`ai/GuideBuilder.kt`) y el código busca en su texto la frase en la que se apoyan. Sin IA hay fichas de
   algunos formularios oficiales (`core/Fichas.kt`), atadas a la versión exacta del PDF
   (el Modelo 145, del que circulan muchas copias, se reconoce por su texto). Sin frase comprobada ni
   ficha revisada, la casilla también sale en gris, pero avisando en ella. Algunas fichas traen además la documentación a
   aportar (EX-03, EX-07, EX-11 y nacionalidad), que cambia con las respuestas también sin IA.
   Con IA, la documentación que no aplica según las respuestas también se oculta, y se puede volver a ver.
4. **Firmar.** Vista previa con los datos puestos, huecos de firma sugeridos, «Firmar en todos»
   y colocación libre (mantener pulsado). Firma dibujada, escrita con el teclado o
   desde foto, iniciales (una a una o en todas las páginas de una vez) y fecha.
5. **Generar** el PDF final (aplanado), guardarlo en el móvil o compartirlo. Avisa antes si falta la firma o quedan datos.

Colores de estado: verde confirmado · azul escrito por ti · ámbar revisar · rojo vacío · gris no te hace falta.

## Estructura

```
app/src/main/java/com/mejoresiagratis/smartpdf/
  core/   modelo, normalización, validadores, cruce de datos, geometría de página (Kotlin puro)
  pdf/    análisis del PDF (PdfAnalyzer), relleno final (PdfFiller), render de páginas
  ai/     cliente del proxy, etiquetado de campos, extracción de documentos
  data/   ajustes y almacenamiento privado de los trámites
  sign/   lienzo de firma y procesado de firma desde foto
  ui/     pantallas: inicio, lienzo, firma, PDF listo
proxy/    proxy PHP para la API de Claude (la clave nunca va en la app)
```

## Conexión con Claude

Dos modos, en Ajustes:

- **Directo (recomendado para uso propio):** se pega la clave de la API de Anthropic; se guarda
  cifrada con el Android Keystore y la app llama a `api.anthropic.com` sin servidor intermedio.
  La clave nunca va dentro del APK.
- **Servidor:** sin clave en el móvil y con el servidor escrito en Ajustes, la app habla con `proxy/claude.php`, que se sube al servidor junto a
`claude.config.php` (copiado de `claude.config.example.php`, **no se sube al repo**). Ver
`proxy/README.md`. En la app: Ajustes → servidor y clave de la app → «Probar conexión».

## Cuánto tarda

En Ajustes, «Cuánto tarda la IA» enseña el tiempo de cada paso (`core/AiTimes.kt`). Se guarda solo en el móvil, sin
nombres de ficheros ni datos, y se puede copiar para comparar versiones. «Respuesta rápida» pide el mismo modelo
con prioridad, a un precio mayor; viene apagada. Una llamada rechazada por saturación se repite sola (`core/Retry.kt`).

## Compilar

`./gradlew assembleDebug` y las pruebas de la lógica, `./gradlew testDebugUnitTest`. El CI hace las dos cosas en cada PR.
