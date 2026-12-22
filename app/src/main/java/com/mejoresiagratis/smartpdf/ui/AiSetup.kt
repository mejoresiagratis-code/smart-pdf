package com.mejoresiagratis.smartpdf.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mejoresiagratis.smartpdf.core.AiErrors
import com.mejoresiagratis.smartpdf.data.AiMode
import com.mejoresiagratis.smartpdf.data.AiProvider
import com.mejoresiagratis.smartpdf.ui.theme.SmartPdf

/**
 * Al terminar la guía, la primera vez: elegir con IA o sin IA. La elección se recuerda. No se puede cerrar sin elegir, porque de ello depende
 * si algo sale del móvil. Se puede cambiar después en Ajustes.
 */
@Composable
fun AiSetupDialog(vm: MainViewModel) {
    var withKey by rememberSaveable { mutableStateOf(false) }
    var connected by rememberSaveable { mutableStateOf(false) }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when {
                    connected -> ConnectedStep(vm)
                    withKey -> KeyStep(vm, onBack = { withKey = false }, onConnected = { connected = true })
                    else -> ChoiceStep(vm, onAi = { withKey = true })
                }
            }
        }
    }
}

@Composable
private fun ChoiceStep(vm: MainViewModel, onAi: () -> Unit) {
    Text("¿Cómo quieres usar SmartPDF?", style = MaterialTheme.typography.headlineMedium)
    Text(
        "Elige una opción para empezar. Puedes cambiarla cuando quieras en Ajustes.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    ChoiceCard(
        title = "Con IA",
        points = listOf(
            "Pone nombre a cada hueco, también en PDF escaneados.",
            "Te dice qué documentos necesitas y busca en ellos tus datos.",
            "Necesitas una clave de Claude, ChatGPT o Grok. El uso lo cobra esa empresa.",
        ),
    ) { PrimaryButton("Usar con IA", onClick = onAi, modifier = Modifier.fillMaxWidth()) }
    ChoiceCard(
        title = "Sin IA",
        points = listOf(
            "Detecta los huecos de los PDF rellenables y de la mayoría de los planos.",
            "En los escaneados, los añades tú. Los datos los escribes a mano.",
            "Firmas igual y nada sale de tu móvil.",
        ),
    ) { TonalButton("Rellenar y firmar sin IA", onClick = { vm.finishSetup(AiMode.MANUAL) }, modifier = Modifier.fillMaxWidth()) }
}

@Composable
private fun ChoiceCard(title: String, points: List<String>, action: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            points.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(2.dp))
            action()
        }
    }
}

@Composable
private fun KeyStep(vm: MainViewModel, onBack: () -> Unit, onConnected: () -> Unit) {
    val st = vm.settings
    val keyboard = LocalSoftwareKeyboardController.current
    var provider by remember { mutableStateOf(st.provider) }
    var key by remember(provider) { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var error by remember(provider) { mutableStateOf<String?>(null) }

    Text("Elige tu IA y pega la clave", style = MaterialTheme.typography.headlineMedium)
    Text(
        "La clave se guarda cifrada en este móvil. Al continuar se hace una prueba corta, sin enviar ningún documento.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    ProviderPicker(provider, hasKey = st::hasKey, onPick = { if (!checking) provider = it })
    KeyField(provider, key, hasKey = false, onChange = { key = it; error = null })
    if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let { Notice("No se ha podido conectar con ${provider.label}. $it") }
    PrimaryButton(
        if (checking) "Comprobando…" else "Comprobar y continuar",
        enabled = key.isNotBlank() && !checking,
        onClick = {
            // Hasta que termine la comprobación no se ha elegido nada: si se cierra la app, se vuelve a preguntar.
            st.aiMode = AiMode.UNSET
            st.provider = provider
            st.setKey(provider, key)
            keyboard?.hide() // para que se vea el resultado
            checking = true
            error = null
            vm.ping { text, ok ->
                checking = false
                if (ok) {
                    st.aiMode = AiMode.AI // ya está elegido, aunque se cierre la app sin tocar «Empezar»
                    onConnected()
                } else error = AiErrors.explain(text)
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    // Sin cobertura o con el servicio caído, la clave puede estar bien: no se bloquea a nadie por eso.
    if (error != null) TextButton(onClick = { vm.finishSetup(AiMode.AI, unchecked = true) }, modifier = Modifier.fillMaxWidth()) { Text("Continuar con esta clave") }
    TextButton(onClick = onBack, enabled = !checking, modifier = Modifier.fillMaxWidth()) { Text("Atrás") }
}

/** La conexión funciona: se dice claramente antes de cerrar. */
@Composable
private fun ConnectedStep(vm: MainViewModel) {
    Column(
        Modifier.fillMaxWidth().padding(top = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Icons.Default.CheckCircle, null, Modifier.size(88.dp), tint = SmartPdf.fields.ready)
        Text("Conexión establecida", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(
            "${vm.settings.provider.label} ha respondido y tu clave funciona. La app lo recordará; puedes cambiarlo en Ajustes.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        PrimaryButton("Empezar", onClick = { vm.finishSetup(AiMode.AI) }, modifier = Modifier.fillMaxWidth())
    }
}

/** Una fila por IA: el nombre cabe siempre entero y se ve cuál tiene ya clave. */
@Composable
fun ProviderPicker(selected: AiProvider, hasKey: (AiProvider) -> Boolean, onPick: (AiProvider) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AiProvider.entries.forEach { prov ->
            val on = prov == selected
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                border = BorderStroke(if (on) 1.5.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onPick(prov) }),
            ) {
                Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProviderBadge(prov)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(prov.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            prov.company + if (hasKey(prov)) " · clave guardada" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    RadioButton(selected = on, onClick = null, modifier = Modifier.padding(12.dp))
                }
            }
        }
    }
}

/**
 * Distintivo neutro con las iniciales. No son los logotipos: Anthropic y OpenAI piden autorización
 * previa para usarlos. Cuando la haya, basta con cambiar aquí el texto por la imagen oficial.
 */
@Composable
private fun ProviderBadge(prov: AiProvider) {
    val initials = when (prov) {
        AiProvider.CLAUDE -> "Cl"
        AiProvider.OPENAI -> "Ch"
        AiProvider.GROK -> "Gr"
    }
    Box(Modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        Text(initials, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onPrimary)
    }
}

/** Campo para la clave, con la dirección donde se crea a la vista y pulsable. */
@Composable
fun KeyField(provider: AiProvider, key: String, hasKey: Boolean, onChange: (String) -> Unit) {
    val links = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            key, onChange,
            label = { Text("Clave de ${provider.label}") },
            placeholder = { Text(provider.keyHint) },
            supportingText = { if (hasKey) Text("Ya hay una guardada. Pega otra para cambiarla.") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        Column(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = "Abrir en el navegador") { runCatching { links.openUri(provider.keyUrl) } }
                .padding(horizontal = 4.dp, vertical = 8.dp),
        ) {
            Text("¿No tienes clave? Créala en la web de ${provider.company}:", style = MaterialTheme.typography.bodySmall)
            Text(
                provider.keyUrl.removePrefix("https://"),
                style = MaterialTheme.typography.bodyMedium.copy(textDecoration = TextDecoration.Underline),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Si la IA se está usando o no. Siempre a la vista; al tocarlo se abren los ajustes. */
@Composable
fun AiStatusChip(status: AiStatus, aiName: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val f = SmartPdf.fields
    val (text, warn) = when (status) {
        AiStatus.ON -> "IA activa · $aiName" to false
        AiStatus.OFF -> "Sin IA · nada sale del móvil" to false
        AiStatus.NO_KEY -> "IA sin clave · toca para ponerla" to true
        AiStatus.FAILING -> "$aiName falló la última vez" to true
    }
    val on = status == AiStatus.ON
    val bg = if (warn) f.aiBg else if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val fg = if (warn) f.aiText else if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.clip(PillShape).background(bg).clickable(onClickLabel = "Ajustes de la IA", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (warn) f.review else if (on) f.ready else MaterialTheme.colorScheme.outline))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
