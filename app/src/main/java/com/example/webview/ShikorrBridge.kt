package com.example.webview

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import com.example.R

class ShikorrJsBridge(
    private val onShareRequested: (title: String?, text: String?, url: String?) -> Unit,
) {
    @JavascriptInterface
    fun share(title: String?, text: String?, url: String?) {
        onShareRequested(title, text, url)
    }

    companion object {
        const val BRIDGE_NAME = "ShikorrAndroid"

        /**
         * Injects a navigator.share polyfill on trusted shikorr.com pages only when
         * Android WebView does not expose Web Share API natively.
         */
        val NAVIGATOR_SHARE_POLYFILL_JS = """
            (function() {
                if (typeof navigator !== 'undefined' && !navigator.share && window.$BRIDGE_NAME) {
                    navigator.share = function(data) {
                        return new Promise(function(resolve, reject) {
                            try {
                                var title = (data && data.title) ? String(data.title) : document.title;
                                var text = (data && data.text) ? String(data.text) : '';
                                var url = (data && data.url) ? String(data.url) : window.location.href;
                                window.$BRIDGE_NAME.share(title, text, url);
                                resolve();
                            } catch (e) {
                                reject(e);
                            }
                        });
                    };
                    if (!navigator.canShare) {
                        navigator.canShare = function() { return true; };
                    }
                }
            })();
        """.trimIndent()
    }
}

object ShikorrPlatformActions {

    fun shareText(
        context: Context,
        title: String?,
        text: String?,
        url: String?,
    ) {
        val parts = buildList {
            if (!text.isNullOrBlank()) add(text.trim())
            if (!url.isNullOrBlank() && (text == null || !text.contains(url))) add(url.trim())
        }
        val payload = parts.joinToString("\n").ifBlank { ShikorrConfig.BASE_URL }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, payload)
            if (!title.isNullOrBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, title.trim())
            }
        }
        val chooser = Intent.createChooser(
            sendIntent,
            context.getString(R.string.share_chooser_title),
        )
        runCatching { context.startActivity(chooser) }
    }

    fun copyToClipboard(context: Context, url: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), url))
    }

    fun launchExternalUri(
        context: Context,
        uri: Uri,
        onError: (String) -> Unit,
    ) {
        val scheme = uri.scheme?.lowercase()
        if (scheme == "intent") {
            try {
                val parsed = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                }
                if (parsed.resolveActivity(context.packageManager) != null) {
                    context.startActivity(parsed)
                    return
                }
                val fallbackUrl = parsed.getStringExtra("browser_fallback_url")
                if (!fallbackUrl.isNullOrBlank()) {
                    val fallbackUri = Uri.parse(fallbackUrl)
                    if (fallbackUri.scheme?.lowercase() == "https") {
                        context.startActivity(Intent(Intent.ACTION_VIEW, fallbackUri))
                        return
                    }
                }
                onError(context.getString(R.string.external_app_missing))
            } catch (_: Exception) {
                onError(context.getString(R.string.external_app_missing))
            }
            return
        }

        val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        try {
            context.startActivity(viewIntent)
        } catch (_: ActivityNotFoundException) {
            onError(context.getString(R.string.external_app_missing))
        } catch (_: Exception) {
            onError(context.getString(R.string.external_app_missing))
        }
    }

    fun startDownload(
        context: Context,
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String,
        onStarted: (String) -> Unit,
        onFallbackExternal: (String) -> Unit,
    ) {
        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        if (parsed == null || parsed.scheme?.lowercase() != "https") {
            onFallbackExternal(context.getString(R.string.insecure_http_blocked))
            return
        }

        val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
        try {
            val request = DownloadManager.Request(parsed).apply {
                setMimeType(mimeType.ifBlank { null })
                val cookie = CookieManager.getInstance().getCookie(url)
                if (!cookie.isNullOrBlank()) {
                    addRequestHeader("Cookie", cookie)
                }
                if (userAgent.isNotBlank()) {
                    addRequestHeader("User-Agent", userAgent)
                }
                setTitle(fileName)
                setDescription(context.getString(R.string.app_name))
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            downloadManager.enqueue(request)
            onStarted(context.getString(R.string.download_started_message, fileName))
        } catch (_: Exception) {
            onFallbackExternal(context.getString(R.string.download_failed_message))
            launchExternalUri(context, parsed) {}
        }
    }
}
