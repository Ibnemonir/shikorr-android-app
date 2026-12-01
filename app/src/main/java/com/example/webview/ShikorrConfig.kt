package com.example.webview

import android.net.Uri
import java.util.Locale

sealed interface UrlAction {
    data class LoadInWebView(val url: String) : UrlAction
    data class UpgradeToHttps(val httpsUrl: String) : UrlAction
    data object BlockInsecureHttp : UrlAction
    data class LaunchExternalApp(val uri: Uri) : UrlAction
    data class ShareViaNativeSheet(val title: String?, val text: String?, val url: String?) : UrlAction
    data class OpenInExternalBrowser(val uri: Uri) : UrlAction
}

object ShikorrConfig {
    const val BASE_URL = "https://shikorr.com"
    const val PRIMARY_HOST = "shikorr.com"
    const val WWW_HOST = "www.shikorr.com"

    private val externalAppSchemes = setOf(
        "tel",
        "mailto",
        "sms",
        "smsto",
        "whatsapp",
        "fb",
        "fb-messenger",
        "tg",
        "viber",
        "geo",
        "market",
        "intent",
        "bkash",
        "nagad",
    )

    private val knownPaymentDomainSuffixes = setOf(
        "sslcommerz.com",
        "bkash.com",
        "bka.sh",
        "mynagad.com",
        "nagad.com",
        "aamarpay.com",
        "shurjopay.com.bd",
        "uddoktapay.com",
        "piprapay.com",
        "portwallet.com",
        "portpos.com",
        "paystation.com.bd",
        "epay.com.bd",
        "stripe.com",
        "paypal.com",
        "razorpay.com",
        "bracbank.com",
        "dutchbanglabank.com",
        "thecitybank.com",
        "easternbank.com",
        "cardinalcommerce.com",
        "arcot.com",
        "securesuite.co.uk",
    )

    private val trustedAuthDomainSuffixes = setOf(
        "accounts.google.com",
        "appleid.apple.com",
    )

    private val checkoutPathHints = listOf(
        "/checkout",
        "/payment",
        "/pay/",
        "/pay?",
        "/order-pay",
        "/sslcommerz",
        "/bkash",
        "/nagad",
        "/aamarpay",
        "/shurjopay",
        "/uddokta",
        "/gateway",
        "/3ds",
        "/acs",
    )

    fun isTrustedShikorrHost(host: String?): Boolean {
        val normalized = host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return normalized == PRIMARY_HOST || normalized.endsWith(".$PRIMARY_HOST")
    }

    fun isPaymentDomain(host: String?): Boolean {
        val normalized = host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return knownPaymentDomainSuffixes.any { suffix ->
            normalized == suffix || normalized.endsWith(".$suffix")
        }
    }

    fun isTrustedAuthDomain(host: String?): Boolean {
        val normalized = host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return trustedAuthDomainSuffixes.any { suffix ->
            normalized == suffix || normalized.endsWith(".$suffix")
        }
    }

    fun isPaymentOrCheckoutUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (isPaymentDomain(uri.host)) return true
        val lowerPath = (uri.encodedPath ?: "").lowercase(Locale.ROOT)
        return checkoutPathHints.any { hint -> lowerPath.contains(hint) }
    }

    fun normalizeDeepLink(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (!isTrustedShikorrHost(uri.host)) return null
        return uri.buildUpon().scheme("https").build().toString()
    }

    fun classifyUrl(rawUrl: String?, isInPaymentFlow: Boolean): UrlAction {
        if (rawUrl.isNullOrBlank()) return UrlAction.BlockInsecureHttp
        val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return UrlAction.BlockInsecureHttp
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return UrlAction.BlockInsecureHttp

        if (scheme == "about" || scheme == "blob" || scheme == "data") {
            return UrlAction.LoadInWebView(rawUrl)
        }

        if (scheme in externalAppSchemes) {
            return UrlAction.LaunchExternalApp(uri)
        }

        if (scheme == "http") {
            return if (isTrustedShikorrHost(uri.host)) {
                val upgraded = uri.buildUpon().scheme("https").build().toString()
                UrlAction.UpgradeToHttps(upgraded)
            } else {
                UrlAction.BlockInsecureHttp
            }
        }

        if (scheme != "https") {
            return UrlAction.LaunchExternalApp(uri)
        }

        val host = uri.host?.lowercase(Locale.ROOT)

        // Intercept common web-share URLs so Android's native Share Sheet handles them cleanly.
        if (isShareIntentUrl(host, uri)) {
            val sharedText = uri.getQueryParameter("text")
                ?: uri.getQueryParameter("u")
                ?: uri.getQueryParameter("url")
            return UrlAction.ShareViaNativeSheet(
                title = null,
                text = sharedText,
                url = uri.getQueryParameter("url") ?: uri.getQueryParameter("u"),
            )
        }

        if (isTrustedShikorrHost(host) || isPaymentDomain(host) || isTrustedAuthDomain(host)) {
            return UrlAction.LoadInWebView(rawUrl)
        }

        // During an active checkout/payment redirect chain, allow HTTPS 3DS/bank verification pages
        // inside the WebView so payment completion redirects cleanly back to shikorr.com.
        if (isInPaymentFlow) {
            return UrlAction.LoadInWebView(rawUrl)
        }

        return UrlAction.OpenInExternalBrowser(uri)
    }

    private fun isShareIntentUrl(host: String?, uri: Uri): Boolean {
        if (host == null) return false
        val path = (uri.encodedPath ?: "").lowercase(Locale.ROOT)
        val hasPhoneRecipient = !uri.getQueryParameter("phone").isNullOrBlank() ||
            (host == "wa.me" && path.trim('/').any { it.isDigit() })
        if (hasPhoneRecipient) return false

        return ((host == "wa.me" || host == "api.whatsapp.com") &&
            (path.contains("send") || !uri.getQueryParameter("text").isNullOrBlank())) ||
            (host.endsWith("facebook.com") && path.contains("sharer")) ||
            (host == "t.me" && path.contains("share")) ||
            ((host == "twitter.com" || host == "x.com") && path.contains("/intent/tweet"))
    }
}
