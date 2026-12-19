package com.mejoresiagratis.smartpdf.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.mejoresiagratis.smartpdf.R
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.mejoresiagratis.smartpdf.data.Settings
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel, state: UiState) {
    var showSettings by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var consent by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.openPdf(uri) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SmartPDF") },
                actions = {
                    IconButton(onClick = { vm.openHelp() }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, "Ayuda") }
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Ajustes") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.sessions.isEmpty()) {
                        Image(painterResource(R.drawable.ilus_empty_pdf), null, Modifier.fillMaxWidth().height(140.dp))
                    }
                    Text("Rellena y firma cualquier PDF", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Abre el formulario, Claude te dice qué va en cada hueco, añades tus documentos y él busca los datos. " +
                            "Tú revisas, corriges y firmas.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { if (vm.settings.consentAccepted) pick.launch(arrayOf("application/pdf")) else consent = true }, enabled = state.busy == null, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.PictureAsPdf, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Abrir un PDF")
                    }
                    if (state.busy != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(state.busy, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (state.sessions.isNotEmpty()) {
                Text("Trámites recientes", style = MaterialTheme.typography.titleMedium)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(state.sessions, key = { it.id }) { s ->
                        val total = s.schema.visible.size
                        val done = s.schema.visible.count { f -> s.values[f.id]?.let { !needsAttention(it) } == true }
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.openSession(s.id) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(s.pdfName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${DateFormat.getDateInstance(DateFormat.SHORT).format(Date(s.createdAt))} · $done/$total campos · ${s.docs.size} documentos",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { confirmDelete = s.id }) { Icon(Icons.Default.Delete, "Borrar") }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("¿Borrar el trámite?") },
            text = { Text("Se borran del móvil el PDF, los documentos aportados y los datos.") },
            confirmButton = { Button(onClick = { vm.deleteSession(id); confirmDelete = null }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancelar") } },
        )
    }
    if (showSettings) SettingsDialog(vm) { showSettings = false }
    if (consent) {
        AlertDialog(
            onDismissRequest = { consent = false },
            title = { Text("Cómo se usa la IA") },
            text = {
                Text(
                    "Para entender el formulario y buscar tus datos, las páginas del PDF y los documentos que añadas se envían " +
                        "a Claude (Anthropic). Anthropic no los usa para entrenar modelos. " +
                        "Las copias se guardan solo en este móvil y se borran al eliminar el trámite."
                )
            },
            confirmButton = {
                Button(onClick = { vm.settings.consentAccepted = true; consent = false; pick.launch(arrayOf("application/pdf")) }) { Text("Entendido") }
            },
            dismissButton = { TextButton(onClick = { consent = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun SettingsDialog(vm: MainViewModel, onClose: () -> Unit) {
    val st = vm.settings
    var key by remember { mutableStateOf("") }
    val hasKey = remember { st.direct }
    var url by remember { mutableStateOf(st.proxyUrl) }
    var token by remember { mutableStateOf(st.appToken) }
    var audit by remember { mutableStateOf(st.auditPage) }
    var ping by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Ajustes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Clave de la API de Anthropic", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(
                    key, { key = it },
                    label = { Text(if (hasKey) "Guardada (pega otra para cambiarla)" else "sk-ant-…") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                if (hasKey) TextButton(onClick = { st.apiKey = ""; ping = "Clave borrada: se usará el servidor" }) { Text("Borrar clave") }
                Text("Con clave, la app llama a Claude directamente. Sin clave, usa tu servidor:", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(url, { url = it }, label = { Text("Servidor (proxy)") }, placeholder = { Text(Settings.DEFAULT_PROXY) }, singleLine = true)
                OutlinedTextField(token, { token = it }, label = { Text("Clave de la app") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Añadir página de verificación al PDF", Modifier.weight(1f))
                    Switch(audit, { audit = it })
                }
                OutlinedButton(onClick = {
                    st.proxyUrl = url; st.appToken = token
                    if (key.isNotBlank()) st.apiKey = key
                    ping = "Probando…"
                    vm.ping { ping = it }
                }) { Text("Probar conexión") }
                ping?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(onClick = {
                st.proxyUrl = url; st.appToken = token; st.auditPage = audit
                if (key.isNotBlank()) st.apiKey = key
                onClose()
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoneScreen(vm: MainViewModel, state: UiState) {
    val ctx = LocalContext.current
    val out = state.output ?: return
    fun uri() = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", out)
    Scaffold(topBar = { TopAppBar(title = { Text("PDF listo") }) }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Image(painterResource(R.drawable.ilus_done), null, Modifier.fillMaxWidth().height(160.dp))
            Text(out.name, style = MaterialTheme.typography.titleMedium)
            state.outputNote?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Button(onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri())
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ctx.startActivity(Intent.createChooser(send, "Compartir PDF"))
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Share, null)
                Spacer(Modifier.width(8.dp))
                Text("Compartir")
            }
            OutlinedButton(onClick = {
                val view = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri(), "application/pdf")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { ctx.startActivity(view) }
            }, modifier = Modifier.fillMaxWidth()) { Text("Abrir") }
            TextButton(onClick = { vm.go(Screen.SIGN) }) { Text("Volver a la firma") }
            TextButton(onClick = { vm.go(Screen.HOME) }) { Text("Ir al inicio") }
        }
    }
}
