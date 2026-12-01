package com.example.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Message
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.example.R
import com.example.ui.components.BrandSplashOverlay
import com.example.ui.components.LongPressLinkSheet
import com.example.ui.components.OfflineOrErrorScreen
import com.example.ui.theme.ShikorrAmber
import com.example.ui.theme.ShikorrGreen
import com.example.webview.ShikorrConfig
import com.example.webview.ShikorrJsBridge
import com.example.webview.ShikorrPlatformActions
import com.example.webview.UrlAction
import kotlinx.coroutines.launch

private const val TAG = "ShikorrWebView"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ShikorrScreen(
    viewModel: ShikorrViewModel,
    onWebViewAttached: (WebView?) -> Unit,
    onExitApp: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var activeWebView by remember { mutableStateOf<WebView?>(null) }
    var swipeRefreshLayout by remember { mutableStateOf<SwipeRefreshLayout?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var longPressedUrl by remember { mutableStateOf<String?>(null) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback == null) return@rememberLauncherForActivityResult

        val uris = extractSelectedUris(result.resultCode, result.data)
        callback.onReceiveValue(uris)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    activeWebView?.let { webView ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            webView.setRendererPriorityPolicy(
                                WebView.RENDERER_PRIORITY_IMPORTANT,
                                false,
                            )
                        }
                    }
                    viewModel.onActivityResumed()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    activeWebView?.let { webView ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            webView.setRendererPriorityPolicy(
                                WebView.RENDERER_PRIORITY_BOUND,
                                true,
                            )
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BackHandler(enabled = true) {
        val webView = activeWebView
        if (uiState.failureType == LoadFailureType.NONE && webView != null && webView.canGoBack()) {
            webView.goBack()
        } else {
            val now = System.currentTimeMillis()
            if (now - lastBackPressMs < 2000L) {
                onExitApp()
            } else {
                lastBackPressMs = now
                coroutineScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.press_back_again_to_exit),
                    )
                }
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ShikorrUiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is ShikorrUiEvent.NavigateToUrl -> {
                    activeWebView?.loadUrl(event.url)
                }
                is ShikorrUiEvent.ReloadCurrentPage -> {
                    val webView = activeWebView
                    if (webView != null) {
                        if (webView.url.isNullOrBlank()) {
                            webView.loadUrl(uiState.currentUrl)
                        } else {
                            webView.reload()
                        }
                    }
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                )
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                // Seamless Shikorr Green backing under the system status bar matching shikorr.com top banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ShikorrGreen)
                        .windowInsetsTopHeight(WindowInsets.statusBars),
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                        )
                        .navigationBarsPadding()
                        .imePadding(),
                ) {
                    if (uiState.failureType != LoadFailureType.RENDERER_CRASHED) {
                        key(uiState.webViewGeneration) {
                            AndroidView(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("shikorr_webview"),
                                factory = { ctx ->
                                    lateinit var webViewInstance: WebView

                                    val swipeLayout = SwipeRefreshLayout(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                        )
                                        setColorSchemeColors(0xFF1B7A2B.toInt(), 0xFFF5941E.toInt())
                                    }

                                    webViewInstance = WebView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                        )

                                        if (uiState.useSoftwareLayerFallback) {
                                            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                        }

                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            setRendererPriorityPolicy(
                                                WebView.RENDERER_PRIORITY_IMPORTANT,
                                                false,
                                            )
                                        }

                                        configureShikorrWebView(
                                            webView = this,
                                            viewModel = viewModel,
                                            onLaunchFileChooser = { callback, params ->
                                                pendingFileCallback?.onReceiveValue(null)
                                                pendingFileCallback = callback
                                                val intent = buildFileChooserIntent(params)
                                                try {
                                                    fileChooserLauncher.launch(intent)
                                                } catch (_: ActivityNotFoundException) {
                                                    pendingFileCallback = null
                                                    callback.onReceiveValue(null)
                                                    viewModel.postMessage(ctx.getString(R.string.external_app_missing))
                                                }
                                            },
                                            onLongPressLink = { url ->
                                                longPressedUrl = url
                                            },
                                            onRendererTerminated = { deadView, didCrash ->
                                                Log.e(
                                                    TAG,
                                                    "WebView renderer terminated (didCrash=$didCrash). Cleaning up instance.",
                                                )
                                                safelyDestroyWebView(deadView)
                                                if (activeWebView === deadView) {
                                                    activeWebView = null
                                                    onWebViewAttached(null)
                                                }
                                                val isResumed = lifecycleOwner.lifecycle.currentState
                                                    .isAtLeast(Lifecycle.State.RESUMED)
                                                viewModel.onRendererProcessGone(
                                                    didCrash = didCrash,
                                                    isForegroundResumed = isResumed,
                                                )
                                            },
                                        )

                                        val savedBundle = viewModel.webViewSavedState
                                        if (savedBundle != null) {
                                            restoreState(savedBundle)
                                            viewModel.webViewSavedState = null
                                        } else {
                                            loadUrl(uiState.currentUrl.ifBlank { uiState.initialUrl })
                                        }
                                    }

                                    swipeLayout.apply {
                                        addView(webViewInstance)
                                        setOnChildScrollUpCallback { _, _ -> webViewInstance.scrollY > 0 }
                                        setOnRefreshListener {
                                            if (viewModel.uiState.value.isOnline) {
                                                webViewInstance.reload()
                                            } else {
                                                isRefreshing = false
                                                viewModel.retry()
                                            }
                                        }
                                    }

                                    swipeRefreshLayout = swipeLayout
                                    activeWebView = webViewInstance
                                    onWebViewAttached(webViewInstance)
                                    swipeLayout
                                },
                                update = { swipeLayout ->
                                    if (!uiState.isLoading && swipeLayout.isRefreshing) {
                                        swipeLayout.isRefreshing = false
                                    }
                                    swipeLayout.isEnabled =
                                        uiState.failureType == LoadFailureType.NONE && !uiState.showBrandOverlay
                                },
                                onRelease = { releasedSwipeLayout ->
                                    for (i in 0 until releasedSwipeLayout.childCount) {
                                        val child = releasedSwipeLayout.getChildAt(i)
                                        if (child is WebView) {
                                            safelyDestroyWebView(child)
                                            if (activeWebView === child) {
                                                activeWebView = null
                                                onWebViewAttached(null)
                                            }
                                        }
                                    }
                                    if (swipeRefreshLayout === releasedSwipeLayout) {
                                        swipeRefreshLayout = null
                                    }
                                },
                            )
                        }
                    }

                    if (uiState.failureType != LoadFailureType.NONE) {
                        OfflineOrErrorScreen(
                            failureType = uiState.failureType,
                            onRetry = { viewModel.retry() },
                            onGoHome = { viewModel.navigateHome() },
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.isLoading && uiState.progress in 1..99 && !uiState.showBrandOverlay,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.TopCenter),
                    ) {
                        LinearProgressIndicator(
                            progress = { uiState.progress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .testTag("page_loading_progress"),
                            color = ShikorrAmber,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                }
            }
        }

        BrandSplashOverlay(visible = uiState.showBrandOverlay)
    }

    longPressedUrl?.let { targetUrl ->
        LongPressLinkSheet(
            url = targetUrl,
            onDismiss = { longPressedUrl = null },
            onShare = { url ->
                ShikorrPlatformActions.shareText(
                    context = context,
                    title = activeWebView?.title,
                    text = activeWebView?.title,
                    url = url,
                )
            },
            onCopy = { url ->
                ShikorrPlatformActions.copyToClipboard(context, url)
                viewModel.postMessage(context.getString(R.string.link_copied_message))
            },
            onOpenBrowser = { url ->
                val uri = Uri.parse(url)
                if (uri.scheme?.lowercase() == "https") {
                    ShikorrPlatformActions.launchExternalUri(context, uri) { error ->
                        viewModel.postMessage(error)
                    }
                } else {
                    viewModel.postMessage(context.getString(R.string.insecure_http_blocked))
                }
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            activeWebView?.let { webView ->
                runCatching { CookieManager.getInstance().flush() }
                safelyDestroyWebView(webView)
            }
            activeWebView = null
            swipeRefreshLayout = null
            onWebViewAttached(null)
        }
    }
}

private fun safelyDestroyWebView(webView: WebView) {
    runCatching {
        webView.stopLoading()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.removeJavascriptInterface(ShikorrJsBridge.BRIDGE_NAME)
        webView.destroy()
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureShikorrWebView(
    webView: WebView,
    viewModel: ShikorrViewModel,
    onLaunchFileChooser: (
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams?,
    ) -> Unit,
    onLongPressLink: (String) -> Unit,
    onRendererTerminated: (WebView, Boolean) -> Unit,
) {
    val context = webView.context

    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(webView, true)
    }

    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        allowFileAccess = false
        allowContentAccess = true
        @Suppress("DEPRECATION")
        allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        allowUniversalAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        saveFormData = false
        useWideViewPort = true
        loadWithOverviewMode = true
        builtInZoomControls = true
        displayZoomControls = false
        setSupportZoom(true)
        setSupportMultipleWindows(true)
        javaScriptCanOpenWindowsAutomatically = true
        mediaPlaybackRequiresUserGesture = false
        cacheMode = WebSettings.LOAD_DEFAULT
    }

    webView.addJavascriptInterface(
        ShikorrJsBridge { title, text, url ->
            webView.post {
                ShikorrPlatformActions.shareText(context, title, text, url ?: webView.url)
            }
        },
        ShikorrJsBridge.BRIDGE_NAME,
    )

    webView.setOnLongClickListener { view ->
        val result = (view as WebView).hitTestResult
        val extra = result.extra
        val isShareableType = result.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
            result.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
        if (isShareableType && !extra.isNullOrBlank() && extra.startsWith("https://")) {
            onLongPressLink(extra)
            true
        } else {
            false
        }
    }

    webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
        ShikorrPlatformActions.startDownload(
            context = context,
            url = url,
            userAgent = userAgent,
            contentDisposition = contentDisposition,
            mimeType = mimetype,
            onStarted = { message -> viewModel.postMessage(message) },
            onFallbackExternal = { message -> viewModel.postMessage(message) },
        )
    }

    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean {
            val url = request.url?.toString()
            return routeNavigationUrl(
                mainWebView = view,
                rawUrl = url,
                viewModel = viewModel,
                isTargetBlank = false,
            )
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            viewModel.onPageStarted(url)
        }

        override fun onPageCommitVisible(view: WebView?, url: String?) {
            super.onPageCommitVisible(view, url)
            viewModel.onPageCommitVisible()
            viewModel.updateCanGoBack(view?.canGoBack() == true)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            runCatching { CookieManager.getInstance().flush() }
            viewModel.onPageFinished(url, view?.canGoBack() == true)

            val host = runCatching { Uri.parse(url).host }.getOrNull()
            if (ShikorrConfig.isTrustedShikorrHost(host)) {
                view?.evaluateJavascript(ShikorrJsBridge.NAVIGATOR_SHARE_POLYFILL_JS, null)
            }
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError,
        ) {
            super.onReceivedError(view, request, error)
            // Ignore aborted redirects (-999) and unknown transient cancellations (-1)
            if (request.isForMainFrame && error.errorCode != -999 && error.errorCode != -1) {
                viewModel.onMainFrameError()
            }
        }

        override fun onReceivedSslError(
            view: WebView,
            handler: SslErrorHandler,
            error: android.net.http.SslError,
        ) {
            handler.cancel()
            viewModel.onSslCertificateError()
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail,
        ): Boolean {
            val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                detail.didCrash()
            } else {
                true
            }
            onRendererTerminated(view, didCrash)
            return true
        }
    }

    webView.webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            super.onProgressChanged(view, newProgress)
            viewModel.onProgressChanged(newProgress)
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams?,
        ): Boolean {
            onLaunchFileChooser(filePathCallback, fileChooserParams)
            return true
        }

        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?,
        ): Boolean {
            val mainView = view ?: return false
            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false

            val hitResult = mainView.hitTestResult
            val directHref = hitResult.extra
            if (!directHref.isNullOrBlank()) {
                routeNavigationUrl(
                    mainWebView = mainView,
                    rawUrl = directHref,
                    viewModel = viewModel,
                    isTargetBlank = true,
                )
                return false
            }

            val tempWebView = WebView(mainView.context).apply {
                webViewClient = object : WebViewClient() {
                    private var routed = false

                    override fun shouldOverrideUrlLoading(
                        popupView: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        if (!routed) {
                            routed = true
                            routeNavigationUrl(
                                mainWebView = mainView,
                                rawUrl = request.url?.toString(),
                                viewModel = viewModel,
                                isTargetBlank = true,
                            )
                            safelyDestroyWebView(popupView)
                        }
                        return true
                    }

                    override fun onPageStarted(
                        popupView: WebView?,
                        url: String?,
                        favicon: Bitmap?,
                    ) {
                        if (!routed && !url.isNullOrBlank() && url != "about:blank") {
                            routed = true
                            routeNavigationUrl(
                                mainWebView = mainView,
                                rawUrl = url,
                                viewModel = viewModel,
                                isTargetBlank = true,
                            )
                            popupView?.let { safelyDestroyWebView(it) }
                        }
                    }

                    override fun onRenderProcessGone(
                        popupView: WebView,
                        detail: RenderProcessGoneDetail,
                    ): Boolean {
                        safelyDestroyWebView(popupView)
                        return true
                    }
                }
            }
            transport.webView = tempWebView
            resultMsg.sendToTarget()
            return true
        }
    }
}

private fun routeNavigationUrl(
    mainWebView: WebView,
    rawUrl: String?,
    viewModel: ShikorrViewModel,
    isTargetBlank: Boolean,
): Boolean {
    val context = mainWebView.context
    val isPaymentFlow = viewModel.uiState.value.isInPaymentFlow ||
        ShikorrConfig.isPaymentOrCheckoutUrl(rawUrl)

    return when (val action = ShikorrConfig.classifyUrl(rawUrl, isPaymentFlow)) {
        is UrlAction.LoadInWebView -> {
            if (isTargetBlank) {
                mainWebView.loadUrl(action.url)
                true
            } else {
                false
            }
        }
        is UrlAction.UpgradeToHttps -> {
            mainWebView.loadUrl(action.httpsUrl)
            true
        }
        is UrlAction.BlockInsecureHttp -> {
            viewModel.postMessage(context.getString(R.string.insecure_http_blocked))
            true
        }
        is UrlAction.ShareViaNativeSheet -> {
            ShikorrPlatformActions.shareText(
                context = context,
                title = mainWebView.title,
                text = action.text,
                url = action.url ?: mainWebView.url,
            )
            true
        }
        is UrlAction.LaunchExternalApp -> {
            ShikorrPlatformActions.launchExternalUri(context, action.uri) { err ->
                viewModel.postMessage(err)
            }
            true
        }
        is UrlAction.OpenInExternalBrowser -> {
            ShikorrPlatformActions.launchExternalUri(context, action.uri) { err ->
                viewModel.postMessage(err)
            }
            true
        }
    }
}

private fun buildFileChooserIntent(params: WebChromeClient.FileChooserParams?): Intent {
    val baseIntent = params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
    }
    if (params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
        baseIntent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
    }
    val acceptTypes = params?.acceptTypes?.filter { it.isNotBlank() }.orEmpty()
    if (acceptTypes.size > 1) {
        baseIntent.putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes.toTypedArray())
    }
    return Intent.createChooser(baseIntent, null)
}

private fun extractSelectedUris(resultCode: Int, data: Intent?): Array<Uri>? {
    if (resultCode != Activity.RESULT_OK || data == null) return null

    val clipData = data.clipData
    if (clipData != null && clipData.itemCount > 0) {
        val uris = (0 until clipData.itemCount)
            .mapNotNull { index -> clipData.getItemAt(index)?.uri }
            .toTypedArray()
        return if (uris.isNotEmpty()) uris else null
    }

    val singleUri = data.data
    return if (singleUri != null) arrayOf(singleUri) else null
}
