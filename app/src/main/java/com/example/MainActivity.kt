package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.notifications.NotificationChannelManager
import com.example.notifications.NotificationRouter
import com.example.ui.ShikorrScreen
import com.example.ui.ShikorrViewModel
import com.example.ui.theme.ShikorrTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ShikorrViewModel by viewModels()
    private var attachedWebView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        splashScreen.setKeepOnScreenCondition { viewModel.uiState.value.showSystemSplash }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF1B7A2B.toInt()),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
        )

        NotificationChannelManager.createChannels(this)

        if (savedInstanceState != null) {
            viewModel.webViewSavedState = savedInstanceState.getBundle(KEY_WEBVIEW_STATE)
        } else {
            val initialDeepLink = NotificationRouter.extractTargetUrl(intent)
            viewModel.applyInitialOrDeepLinkUrl(initialDeepLink)
        }

        setContent {
            ShikorrTheme {
                ShikorrScreen(
                    viewModel = viewModel,
                    onWebViewAttached = { webView -> attachedWebView = webView },
                    onExitApp = { finish() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val deepLinkUrl = NotificationRouter.extractTargetUrl(intent)
        viewModel.applyInitialOrDeepLinkUrl(deepLinkUrl)
    }

    override fun onResume() {
        super.onResume()
        attachedWebView?.onResume()
    }

    override fun onPause() {
        attachedWebView?.onPause()
        runCatching { CookieManager.getInstance().flush() }
        super.onPause()
    }

    override fun onStop() {
        runCatching { CookieManager.getInstance().flush() }
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val webViewBundle = Bundle()
        attachedWebView?.saveState(webViewBundle)
        if (!webViewBundle.isEmpty) {
            outState.putBundle(KEY_WEBVIEW_STATE, webViewBundle)
        }
    }

    companion object {
        private const val KEY_WEBVIEW_STATE = "shikorr_webview_state"
    }
}
