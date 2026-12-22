package com.mejoresiagratis.smartpdf.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mejoresiagratis.smartpdf.core.AiErrors
import com.mejoresiagratis.smartpdf.core.AiTime
import com.mejoresiagratis.smartpdf.core.AiTimes
import com.mejoresiagratis.smartpdf.core.DocStatus
import com.mejoresiagratis.smartpdf.core.Progress
import com.mejoresiagratis.smartpdf.core.Session
import com.mejoresiagratis.smartpdf.core.counted
import com.mejoresiagratis.smartpdf.ui.theme.AiAmber
import com.mejoresiagratis.smartpdf.ui.theme.Ink
import com.mejoresiagratis.smartpdf.ui.theme.SmartPdf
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
import androidx.compose.material.icons.filled.Download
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.painterResource
import com.mejoresiagratis.smartpdf.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.mejoresiagratis.smartpdf.data.AiMode
import com.mejoresiagratis.smartpdf.data.AiProvider
import com.mejoresiagratis.smartpdf.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel, state: UiState) {
    var showSettings by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var consent by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.openPdf(uri) }
    val open: () -> Unit = { if (!vm.needsConsent) pick.launch(arrayOf("application/pdf")) else consent = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Default.Description, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary) }
                        Spacer(Modifier.width(10.dp))
                        Text("SmartPDF", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold))
                    }
                },
                actions = {
                    IconButton(onClick = { vm.openHelp() }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, "Ayuda") }
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Ajustes") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "ai") { AiStatusChip(state.ai, vm.aiName, onClick = { showSettings = true }) }
            item(key = "hero") { Hero(busy = state.busy ?: state.reading.values.firstOrNull(), withAi = state.ai != AiStatus.OFF, onOpen = open) }
            if (state.sessions.isEmpty()) {
                item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painterResource(R.drawable.ilus_empty_pdf), null, Modifier.fillMaxWidth().height(150.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Aún no tienes trámites", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "También puedes abrir un PDF desde otra app con «Abrir con» o «Compartir».",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                item(key = "title") {
                    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
                        Text("Trámites recientes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text("${state.sessions.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(state.sessions, key = { it.id }) { s ->
                    SessionCard(s, onOpen = { vm.openSession(s.id) }, onDelete = { confirmDelete = s.id })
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
    if (consent) AiConsentDialog(vm) { ok ->
        consent = false
        if (ok) { vm.settings.consentAccepted = true; pick.launch(arrayOf("application/pdf")) }
    }
}

/** Aviso antes de mandar nada a la IA. Se repite al cambiar de proveedor. */
@Composable
fun AiConsentDialog(vm: MainViewModel, onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = { Text("Cómo se usa la IA") },
        text = {
            Text(
                "Para entender el formulario y buscar tus datos, las páginas del PDF y los documentos que añadas se envían " +
                    "a ${vm.aiName} (${vm.settings.provider.company}). " + privacyNote(vm.settings.provider) + " " +
                    "Las copias se guardan solo en este móvil y se borran al eliminar el trámite."
            )
        },
        confirmButton = { Button(onClick = { onAnswer(true) }) { Text("Entendido") } },
        dismissButton = { TextButton(onClick = { onAnswer(false) }) { Text("Cancelar") } },
    )
}

@Composable
private fun Hero(busy: String?, withAi: Boolean, onOpen: () -> Unit) {
    // La tinta oscura también en modo oscuro: encima va texto blanco, que sobre la clara no se lee.
    val ink = Ink
    Box(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(ink),
    ) {
        // Círculo de fondo y hoja con un hueco ámbar: la idea de la app en un vistazo
        Box(Modifier.align(Alignment.TopEnd).offset(x = 30.dp, y = (-20).dp).size(150.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)))
        Column(
            Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 22.dp).rotate(8f).size(width = 58.dp, height = 74.dp)
                .clip(RoundedCornerShape(8.dp)).background(Color.White).padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val line = Color(0xFFBFE0E1)
            Box(Modifier.fillMaxWidth().height(5.dp).clip(PillShape).background(line))
            Box(Modifier.fillMaxWidth(0.7f).height(5.dp).clip(PillShape).background(line))
            Box(Modifier.fillMaxWidth().height(10.dp).border(1.5.dp, AiAmber, RoundedCornerShape(3.dp)))
            Box(Modifier.fillMaxWidth(0.8f).height(5.dp).clip(PillShape).background(line))
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Rellena y firma\ncualquier PDF",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
            )
            Text(
                if (withAi) "La IA te dice qué va en cada hueco y busca los datos en tus documentos. Tú revisas y firmas."
                else "La app marca los huecos, tú escribes los datos y firmas. Nada sale de tu móvil.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFD6EEEF),
            )
            Spacer(Modifier.height(2.dp))
            Button(
                onClick = onOpen,
                enabled = busy == null,
                shape = PillShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = ink),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Icon(Icons.Default.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Abrir un PDF", style = MaterialTheme.typography.labelLarge)
            }
            if (busy != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = AiAmber, trackColor = Color.White.copy(alpha = 0.2f))
                Text(busy, style = MaterialTheme.typography.bodySmall, color = Color(0xFFD6EEEF))
            }
        }
    }
}

@Composable
private fun SessionCard(s: Session, onOpen: () -> Unit, onDelete: () -> Unit) {
    val progress = Progress.of(s.counted, s.values)
    val total = progress.total
    val done = progress.ready
    val reading = s.docs.count { it.status == DocStatus.READING || it.status == DocStatus.QUEUED }
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(s.createdAt))
    val (note, noteColor) = when {
        reading > 0 -> (if (reading == 1) "La IA está leyendo 1 documento" else "La IA está leyendo $reading documentos") to SmartPdf.fields.reviewText
        total > 0 && done == total -> "Todo listo · $date" to MaterialTheme.colorScheme.primary
        total > 0 -> "$done de $total listos · ${total - done} por mirar" to SmartPdf.fields.reviewText
        else -> date to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(
        onClick = onOpen,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(width = 44.dp, height = 52.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Text("PDF", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold), color = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(s.pdfName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (total > 0) ProgressSegments(done, progress.review, progress.empty)
                Text(note, style = MaterialTheme.typography.labelMedium, color = noteColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Borrar", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(vm: MainViewModel, onClose: () -> Unit) {
    val st = vm.settings
    var useAi by remember { mutableStateOf(st.aiMode == AiMode.AI) }
    var provider by remember { mutableStateOf(st.provider) }
    var key by remember(provider) { mutableStateOf("") }
    var hasKey by remember(provider) { mutableStateOf(st.hasKey(provider)) }
    var model by remember(provider) { mutableStateOf(st.modelFor(provider)) }
    var url by remember { mutableStateOf(st.proxyUrl) }
    var token by remember { mutableStateOf(st.appToken) }
    var audit by remember { mutableStateOf(st.auditPage) }
    var ping by remember { mutableStateOf<String?>(null) }
    // Si se cambia de IA vuelve a apagarse: la tarifa rápida se acepta para una en concreto.
    var fast by remember(provider) { mutableStateOf(provider == st.provider && st.fast) }
    var times by remember { mutableStateOf<List<AiTime>>(emptyList()) }
    LaunchedEffect(Unit) { times = withContext(Dispatchers.IO) { vm.times() } }
    val clipboard = LocalClipboardManager.current
    fun save() {
        st.proxyUrl = url; st.appToken = token; st.auditPage = audit
        st.provider = provider
        st.fast = fast
        if (key.isNotBlank()) st.setKey(provider, key)
        if (provider != AiProvider.CLAUDE) st.setModel(provider, model)
        st.aiMode = if (useAi) AiMode.AI else AiMode.MANUAL
        vm.refreshAi()
    }
    // Como en los ajustes del móvil: lo que cambias queda guardado al salir, sin un botón aparte.
    // Con una clave nueva u otra IA se comprueba la conexión y se avisa del resultado.
    val close = {
        val changed = useAi && (key.isNotBlank() || provider != st.provider)
        save()
        onClose()
        if (changed && st.aiOn) vm.checkConnection()
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Ajustes") },
                    navigationIcon = { IconButton(onClick = close) { Icon(Icons.Default.Close, "Guardar y cerrar") } },
                    actions = { TextButton(onClick = close) { Text("Listo", style = MaterialTheme.typography.labelLarge) } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
        ) { pad ->
            Column(
                Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SettingsSection("Usar IA", null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (useAi) "Activada. Lee el PDF y los documentos que añadas." else "Apagada. Detectas, rellenas y firmas a mano, y nada sale del móvil.",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        Switch(useAi, { useAi = it; ping = null })
                    }
                    val ready = hasKey || key.isNotBlank() || (provider == AiProvider.CLAUDE && (url.isNotBlank() || token.isNotBlank()))
                    if (useAi && !ready) Notice("Falta la clave de ${provider.label}. Hasta que la pongas, la app funciona sin IA.")
                }
                if (useAi) SettingsSection("Qué IA usar", "Todas leen el PDF y tus documentos. Cada una con su propia clave, guardada cifrada en este móvil.") {
                    ProviderPicker(provider, hasKey = st::hasKey, onPick = { provider = it; ping = null })
                    KeyField(provider, key, hasKey = hasKey, onChange = { key = it })
                    if (hasKey) TextButton(onClick = {
                        st.setKey(provider, ""); hasKey = false
                        ping = "Clave de ${provider.label} borrada"
                        vm.refreshAi()
                    }) { Text("Borrar clave") }
                    if (provider != AiProvider.CLAUDE) {
                        OutlinedTextField(
                            model, { model = it },
                            label = { Text("Modelo") },
                            supportingText = { Text("Cámbialo solo si ${provider.company} saca uno nuevo.") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (useAi && (provider != AiProvider.CLAUDE || hasKey || key.isNotBlank())) SettingsSection("Respuesta rápida", null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "El mismo modelo contesta antes, pero ${provider.company} cobra más: ${provider.fastPrice}. Apagada, pagas lo normal.",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        Switch(fast, { fast = it })
                    }
                }
                if (times.isNotEmpty()) SettingsSection("Cuánto tarda la IA", "Se apunta solo en este móvil: el paso, el modelo y el tiempo. Nada de tus documentos. Los tres primeros cuentan desde que eliges el PDF.") {
                    AiTimes.summary(times).forEach { line ->
                        Column {
                            Text(AiTimes.text(line), style = MaterialTheme.typography.bodyMedium)
                            Text("${line.version} · ${line.model}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row {
                        TextButton(onClick = { clipboard.setText(AnnotatedString(AiTimes.export(times))); ping = "Tiempos copiados" }) { Text("Copiar") }
                        TextButton(onClick = { vm.clearTimes(); times = emptyList() }) { Text("Borrar") }
                    }
                }
                if (useAi && provider == AiProvider.CLAUDE) SettingsSection("Servidor propio (opcional)", "Solo con Claude y si no hay clave guardada.") {
                    OutlinedTextField(url, { url = it }, label = { Text("Servidor (proxy)") }, placeholder = { Text(Settings.DEFAULT_PROXY) }, singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(token, { token = it }, label = { Text("Clave de la app") }, singleLine = true, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
                }
                SettingsSection("PDF final", null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Página de verificación", style = MaterialTheme.typography.titleSmall)
                            Text("Añade al final una hoja con la fecha, las páginas firmadas y la huella SHA-256 del original.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(audit, { audit = it })
                    }
                }
                if (useAi) TonalButton("Probar conexión", onClick = {
                    save()
                    hasKey = st.hasKey(provider)
                    key = "" // ya está guardada; al salir no se vuelve a comprobar
                    ping = "Probando…"
                    if (st.aiOn) vm.ping { text, ok -> ping = if (ok) "Conexión con ${provider.label} establecida" else AiErrors.explain(text) } else ping = "Falta la clave de ${provider.label}"
                }, modifier = Modifier.fillMaxWidth())
                ping?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Spacer(Modifier.navigationBarsPadding().imePadding().height(24.dp))
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, help: String?, content: @Composable () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            help?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoneScreen(vm: MainViewModel, state: UiState) {
    val ctx = LocalContext.current
    val out = state.output ?: return
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { target ->
        if (target != null) vm.saveCopy(target)
    }
    fun uri() = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", out)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { },
                navigationIcon = { IconButton(onClick = { vm.go(Screen.SIGN) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver a la firma") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(painterResource(R.drawable.ilus_done), null, Modifier.fillMaxWidth().height(180.dp))
            Text("Tu PDF está listo", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(out.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            state.outputNote?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = SmartPdf.fields.reviewText, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Guardar en el móvil", icon = Icons.Default.Download, onClick = { save.launch(out.name) }, modifier = Modifier.fillMaxWidth())
            TonalButton("Compartir", icon = Icons.Default.Share, modifier = Modifier.fillMaxWidth(), onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri())
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ctx.startActivity(Intent.createChooser(send, "Compartir PDF"))
            })
            TonalButton("Abrir", icon = Icons.Default.PictureAsPdf, modifier = Modifier.fillMaxWidth(), onClick = {
                val view = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri(), "application/pdf")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { ctx.startActivity(view) }
            })
            TextButton(onClick = { vm.go(Screen.HOME) }) { Text("Ir al inicio") }
        }
    }
}

/** Una frase sobre qué hace cada empresa con los datos que le manda la app. */
fun privacyNote(p: AiProvider): String = when (p) {
    AiProvider.CLAUDE -> "Anthropic no usa los datos de su API para entrenar modelos."
    AiProvider.OPENAI -> "OpenAI no usa por defecto los datos de su API para entrenar modelos, y la app le pide no guardarlos."
    AiProvider.GROK -> "Consulta en xAI cómo trata los datos que recibe su API."
}
