package com.mejoresiagratis.smartpdf

import android.app.Application
import com.mejoresiagratis.smartpdf.ai.ClaudeProxy
import com.mejoresiagratis.smartpdf.ai.DocExtractor
import com.mejoresiagratis.smartpdf.ai.DocProfiler
import com.mejoresiagratis.smartpdf.ai.FieldLabeler
import com.mejoresiagratis.smartpdf.ai.GuideBuilder
import com.mejoresiagratis.smartpdf.data.Settings
import com.mejoresiagratis.smartpdf.data.Storage
import com.mejoresiagratis.smartpdf.pdf.PdfAnalyzer
import com.mejoresiagratis.smartpdf.pdf.PdfFiller
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

/** Dependencias de la app, sin framework de inyección: son pocas y así se ve todo junto. */
class AppContainer(app: Application) {
    val settings = Settings(app)
    val storage = Storage(app)
    val proxy = ClaudeProxy(settings, onTime = storage::addTime)
    val analyzer = PdfAnalyzer()
    val labeler = FieldLabeler(proxy)
    val extractor = DocExtractor(proxy)
    val profiler = DocProfiler(proxy, extractor)
    val guides = GuideBuilder(proxy, extractor)
    val filler = PdfFiller { app.assets.open(PdfFiller.FONT_ASSET) }
}

class SmartPdfApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        container = AppContainer(this)
    }
}
