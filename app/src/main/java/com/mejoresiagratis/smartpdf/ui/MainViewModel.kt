package com.mejoresiagratis.smartpdf.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mejoresiagratis.smartpdf.SmartPdfApp
import com.mejoresiagratis.smartpdf.core.AiErrors
import com.mejoresiagratis.smartpdf.core.AiTime
import com.mejoresiagratis.smartpdf.core.AiTimes
import com.mejoresiagratis.smartpdf.core.Answer
import com.mejoresiagratis.smartpdf.core.Box
import com.mejoresiagratis.smartpdf.core.Candidate
import com.mejoresiagratis.smartpdf.core.DocKind
import com.mejoresiagratis.smartpdf.core.DocKinds
import com.mejoresiagratis.smartpdf.core.DocRules
import com.mejoresiagratis.smartpdf.core.DocStatus
import com.mejoresiagratis.smartpdf.core.Fichas
import com.mejoresiagratis.smartpdf.core.FieldSource
import com.mejoresiagratis.smartpdf.core.FieldType
import com.mejoresiagratis.smartpdf.core.FieldValue
import com.mejoresiagratis.smartpdf.core.FormField
import com.mejoresiagratis.smartpdf.core.FormGuide
import com.mejoresiagratis.smartpdf.core.FormSchema
import com.mejoresiagratis.smartpdf.core.FormSmarts
import com.mejoresiagratis.smartpdf.core.Initials
import com.mejoresiagratis.smartpdf.core.Match
import com.mejoresiagratis.smartpdf.core.Merger
import com.mejoresiagratis.smartpdf.core.Placement
import com.mejoresiagratis.smartpdf.core.Progress
import com.mejoresiagratis.smartpdf.core.Reading
import com.mejoresiagratis.smartpdf.core.Relevance
import com.mejoresiagratis.smartpdf.core.Session
import com.mejoresiagratis.smartpdf.core.SignSpot
import com.mejoresiagratis.smartpdf.core.SourceDoc
import com.mejoresiagratis.smartpdf.core.SpotKind
import com.mejoresiagratis.smartpdf.core.ValueStatus
import com.mejoresiagratis.smartpdf.core.counted
import com.mejoresiagratis.smartpdf.core.TextRepair
import com.mejoresiagratis.smartpdf.core.SignSpots
import com.mejoresiagratis.smartpdf.data.AiMode
import com.mejoresiagratis.smartpdf.pdf.Analysis
import com.mejoresiagratis.smartpdf.sign.SignatureData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class Screen { HOME, CANVAS, SIGN, DONE }

data class UiState(
    val screen: Screen = Screen.HOME,
    val sessions: List<Session> = emptyList(),
    val session: Session? = null,
    /** Texto de progreso mientras se abre un PDF o se genera el final. */
    val busy: String? = null,
    /** Lo que la IA está leyendo de cada trámite, por su id. No impide seguir trabajando en él. */
    val reading: Map<String, String> = emptyMap(),
    val message: String? = null,
    val signature: SignatureData? = null,
    val initials: SignatureData? = null,
    val output: File? = null,
    val outputNote: String? = null,
    /** Pasos de firma que se pueden deshacer. */
    val undoSteps: Int = 0,
    /** Guía visible: la de bienvenida (primer arranque) o la ficha de ayuda. */
    val guide: Guide? = null,
    /** Hay algo esperando a que la persona acepte el aviso de la IA. */
    val askConsent: Boolean = false,
    /** Si la IA se está usando o no, para enseñarlo siempre. */
    val ai: AiStatus = AiStatus.OFF,
    /** Primera entrada: hay que elegir con IA o sin IA antes de seguir. */
    val needsSetup: Boolean = false,
)

enum class AiStatus {
    /** La persona eligió trabajar sin IA. */
    OFF,
    /** Quiere usarla, pero no hay clave ni servidor. */
    NO_KEY,
    ON,
    /** Está activada, pero la última llamada falló. */
    FAILING,
}

enum class Guide { WELCOME, HELP }

/**
 * Un único ViewModel para toda la app: el estado de un trámite es uno solo y se guarda en disco
 * tras cada cambio, así que da igual en qué pantalla se esté.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val c = (app as SmartPdfApp).container
    val settings get() = c.settings

    /** Nombre del proveedor de IA elegido («Claude», «ChatGPT», «Grok»). */
    val aiName: String get() = c.proxy.providerName

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Serializa las escrituras del trámite (varios documentos terminan a la vez). */
    private val lock = Mutex()

    init {
        refreshAi()
        if (!settings.onboardingSeen) _state.update { it.copy(guide = Guide.WELCOME) }
        refreshSessions()
        loadSignatures()
    }

    fun refreshSessions() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { c.storage.list() }
            _state.update { it.copy(sessions = list) }
        }
    }

    // ------------------------------------------------------------------------------------
    // Con IA o sin IA
    // ------------------------------------------------------------------------------------

    /** Relee el estado de la IA después de tocar los ajustes. */
    fun refreshAi() {
        val status = when {
            settings.aiMode != AiMode.AI -> AiStatus.OFF
            settings.aiConfigured -> AiStatus.ON
            else -> AiStatus.NO_KEY
        }
        _state.update { it.copy(ai = status, needsSetup = settings.aiMode == AiMode.UNSET) }
    }

    /** Resultado de la última llamada: si falla, el indicador deja de decir que todo va bien. */
    private fun aiWorked(ok: Boolean) {
        if (settings.aiOn) _state.update { it.copy(ai = if (ok) AiStatus.ON else AiStatus.FAILING) }
    }

    /** PDF que llegó de otra app antes de elegir con IA o sin IA. */
    private var afterSetup: Uri? = null

    /** [unchecked]: sigue con una clave que no se pudo comprobar; el indicador lo dice. */
    fun finishSetup(mode: AiMode, unchecked: Boolean = false) {
        settings.aiMode = mode
        refreshAi()
        if (unchecked) aiWorked(false)
        val uri = afterSetup ?: return
        afterSetup = null
        openExternal(uri)
    }

    /** Falta que acepte el aviso antes de enviar nada. Sin IA no se envía nada, así que no hace falta. */
    val needsConsent: Boolean get() = settings.aiOn && !settings.consentAccepted

    fun openHelp() = _state.update { it.copy(guide = Guide.HELP) }
    fun closeGuide() {
        settings.onboardingSeen = true
        _state.update { it.copy(guide = null) }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }
    fun say(msg: String) = _state.update { it.copy(message = msg) }

    fun go(screen: Screen) {
        _state.update { it.copy(screen = screen) }
        if (screen == Screen.HOME) refreshSessions()
    }

    // ------------------------------------------------------------------------------------
    // Abrir un formulario
    // ------------------------------------------------------------------------------------

    /** Lo que se hará si la persona acepta el aviso. */
    private var afterConsent: (() -> Unit)? = null

    /** Nada sale hacia la IA sin haber aceptado antes el aviso del proveedor elegido. */
    private fun withConsent(action: () -> Unit) {
        if (!needsConsent) return action()
        afterConsent = action
        _state.update { it.copy(askConsent = true) }
    }

    fun answerConsent(accepted: Boolean) {
        val action = afterConsent
        afterConsent = null
        _state.update { it.copy(askConsent = false) }
        if (accepted) {
            settings.consentAccepted = true
            action?.invoke()
        }
    }

    /** PDF que llega desde otra app («Abrir con» o «Compartir»). */
    fun openExternal(uri: Uri) {
        if (settings.aiMode == AiMode.UNSET) afterSetup = uri
        else withConsent { openPdf(uri) }
    }

    fun openPdf(uri: Uri) {
        viewModelScope.launch {
            val start = System.nanoTime()
            _state.update { it.copy(busy = "Leyendo el PDF…") }
            try {
                val id = UUID.randomUUID().toString().take(8)
                val (file, name) = withContext(Dispatchers.IO) {
                    val dir = c.storage.sessionDir(id)
                    val (tmp, n) = c.storage.copyIn(uri, dir, "formulario.pdf")
                    val target = File(dir, "form.pdf")
                    tmp.renameTo(target)
                    target to n
                }
                val analysis = withContext(Dispatchers.Default) { c.analyzer.analyze(file) }
                val cached = withContext(Dispatchers.IO) { c.storage.loadSchema(analysis.schema.pdfHash) }?.takeIf { it.labeled || it.unread.isNotEmpty() }
                val useAi = settings.aiOn
                val schema = Fichas.apply(recheck(cached ?: analysis.schema, analysis.text), analysis.printed)
                val session = Session(
                    id = id,
                    pdfName = name,
                    pdfPath = file.absolutePath,
                    schema = schema,
                    values = FormSmarts.applyToday(schema.fillable, emptyMap(), today()),
                    spots = signSpots(schema, analysis.spots),
                    createdAt = System.currentTimeMillis(),
                )
                persist(session)
                undo.clear()
                _state.update { it.copy(session = session, screen = Screen.CANVAS, output = null, undoSteps = 0) }
                // Un PDF que se rellenó sin IA no se manda ahora por su cuenta: el lienzo ofrece hacerlo.
                val withAi = useAi && cached?.withoutAi != true
                // El PDF ya se ve. La IA sigue leyendo y lo que averigua va saliendo encima.
                if (withAi) readWithAi(session, analysis, needsLabels = cached?.labeled != true, needsProfile = cached?.profile == null, start = start)
                when {
                    !useAi && analysis.pagesWithoutText.isNotEmpty() -> say(scannedText(analysis.pagesWithoutText))
                    !useAi && analysis.words.isNotEmpty() && !TextRepair.legible(analysis.text) ->
                        say("El texto de este PDF no se puede leer, así que los campos salen sin nombre. Tócalos para rellenarlos, o usa la IA, que lo lee como imagen.")
                    analysis.isXfa -> say("Este PDF usa un formulario XFA: se rellenará dibujando el texto encima.")
                    schema.visible.isEmpty() && !(withAi && cached?.labeled != true) -> say(NO_FIELDS)
                    !useAi && schema.guide == null -> say("No conozco este formulario, así que no sé qué casillas te tocan: rellena las que necesites.")
                }
            } catch (e: Exception) {
                say("No se pudo abrir el PDF: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    /** Trámites cuyos campos se están nombrando. Termina cuando ya tienen nombre o ha fallado. */
    private val naming = HashMap<String, CompletableDeferred<Unit>>()

    private fun reading(id: String, text: String?) =
        _state.update { it.copy(reading = if (text == null) it.reading - id else it.reading + (id to text)) }

    private fun contextOf(a: Analysis) = a.words.filter { it.page == 0 && it.readable }.take(60).joinToString(" ") { it.text }

    /**
     * Lee con la IA un trámite que ya está abierto. Los nombres de los campos van saliendo página a página;
     * a la vez se averigua qué documento es y, en cuanto hay nombres, qué casillas hacen falta.
     */
    private fun readWithAi(s: Session, analysis: Analysis, needsLabels: Boolean, needsProfile: Boolean, start: Long) {
        val id = s.id
        val file = File(s.pdfPath)
        val context = contextOf(analysis)
        val sent = s.schema
        val named = CompletableDeferred<Unit>()
        naming[id] = named
        fun mark(step: String, ok: Boolean = true) = note(step, start, ok)
        mark(AiTimes.SHOWN)
        reading(id, "$aiName está leyendo el documento…")
        viewModelScope.launch {
            var allGood = true
            try {
                coroutineScope {
                    if (needsProfile) launch {
                        val profile = runCatching { c.profiler.profile(file, context) }.getOrNull()
                        if (profile == null) allGood = false
                        else change(id) { cur -> cur.copy(schema = Fichas.apply(cur.schema.copy(profile = profile), analysis.printed)) }
                    }
                    if (needsLabels && (sent.fields.isNotEmpty() || analysis.pagesWithoutText.isNotEmpty())) {
                        val failed = readNames(id, file, sent, analysis, context)
                        if (failed == null || failed.isNotEmpty()) allGood = false
                        mark(AiTimes.NAMED, ok = failed?.isEmpty() == true)
                    }
                    named.complete(Unit)
                    val now = sessionOf(id)?.schema
                    if (now != null && now.guide == null && now.labeled) {
                        reading(id, "$aiName está viendo qué casillas hacen falta. Puedes seguir mientras tanto.")
                        val g = aiGuide(file, now, analysis.text)
                        if (g == null) allGood = false
                        else change(id) { cur -> if (cur.schema.guide == null) cur.copy(schema = cur.schema.copy(guide = g)) else cur }
                    }
                }
                sessionOf(id)?.schema?.let { done ->
                    if (done.labeled || done.profile != null) withContext(Dispatchers.IO) { runCatching { c.storage.saveSchema(done) } }
                }
                mark(AiTimes.ALL, ok = allGood)
                if (_state.value.session?.id == id) findDocRules()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                say("La IA no pudo terminar de leer el PDF: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                named.complete(Unit)
                naming.remove(id)
                reading(id, null)
            }
        }
    }

    /** Nombra los campos y los va poniendo en el trámite. Devuelve las páginas que fallaron; null si fallaron todas. */
    private suspend fun readNames(id: String, file: File, sent: FormSchema, analysis: Analysis, context: String): Set<Int>? {
        val here = { _state.value.session?.id == id }
        val result = runCatching {
            c.labeler.label(file, sent, analysis.pagesWithoutText, context, sent.unread.ifEmpty { null }) { p ->
                reading(id, "$aiName está leyendo los campos… página ${p.done} de ${p.total}")
                val read = p.fields ?: return@label
                change(id) { cur ->
                    val fields = Reading.put(cur.schema.fields, sent.fields, read)
                    val schema = Fichas.apply(cur.schema.copy(fields = fields, aiSpots = cur.schema.aiSpots + p.spots), analysis.printed)
                    cur.copy(
                        schema = schema,
                        values = smartMerge(schema, matchesOf(cur), Reading.values(cur.schema.fields, schema.fields, cur.values)),
                        spots = signSpots(schema, analysis.spots),
                    )
                }
            }
        }.getOrElse { e ->
            aiWorked(false)
            if (here()) say("No se pudo usar la IA (${e.message}). Puedes nombrar los campos a mano.")
            return null
        }
        val failed = result.failedPages
        aiWorked(failed.isEmpty())
        change(id) { it.copy(schema = it.schema.copy(labeled = failed.isEmpty(), unread = failed)) }
        // Se guarda ya: si se cierra la app durante lo que queda, esto no hay que volver a pedirlo.
        sessionOf(id)?.schema?.let { withContext(Dispatchers.IO) { runCatching { c.storage.saveSchema(it) } } }
        if (here()) {
            if (failed.isNotEmpty()) say(failedPagesText(failed))
            else if (sessionOf(id)?.schema?.visible?.isEmpty() == true) say(NO_FIELDS)
        }
        return failed
    }

    private fun note(step: String, start: Long, ok: Boolean) {
        val ms = (System.nanoTime() - start) / 1_000_000
        val model = settings.modelFor(settings.provider)
        viewModelScope.launch(Dispatchers.IO) { c.storage.addTime(AiTime(step = step, ms = ms, model = model, ok = ok, fast = settings.fast)) }
    }

    fun times(): List<AiTime> = c.storage.times()
    fun clearTimes() = c.storage.clearTimes()

    fun openSession(id: String) {
        viewModelScope.launch {
            // Con el cerrojo, para no perder lo que la IA esté apuntando en él en ese momento.
            val s = lock.withLock {
                withContext(Dispatchers.IO) { c.storage.load(id) }?.also { s ->
                    undo.clear()
                    // Las fichas mejoran con cada versión: se usa la de ahora, no la que se guardó.
                    _state.update { it.copy(session = s.copy(schema = Fichas.apply(s.schema)), screen = Screen.CANVAS, output = null, undoSteps = 0) }
                }
            } ?: return@launch say("No se encontró el trámite")
            findDocRules()
            refreshFromPdf(s)
        }
    }

    fun deleteSession(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.storage.delete(id) }
            if (_state.value.session?.id == id) _state.update { it.copy(session = null) }
            refreshSessions()
        }
    }

    /** Vuelve a pedir a Claude el significado de los campos (p. ej. tras configurar el proxy). */
    fun relabel() {
        if (settings.aiOn) withConsent { doRelabel() }
    }

    private fun doRelabel() {
        val s = _state.value.session ?: return
        if (s.id in _state.value.reading) return say("$aiName ya está leyendo este PDF.")
        val named = CompletableDeferred<Unit>()
        naming[s.id] = named
        reading(s.id, "$aiName está leyendo los campos…")
        viewModelScope.launch {
            try {
                val file = File(s.pdfPath)
                val analysis = withContext(Dispatchers.Default) { c.analyzer.analyze(file) }
                val context = contextOf(analysis)
                // Si la otra vez solo fallaron algunas páginas, se piden esas y las demás se quedan como están.
                val only = s.schema.unread.takeIf { !s.schema.labeled && it.isNotEmpty() }
                val (result, profile) = coroutineScope {
                    val prof = async { s.schema.profile ?: runCatching { c.profiler.profile(file, context) }.getOrNull() }
                    c.labeler.label(file, analysis.schema, analysis.pagesWithoutText, context, only) { p ->
                        reading(s.id, "$aiName está leyendo los campos… página ${p.done} de ${p.total}")
                    } to prof.await()
                }
                aiWorked(result.failedPages.isEmpty())
                val failed = result.failedPages
                if (failed.isNotEmpty()) say(failedPagesText(failed))
                val before = sessionOf(s.id)?.schema?.guide
                change(s.id) { cur ->
                    // Las páginas que fallan esta vez, o que no se han pedido, conservan lo que ya se sabía de ellas.
                    val keep = { page: Int -> page in failed || (only != null && page !in only) }
                    val kept = cur.schema.fields.filter { it.source != FieldSource.USER && keep(it.box.page) }
                    val keepUser = cur.schema.fields.filter { it.source == FieldSource.USER }
                    val mine = keepUser.map { it.id }.toSet()
                    val schema = Fichas.apply(
                        result.schema.copy(
                            fields = result.schema.fields.filter { !keep(it.box.page) && it.id !in mine } + kept + keepUser,
                            aiSpots = result.schema.aiSpots + cur.schema.aiSpots.filter { keep(it.box.page) },
                            profile = profile,
                        ),
                        analysis.printed,
                    )
                    cur.copy(schema = schema, values = smartMerge(schema, matchesOf(cur), cur.values), spots = signSpots(schema, analysis.spots))
                }
                named.complete(Unit)
                val now = sessionOf(s.id)?.schema
                if (now != null && now.guide == null) {
                    reading(s.id, "$aiName está viendo qué casillas hacen falta. Puedes seguir mientras tanto.")
                    aiGuide(file, now, analysis.text)?.let { g -> change(s.id) { it.copy(schema = it.schema.copy(guide = g)) } }
                }
                // Con otras preguntas, las respuestas de antes ya no valen.
                change(s.id) { if (it.schema.guide?.questions == before?.questions) it else it.copy(answers = emptyMap()) }
                sessionOf(s.id)?.schema?.let { withContext(Dispatchers.IO) { c.storage.saveSchema(it) } }
                if (_state.value.session?.id == s.id) findDocRules()
            } catch (e: Exception) {
                aiWorked(false)
                say("No se pudo etiquetar: ${e.message}")
            } finally {
                named.complete(Unit)
                naming.remove(s.id)
                reading(s.id, null)
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // Qué casillas hacen falta
    // ------------------------------------------------------------------------------------

    /** null si no se pudo: el lienzo ofrece intentarlo otra vez. */
    private suspend fun aiGuide(file: File, schema: FormSchema, pdfText: String): FormGuide? =
        runCatching { c.guides.build(file, schema.fillable, pdfText) }.getOrNull()

    /** Vuelve a buscar en el PDF las frases que no se encontraron. No llama a la IA. */
    private fun recheck(schema: FormSchema, pdfText: String): FormSchema =
        schema.guide?.let { schema.copy(guide = Relevance.verify(it, pdfText)) } ?: schema

    /**
     * Pone al día un trámite guardado con lo que esta versión lee mejor del PDF: las frases, los huecos
     * de firma y, si no tenía preguntas, la ficha. No llama a la IA ni toca lo que se ha rellenado.
     */
    private suspend fun refreshFromPdf(s: Session) {
        val analysis = withContext(Dispatchers.Default) { runCatching { c.analyzer.analyze(File(s.pdfPath)) }.getOrNull() } ?: return
        mutateNow { cur ->
            if (cur.id != s.id) return@mutateNow cur
            val schema = when {
                Fichas.find(cur.schema.pdfHash) != null -> cur.schema
                cur.schema.guide == null -> Fichas.apply(cur.schema, analysis.printed)
                else -> recheck(cur.schema, analysis.text)
            }
            cur.copy(schema = schema, spots = signSpots(schema, analysis.spots))
        }
    }

    /** Para los trámites que se abrieron antes de que la app supiera hacer esto. */
    fun findGuide() {
        if (settings.aiOn) withConsent { doFindGuide() }
    }

    private fun doFindGuide() {
        val s = _state.value.session ?: return
        if (s.id in _state.value.reading) return
        reading(s.id, "$aiName está viendo qué casillas hacen falta. Puedes seguir mientras tanto.")
        viewModelScope.launch {
            try {
                val file = File(s.pdfPath)
                val text = withContext(Dispatchers.Default) { c.analyzer.analyze(file) }.text
                val guide = c.guides.build(file, s.schema.fillable, text)
                aiWorked(true)
                if (guide.questions.isEmpty()) say("Este formulario no dice que haya casillas solo para algunos casos.")
                change(s.id) { it.copy(schema = it.schema.copy(guide = guide), answers = emptyMap()) }
                if (_state.value.session?.id == s.id) {
                    rememberSchema()
                    findDocRules()
                }
            } catch (e: Exception) {
                aiWorked(false)
                say("No se pudo ver qué casillas hacen falta: ${e.message}")
            } finally {
                reading(s.id, null)
            }
        }
    }

    /**
     * Averigua en segundo plano qué documentación depende de las preguntas. Solo con la IA activa y
     * el aviso aceptado. Si falla, se sigue pidiendo todo y se reintenta al volver a abrir.
     */
    private fun findDocRules() {
        val s = _state.value.session ?: return
        val questions = s.schema.guide?.questions ?: return
        val profile = s.schema.profile ?: return
        if (!settings.aiOn || needsConsent || profile.requiredDocs.isEmpty()) return
        if (s.schema.docRules?.questions == questions) return
        viewModelScope.launch {
            val rules = runCatching { c.guides.docRules(profile, questions) }.getOrNull() ?: return@launch
            var saved = false
            mutateNow { cur ->
                // Mientras tanto se pudo abrir otro trámite o cambiar las preguntas.
                if (cur.id != s.id || cur.schema.guide?.questions != questions || cur.schema.profile != profile) cur
                else {
                    saved = true
                    cur.copy(
                        schema = cur.schema.copy(docRules = rules),
                        answers = cur.answers.filterKeys { !it.startsWith(DocRules.EXTRA_ID) },
                    )
                }
            }
            if (saved) rememberSchema()
        }
    }

    fun answer(questionId: String, value: Answer) = mutate { s ->
        val g = s.schema.guide ?: return@mutate s
        s.copy(answers = Relevance.answer(g, s.answers, questionId, value))
    }

    private fun scannedText(pages: List<Int>): String {
        val list = pages.sorted().joinToString(", ") { "${it + 1}" }
        return (if (pages.size == 1) "La página $list es una imagen escaneada" else "Las páginas $list son imágenes escaneadas") +
            ". Sin IA no se detectan sus huecos: mantén pulsado donde quieras escribir."
    }

    private fun failedPagesText(pages: Set<Int>): String {
        val list = pages.sorted().joinToString(", ") { "${it + 1}" }
        return (if (pages.size == 1) "$aiName no pudo leer la página $list" else "$aiName no pudo leer las páginas $list") +
            ". Puedes nombrar sus campos a mano o usar «Volver a leer los campos con IA» en el menú ⋮."
    }

    /** Cruza los documentos y vuelve a poner la fecha de hoy donde se pide y sigue vacía. */
    private fun smartMerge(schema: FormSchema, matches: List<Match>, prev: Map<String, FieldValue>): Map<String, FieldValue> =
        // Lo que la persona escribiera en un hueco de la oficina se conserva, pero ahí no se propone nada.
        schema.visible.filter { it.office }.mapNotNull { f -> prev[f.id]?.let { f.id to it } }.toMap() +
            FormSmarts.applyToday(schema.fillable, Merger.merge(schema.fillable, matches, prev), today())

    /** Huecos de firma: los del PDF, los que ve la IA y, si falta, uno junto a cada fecha de firma. */
    private fun signSpots(schema: FormSchema, fromPdf: List<SignSpot>): List<SignSpot> {
        val all = SignSpots.clean(fromPdf + schema.aiSpots, schema.visible)
        return SignSpots.clean(all + FormSmarts.signSpotsNearDates(schema.fillable, all, schema.pageSizes), schema.visible)
    }

    private fun today(): FormSmarts.Ymd {
        val cal = java.util.Calendar.getInstance()
        return FormSmarts.Ymd(cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH))
    }

    // ------------------------------------------------------------------------------------
    // Campos
    // ------------------------------------------------------------------------------------

    fun updateField(f: FormField) {
        mutate { s ->
            val fields = s.schema.fields.map { if (it.id == f.id) f else it }
            s.copy(schema = s.schema.copy(fields = fields))
        }
        rememberSchema()
    }

    fun removeField(f: FormField) {
        mutate { s ->
            val fields = if (f.source == FieldSource.USER) s.schema.fields.filter { it.id != f.id }
            else s.schema.fields.map { if (it.id == f.id) it.copy(hidden = true) else it }
            s.copy(schema = s.schema.copy(fields = fields), values = s.values - f.id)
        }
        rememberSchema()
    }

    fun restoreField(f: FormField) = updateField(f.copy(hidden = false))

    /** Hueco nuevo dibujado por la persona. Devuelve el campo para abrir su ficha. */
    fun addField(box: Box): FormField {
        val f = FormField(
            id = "u" + System.currentTimeMillis().toString().takeLast(7),
            box = box,
            type = if (box.w < 22f && box.h < 22f) FieldType.CHECKBOX else FieldType.TEXT,
            label = "Campo nuevo",
            source = FieldSource.USER,
        )
        mutate { s -> s.copy(schema = s.schema.copy(fields = s.schema.fields + f)) }
        rememberSchema()
        return f
    }

    private fun rememberSchema() {
        val schema = _state.value.session?.schema ?: return
        viewModelScope.launch(Dispatchers.IO) { runCatching { c.storage.saveSchema(schema.copy(labeled = schema.unread.isEmpty(), withoutAi = schema.withoutAi || !schema.labeled)) } }
    }

    // ------------------------------------------------------------------------------------
    // Valores
    // ------------------------------------------------------------------------------------

    fun setValue(f: FormField, value: String) {
        mutate { s ->
            val values = s.values.toMutableMap()
            values.putAll(FormSmarts.setLinked(s.schema.fillable, values, f, value))
            if (f.type == FieldType.RADIO && Merger.truthy(value) && f.group.isNotBlank()) {
                s.schema.fields.filter { it.type == FieldType.RADIO && it.group == f.group && it.id != f.id }
                    .forEach { other -> values[other.id] = Merger.manual(other, "", values[other.id]) }
            }
            s.copy(values = values)
        }
    }

    /** Se queda vacío a propósito, igual que sus campos enlazados. */
    fun leaveBlank(f: FormField) = mutate { s ->
        val all = listOf(f) + FormSmarts.linked(s.schema.fillable, f)
        s.copy(values = s.values + all.map { it.id to Merger.leaveBlank(it, s.values[it.id]) })
    }

    /** Da por terminados todos los campos que siguen vacíos. */
    fun leaveAllBlank() = mutate { s ->
        val empty = s.counted.filter { Progress.isPending(it, valueOf(s, it.id)) && valueOf(s, it.id).status == ValueStatus.EMPTY }
        s.copy(values = s.values + empty.map { it.id to Merger.leaveBlank(it, s.values[it.id]) })
    }

    fun pickCandidate(f: FormField, cand: Candidate) = setValue(f, cand.value)

    // ------------------------------------------------------------------------------------
    // Documentos aportados
    // ------------------------------------------------------------------------------------

    /** Con qué se identifica quien rellena. Volver a tocar el elegido lo quita. */
    fun setIdKind(kind: DocKind?) = mutate { it.copy(idKind = kind) }

    /** Corrige el tipo de un documento ya añadido. */
    fun setDocKind(id: String, kind: DocKind) = mutate { s ->
        s.copy(docs = s.docs.map { if (it.id == id) it.copy(kind = kind, kindWarning = DocKinds.mismatch(kind, it.docType)) else it })
    }

    /** Añade documentos del tipo que dijo la persona. Con IA se leen; sin IA solo se guardan para consultarlos. */
    fun addDocs(uris: List<Uri>, kind: DocKind, forNeed: String = "") {
        val s = _state.value.session ?: return
        if (uris.isEmpty()) return
        val useAi = settings.aiOn
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        val (file, name) = c.storage.copyIn(uri, File(c.storage.sessionDir(s.id), "docs"), "documento")
                        SourceDoc(
                            id = "d" + UUID.randomUUID().toString().take(6),
                            name = name,
                            path = file.absolutePath,
                            mime = c.storage.mimeOf(uri, name),
                            status = if (useAi) DocStatus.QUEUED else DocStatus.KEPT,
                            kind = kind,
                            forNeed = forNeed,
                        )
                    }.getOrNull()
                }
            }
            if (added.size < uris.size) say("Algún fichero no se pudo copiar")
            change(s.id) { it.copy(docs = it.docs + added) }
            if (!useAi) return@launch
            // Sin saber qué es cada campo, la IA buscaría peor en el documento: se espera a los nombres.
            naming[s.id]?.await()
            val sem = Semaphore(3)
            added.forEach { d -> launch { sem.withPermit { extract(s.id, d.id) } } }
        }
    }

    fun retryDoc(id: String) {
        val sid = _state.value.session?.id ?: return
        if (settings.aiOn) withConsent {
            viewModelScope.launch {
                naming[sid]?.await()
                extract(sid, id)
            }
        }
    }

    fun removeDoc(id: String) {
        val path = _state.value.session?.docs?.firstOrNull { it.id == id }?.path
        mutate { s ->
            val docs = s.docs.filter { it.id != id }
            val matches = matchesOf(s).filter { it.docId != id }
            s.copy(docs = docs, values = smartMerge(s.schema, matches, s.values.filterValues { it.status == ValueStatus.MANUAL }))
        }
        if (path != null) viewModelScope.launch(Dispatchers.IO) { runCatching { File(path).delete() } }
    }

    private suspend fun extract(sessionId: String, docId: String) {
        val session = sessionOf(sessionId) ?: return
        val doc = session.docs.firstOrNull { it.id == docId } ?: return
        val fields = session.schema.fillable
        change(sessionId) { s -> s.copy(docs = s.docs.map { if (it.id == docId) it.copy(status = DocStatus.READING, error = null) else it }) }
        try {
            val r = c.extractor.extract(doc, fields)
            aiWorked(true)
            change(sessionId) { s ->
                if (s.docs.none { it.id == docId }) return@change s // lo ha quitado mientras se leía
                val others = matchesOf(s).filter { it.docId != docId }
                val all = others + r.matches
                s.copy(
                    docs = s.docs.map {
                        if (it.id == docId) it.copy(status = DocStatus.DONE, docType = r.docType, kindWarning = DocKinds.mismatch(it.kind, r.docType), found = r.matches.map { m -> m.fieldId }.distinct().size) else it
                    },
                    values = smartMerge(s.schema, all, s.values),
                )
            }
        } catch (e: Exception) {
            aiWorked(false)
            change(sessionId) { s ->
                s.copy(docs = s.docs.map { if (it.id == docId) it.copy(status = DocStatus.ERROR, error = e.message ?: "Error") else it })
            }
        }
    }

    /** Las coincidencias ya conocidas se reconstruyen de las evidencias guardadas en cada valor. */
    private fun matchesOf(s: Session): List<Match> = s.values.values.flatMap { v ->
        v.candidates.flatMap { cand ->
            cand.evidences.map { e -> Match(v.fieldId, e.raw, e.docId, e.docName, e.page, e.quote, e.confidence) }
        }
    }.distinct()

    // ------------------------------------------------------------------------------------
    // Firma
    // ------------------------------------------------------------------------------------

    private fun loadSignatures() {
        viewModelScope.launch(Dispatchers.IO) {
            val sig = readSig(c.storage.signatureFile)
            val ini = readSig(c.storage.initialsFile)
            _state.update { it.copy(signature = sig, initials = ini) }
        }
    }

    private fun readSig(f: File): SignatureData? {
        if (!f.exists()) return null
        val bytes = f.readBytes()
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        val ar = if (o.outWidth > 0) o.outHeight.toFloat() / o.outWidth else 0.4f
        return SignatureData(bytes, ar)
    }

    fun saveSignature(data: SignatureData, initials: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            (if (initials) c.storage.initialsFile else c.storage.signatureFile).writeBytes(data.pngBytes)
            _state.update { if (initials) it.copy(initials = data) else it.copy(signature = data) }
        }
    }

    private val undo = ArrayDeque<List<Placement>>()

    private fun pushUndo() {
        val cur = _state.value.session?.placements ?: return
        undo.addLast(cur)
        if (undo.size > 50) undo.removeFirst()
        _state.update { it.copy(undoSteps = undo.size) }
    }

    fun undoPlacement() {
        val prev = undo.removeLastOrNull() ?: return
        _state.update { it.copy(undoSteps = undo.size) }
        mutate { it.copy(placements = prev) }
    }

    fun addPlacement(box: Box, kind: SpotKind) {
        pushUndo()
        val text = if (kind == SpotKind.DATE) SimpleDateFormat("dd/MM/yyyy", Locale("es", "ES")).format(Date()) else ""
        mutate { s -> s.copy(placements = s.placements + Placement("p" + UUID.randomUUID().toString().take(6), box, kind, text)) }
    }

    /** «Firmar en todos»: una firma en cada hueco sugerido que no tenga ya una y no sea de otra persona. */
    fun signAllSpots() {
        pushUndo()
        mutate { s ->
            val add = s.spots.filter { sp -> !sp.other && s.placements.none { PdfOverlap.near(it.box, sp.box) } }.map { sp ->
                val text = if (sp.kind == SpotKind.DATE) SimpleDateFormat("dd/MM/yyyy", Locale("es", "ES")).format(Date()) else ""
                Placement("p" + UUID.randomUUID().toString().take(6), sp.box, sp.kind, text)
            }
            s.copy(placements = s.placements + add)
        }
    }

    /** Iniciales en todas las páginas que aún no las tengan. Se deshace de una vez. */
    fun initialsOnEveryPage(initials: SignatureData) {
        val s = _state.value.session ?: return
        val (w, h) = defaultSize(SpotKind.INITIALS, initials)
        val boxes = Initials.everyPage(s.schema.pageSizes, s.placements, s.spots, s.schema.visible.map { it.box }, w, h)
        if (boxes.isEmpty()) { say("Todas las páginas tienen ya tus iniciales"); return }
        pushUndo()
        mutate { cur ->
            cur.copy(placements = cur.placements + boxes.map { Placement("p" + UUID.randomUUID().toString().take(6), it, SpotKind.INITIALS) })
        }
        say(if (boxes.size == 1) "Iniciales puestas en 1 página" else "Iniciales puestas en ${boxes.size} páginas")
    }

    fun movePlacement(id: String, box: Box) { pushUndo(); mutateMove(id, box) }
    private fun mutateMove(id: String, box: Box) = mutate { s -> s.copy(placements = s.placements.map { if (it.id == id) it.copy(box = box) else it }) }
    fun removePlacement(id: String) { pushUndo(); mutateRemove(id) }
    private fun mutateRemove(id: String) = mutate { s -> s.copy(placements = s.placements.filter { it.id != id }) }

    fun generate() {
        val s = _state.value.session ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Generando el PDF final…") }
            try {
                val st = _state.value
                val out = File(c.storage.outputDir, s.pdfName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").take(60) + "_firmado.pdf")
                val r = withContext(Dispatchers.IO) {
                    c.filler.generate(
                        source = File(s.pdfPath),
                        schema = s.schema,
                        values = s.values,
                        signaturePng = st.signature?.pngBytes,
                        initialsPng = st.initials?.pngBytes,
                        placements = s.placements,
                        output = out,
                        flatten = true,
                        auditPage = c.settings.auditPage,
                    )
                }
                val note = buildString {
                    append("${r.filled} campos rellenados")
                    if (r.failed.isNotEmpty()) append(". No se pudo escribir: ${r.failed.joinToString(", ")}")
                }
                _state.update { it.copy(output = out, outputNote = note, screen = Screen.DONE) }
            } catch (e: Exception) {
                say("No se pudo generar el PDF: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    /** Copia el PDF final donde haya elegido la persona (Descargas, Drive…). */
    fun saveCopy(target: Uri) {
        val out = _state.value.output ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = getApplication<Application>().contentResolver.openOutputStream(target, "wt") ?: error("sin acceso")
                    stream.use { o -> out.inputStream().use { it.copyTo(o) } }
                }.isSuccess
            }
            say(if (ok) "PDF guardado" else "No se pudo guardar el PDF. Prueba en otra carpeta.")
        }
    }

    // ------------------------------------------------------------------------------------

    private fun mutate(f: (Session) -> Session) {
        viewModelScope.launch { mutateNow(f) }
    }

    private suspend fun mutateNow(f: (Session) -> Session) {
        lock.withLock {
            val cur = _state.value.session ?: return
            val next = f(cur)
            _state.update { it.copy(session = next) }
            persist(next)
        }
    }

    /**
     * Cambia un trámite concreto aunque ya no sea el que se ve: lo que la IA averigua llega más tarde, y
     * apuntarlo en el que esté abierto mezclaría datos de dos trámites.
     */
    private suspend fun change(id: String, f: (Session) -> Session) {
        lock.withLock {
            val open = _state.value.session?.takeIf { it.id == id }
            val next = f(open ?: withContext(Dispatchers.IO) { c.storage.load(id) } ?: return)
            if (_state.value.session?.id == id) _state.update { it.copy(session = next) }
            persist(next)
        }
    }

    private suspend fun sessionOf(id: String): Session? =
        _state.value.session?.takeIf { it.id == id } ?: withContext(Dispatchers.IO) { c.storage.load(id) }

    private suspend fun persist(s: Session) = withContext(Dispatchers.IO) {
        runCatching { c.storage.save(s) }
    }

    /** Prueba la IA elegida sin enviar ningún dato de la persona. Devuelve el texto y si funcionó. */
    fun ping(onResult: (String, Boolean) -> Unit) {
        viewModelScope.launch {
            val text = runCatching { c.proxy.ping() }.getOrElse { "Error: ${it.message}" }
            val ok = text.startsWith("Conectado")
            aiWorked(ok)
            onResult(text, ok)
        }
    }

    /** Tras cambiar la clave o la IA en Ajustes: dice si ha quedado conectada. */
    fun checkConnection() {
        val name = aiName
        ping { text, ok -> say(if (ok) "Conexión con $name establecida" else "No se ha podido conectar con $name. ${AiErrors.explain(text)}") }
    }

    companion object {
        private const val NO_FIELDS = "No se han encontrado huecos. Mantén pulsado sobre la página para añadir uno."

        fun schemaOf(s: Session?): FormSchema? = s?.schema
        fun valueOf(s: Session, id: String): FieldValue = s.values[id] ?: FieldValue(id)
    }
}

/** Utilidad pequeña para comparar cajas sin depender de la capa PDF. */
object PdfOverlap {
    fun near(a: Box, b: Box): Boolean {
        if (a.page != b.page) return false
        val ix = maxOf(0f, minOf(a.right, b.right) - maxOf(a.x, b.x))
        val iy = maxOf(0f, minOf(a.bottom, b.bottom) - maxOf(a.y, b.y))
        return ix * iy > 0.2f * minOf(a.w * a.h, b.w * b.h)
    }
}
