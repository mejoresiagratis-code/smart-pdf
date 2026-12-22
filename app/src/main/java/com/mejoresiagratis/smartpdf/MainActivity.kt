package com.mejoresiagratis.smartpdf

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mejoresiagratis.smartpdf.ui.AiConsentDialog
import com.mejoresiagratis.smartpdf.ui.AiSetupDialog
import com.mejoresiagratis.smartpdf.ui.AiStatus
import com.mejoresiagratis.smartpdf.ui.CanvasScreen
import com.mejoresiagratis.smartpdf.ui.DoneScreen
import com.mejoresiagratis.smartpdf.ui.GuideScreen
import com.mejoresiagratis.smartpdf.ui.HomeScreen
import com.mejoresiagratis.smartpdf.ui.MainViewModel
import com.mejoresiagratis.smartpdf.ui.Screen
import com.mejoresiagratis.smartpdf.ui.SignScreen
import com.mejoresiagratis.smartpdf.ui.theme.SmartPdfTheme

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            SmartPdfTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                val snack = remember { SnackbarHostState() }
                LaunchedEffect(state.message) {
                    state.message?.let { snack.showSnackbar(it); vm.dismissMessage() }
                }
                BackHandler(enabled = state.screen != Screen.HOME) {
                    vm.go(
                        when (state.screen) {
                            Screen.DONE -> Screen.SIGN
                            Screen.SIGN -> Screen.CANVAS
                            else -> Screen.HOME
                        }
                    )
                }
                Box(Modifier.fillMaxSize()) {
                    when (state.screen) {
                        Screen.HOME -> HomeScreen(vm, state)
                        Screen.CANVAS -> CanvasScreen(vm, state)
                        Screen.SIGN -> SignScreen(vm, state)
                        Screen.DONE -> DoneScreen(vm, state)
                    }
                    if (state.askConsent) AiConsentDialog(vm, onAnswer = vm::answerConsent)
                    // La primera vez: la guía y, al terminarla o saltarla, elegir con IA o sin IA.
                    val guide = state.guide
                    if (guide != null) GuideScreen(guide, withAi = state.ai != AiStatus.OFF, choiceNext = state.needsSetup, onClose = vm::closeGuide)
                    else if (state.needsSetup) AiSetupDialog(vm)
                    SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** PDFs que llegan desde otras apps («Abrir con» o «Compartir»). */
    private fun handleIntent(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            else -> null
        }
        if (uri != null) vm.openExternal(uri)
    }
}
