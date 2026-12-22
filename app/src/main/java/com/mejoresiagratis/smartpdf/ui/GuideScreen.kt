package com.mejoresiagratis.smartpdf.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mejoresiagratis.smartpdf.R

private data class GuideStep(@DrawableRes val image: Int, val title: String, val text: String)

private val STEPS = listOf(
    GuideStep(
        R.drawable.ilus_empty_pdf,
        "Abre cualquier PDF",
        "Un formulario oficial, un contrato o un PDF escaneado. La IA mira cada página y te marca los huecos que hay que rellenar.",
    ),
    GuideStep(
        R.drawable.ilus_add_documents,
        "Añade tus documentos",
        "DNI, recibos, escrituras… La IA busca en ellos los datos y los propone en cada hueco. Si dos documentos no coinciden, te avisa.",
    ),
    GuideStep(
        R.drawable.ilus_no_fields,
        "Revisa sobre el propio PDF",
        "Toca un hueco para ver su ficha y corregirlo; las casillas se marcan tocándolas. Lo que escribes tú nunca se sobrescribe. Mantén pulsado donde falte un hueco para añadirlo.",
    ),
    GuideStep(
        R.drawable.ilus_signature,
        "Firma donde quieras",
        "Crea tu firma a mano, escrita o con una foto. Colócala con una pulsación larga; puedes moverla o deshacer.",
    ),
    GuideStep(
        R.drawable.ilus_done,
        "Comparte el PDF listo",
        "Se genera un PDF nuevo, relleno y firmado. Tus copias se quedan solo en este móvil.",
    ),
)

/** Primer arranque: aún no se ha elegido con IA o sin IA, así que cuenta lo que vale para los dos caminos. */
private val STEPS_WELCOME = listOf(
    STEPS[0].copy(text = "Un formulario oficial, un contrato o un PDF escaneado. La app marca los huecos que hay que rellenar."),
    STEPS[2].copy(
        title = "Rellena sobre el propio PDF",
        text = "Toca un hueco y escribe el dato; las casillas se marcan tocándolas. Si usas la IA, busca tus datos en el DNI, recibos o escrituras que añadas y tú los revisas.",
    ),
    STEPS[3],
    STEPS[4],
)

/** Los mismos pasos sin IA: no se piden documentos, porque nadie los leería. */
private val STEPS_MANUAL = listOf(
    STEPS[0].copy(text = "Un formulario oficial o un contrato. La app marca los huecos que encuentra. Si el PDF es un escaneo, los añades tú manteniendo pulsado."),
    STEPS[2].copy(
        title = "Rellena sobre el propio PDF",
        text = "Toca un hueco y escribe el dato; las casillas se marcan tocándolas. La app comprueba DNI, NIE, CIF, IBAN y fechas. Mantén pulsado donde falte un hueco para añadirlo.",
    ),
    STEPS[3],
    STEPS[4],
)

private val TIPS_MANUAL = listOf(
    "Estás sin IA" to "Nada sale de tu móvil. Puedes activarla cuando quieras en Ajustes, con tu propia clave.",
    "Nombres raros" to "Sin IA, el nombre de un hueco sale del texto que tiene al lado. Cámbialo en su ficha, con «Editar qué es».",
    "Firma sin hueco" to "No hace falta que el PDF tenga sitio para la firma: mantén pulsado donde quieras ponerla.",
    "Documentos" to "Puedes adjuntar tus documentos para consultarlos mientras escribes. No se envían a nadie.",
)

private val TIPS = listOf(
    "Clave de la API" to "En Ajustes (rueda de arriba) eliges la IA (Claude, ChatGPT o Grok) y pegas su clave. Se guarda cifrada en el móvil y la app habla directamente con ella.",
    "Trabajar sin IA" to "En Ajustes puedes apagarla. La app sigue detectando huecos y firmando, pero los datos los escribes tú.",
    "Datos en ámbar" to "Son propuestas de la IA o datos que no cuadran entre documentos. Revísalos antes de firmar.",
    "Faltan huecos" to "Usa «Volver a leer los campos con IA» en el menú ⋮ del PDF, o mantén pulsado sobre la página para añadir uno a mano.",
    "Firma sin hueco" to "No hace falta que el PDF tenga sitio para la firma: mantén pulsado donde quieras ponerla.",
    "Privacidad" to "Las páginas y documentos se envían a la IA que elijas solo para leerlos. Al cambiar de IA, la app te vuelve a avisar. Al borrar un trámite se borra todo del móvil.",
)

/** Guía de bienvenida (primer arranque, paso a paso) o ficha de ayuda (todo en una página). */
@Composable
fun GuideScreen(guide: Guide, withAi: Boolean, choiceNext: Boolean, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    when (guide) {
        Guide.WELCOME -> WelcomeGuide(STEPS_WELCOME, choiceNext, onClose)
        Guide.HELP -> HelpSheet(if (withAi) STEPS else STEPS_MANUAL, if (withAi) TIPS else TIPS_MANUAL, onClose)
    }
}

@Composable
private fun WelcomeGuide(steps: List<GuideStep>, choiceNext: Boolean, onClose: () -> Unit) {
    var i by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[i]
    val last = i == steps.lastIndex
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (!last) TextButton(onClick = onClose) { Text("Saltar") }
            }
            Spacer(Modifier.weight(1f))
            Image(painterResource(step.image), null, Modifier.fillMaxWidth().height(200.dp))
            Spacer(Modifier.height(24.dp))
            Text(step.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                step.text,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                steps.indices.forEach { n ->
                    Box(
                        Modifier.size(8.dp).background(
                            if (n == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            CircleShape,
                        )
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (i > 0) TextButton(onClick = { i-- }) { Text("Atrás") }
                Spacer(Modifier.weight(1f))
                PrimaryButton(if (!last) "Siguiente" else if (choiceNext) "Elegir cómo empezar" else "Empezar", onClick = { if (last) onClose() else i++ })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HelpSheet(steps: List<GuideStep>, tips: List<Pair<String, String>>, onClose: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ayuda") },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Cerrar") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Cómo funciona", style = MaterialTheme.typography.titleMedium)
            steps.forEachIndexed { n, step ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(step.image), null, Modifier.size(width = 96.dp, height = 72.dp))
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${n + 1}. ${step.title}", style = MaterialTheme.typography.titleSmall)
                            Text(step.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("Consejos", style = MaterialTheme.typography.titleMedium)
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp)) {
                    tips.forEachIndexed { n, (title, text) ->
                        if (n > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp))
                        Text(title, style = MaterialTheme.typography.labelLarge)
                        Text(text, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
