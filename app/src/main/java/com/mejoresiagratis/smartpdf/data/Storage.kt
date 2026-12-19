package com.mejoresiagratis.smartpdf.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.mejoresiagratis.smartpdf.BuildConfig
import com.mejoresiagratis.smartpdf.core.FormSchema
import com.mejoresiagratis.smartpdf.core.Session
import kotlinx.serialization.json.Json
import java.io.File

/** Ajustes sencillos de la app. */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("smartpdf", Context.MODE_PRIVATE)

    var proxyUrl: String
        get() = p.getString("proxy_url", "") ?: ""
        set(v) = p.edit().putString("proxy_url", v.trim()).apply()

    var appToken: String
        get() = p.getString("app_token", "") ?: ""
        set(v) = p.edit().putString("app_token", v.trim()).apply()

    /** La persona ya aceptó el aviso de privacidad antes de mandar documentos a Claude. */
    var consentAccepted: Boolean
        get() = p.getBoolean("consent", false)
        set(v) = p.edit().putBoolean("consent", v).apply()

    /**
     * Clave de la API de Anthropic para el modo directo (sin servidor). Se guarda cifrada con el
     * Keystore. Vacía = se usa el proxy.
     */
    var apiKey: String
        get() = p.getString("api_key_enc", null)?.let { KeyVault.decrypt(it) } ?: ""
        set(v) {
            val t = v.trim()
            if (t.isEmpty()) p.edit().remove("api_key_enc").apply()
            else p.edit().putString("api_key_enc", KeyVault.encrypt(t)).apply()
        }

    val direct: Boolean get() = p.contains("api_key_enc")

    var auditPage: Boolean
        get() = p.getBoolean("audit_page", false)
        set(v) = p.edit().putBoolean("audit_page", v).apply()

    /** Ya se mostró la guía de bienvenida (primer arranque). */
    var onboardingSeen: Boolean
        get() = p.getBoolean("onboarding_seen", false)
        set(v) = p.edit().putBoolean("onboarding_seen", v).apply()

    companion object {
        val DEFAULT_PROXY: String = BuildConfig.PROXY_BASE_URL
    }
}

/**
 * Todo en almacenamiento privado de la app. Cada trámite vive en su carpeta:
 *   sessions/<id>/session.json   estado completo (se guarda tras cada cambio)
 *   sessions/<id>/form.pdf       copia del PDF original
 *   sessions/<id>/docs/…         copias de los documentos aportados
 *
 * Se copian los ficheros en lugar de guardar el `content://`: el permiso de lectura de un
 * `content://` caduca cuando Android mata la app (lección de la v1).
 */
class Storage(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val root get() = File(context.filesDir, "sessions").apply { mkdirs() }
    private val schemaDir get() = File(context.filesDir, "schemas").apply { mkdirs() }
    val outputDir get() = File(context.filesDir, "output").apply { mkdirs() }
    val signatureFile get() = File(context.filesDir, "firma.png")
    val initialsFile get() = File(context.filesDir, "iniciales.png")

    fun sessionDir(id: String) = File(root, id).apply { mkdirs() }

    fun save(s: Session) {
        val f = File(sessionDir(s.id), "session.json")
        val tmp = File(f.parentFile, "session.json.tmp")
        tmp.writeText(json.encodeToString(Session.serializer(), s))
        tmp.renameTo(f)
    }

    fun load(id: String): Session? = runCatching {
        json.decodeFromString(Session.serializer(), File(sessionDir(id), "session.json").readText())
    }.getOrNull()

    /** Trámites guardados, del más reciente al más antiguo. */
    fun list(): List<Session> = (root.listFiles() ?: emptyArray())
        .mapNotNull { d -> load(d.name) }
        .sortedByDescending { it.createdAt }

    fun delete(id: String) { File(root, id).deleteRecursively() }

    /** Copia un `content://` dentro de la carpeta del trámite y devuelve el fichero y su nombre. */
    fun copyIn(uri: Uri, dir: File, fallbackName: String): Pair<File, String> {
        val name = displayName(uri) ?: fallbackName
        dir.mkdirs()
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        val target = File(dir, "${System.currentTimeMillis()}_$safe")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { input.copyTo(it) }
        } ?: error("No se pudo abrir el fichero")
        return target to name
    }

    fun mimeOf(uri: Uri, name: String): String {
        context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() && it != "application/octet-stream" }?.let { return it }
        return when (name.substringAfterLast('.', "").lowercase()) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heic", "heif" -> "image/heic"
            else -> "image/jpeg"
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) c.getString(i) else null
        }
    }.getOrNull()

    // --- Esquemas ya etiquetados, por huella del PDF: subir el mismo formulario otra vez no
    //     vuelve a gastar en etiquetado y conserva lo que la persona corrigió. ---

    fun saveSchema(schema: FormSchema) {
        File(schemaDir, "${schema.pdfHash}.json").writeText(json.encodeToString(FormSchema.serializer(), schema))
    }

    fun loadSchema(hash: String): FormSchema? = runCatching {
        json.decodeFromString(FormSchema.serializer(), File(schemaDir, "$hash.json").readText())
    }.getOrNull()
}
