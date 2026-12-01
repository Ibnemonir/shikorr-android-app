package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.notifications.NotificationRouter
import com.example.webview.ShikorrConfig
import com.example.webview.UrlAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app_name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Shikorr", appName)
    }

    @Test
    fun `deep link extraction accepts shikorr https urls and rejects untrusted hosts`() {
        val validIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shikorr.com/product/wireless-earbuds"))
        assertEquals(
            "https://shikorr.com/product/wireless-earbuds",
            NotificationRouter.extractTargetUrl(validIntent),
        )

        val notificationIntent = Intent().apply {
            putExtra(NotificationRouter.EXTRA_TARGET_URL, "https://www.shikorr.com/orders/1024")
        }
        assertEquals(
            "https://www.shikorr.com/orders/1024",
            NotificationRouter.extractTargetUrl(notificationIntent),
        )

        val untrustedIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://evil.example.com/phish"))
        assertNull(NotificationRouter.extractTargetUrl(untrustedIntent))
    }

    @Test
    fun `url classification enforces https and handles payments and external links`() {
        assertTrue(
            ShikorrConfig.classifyUrl("https://shikorr.com/reseller/dashboard", isInPaymentFlow = false)
                is UrlAction.LoadInWebView,
        )

        val upgraded = ShikorrConfig.classifyUrl("http://shikorr.com/login", isInPaymentFlow = false)
        assertEquals(UrlAction.UpgradeToHttps("https://shikorr.com/login"), upgraded)

        assertEquals(
            UrlAction.BlockInsecureHttp,
            ShikorrConfig.classifyUrl("http://example.com/insecure", isInPaymentFlow = false),
        )

        assertTrue(
            ShikorrConfig.classifyUrl("https://securepay.sslcommerz.com/gwprocess/v4/api.php", isInPaymentFlow = false)
                is UrlAction.LoadInWebView,
        )

        assertTrue(
            ShikorrConfig.classifyUrl("https://tokenized-pay.bka.sh/v1.2.0-beta/checkout", isInPaymentFlow = false)
                is UrlAction.LoadInWebView,
        )

        assertTrue(
            ShikorrConfig.classifyUrl("https://acs.somebank.com/3ds/verify", isInPaymentFlow = true)
                is UrlAction.LoadInWebView,
        )

        assertTrue(
            ShikorrConfig.classifyUrl("https://youtube.com/watch?v=abc", isInPaymentFlow = false)
                is UrlAction.OpenInExternalBrowser,
        )

        assertTrue(
            ShikorrConfig.classifyUrl("tel:+8801700000000", isInPaymentFlow = false)
                is UrlAction.LaunchExternalApp,
        )

        assertTrue(
            ShikorrConfig.classifyUrl("https://wa.me/send?text=Check%20this%20out", isInPaymentFlow = false)
                is UrlAction.ShareViaNativeSheet,
        )

        assertTrue(
            ShikorrConfig.classifyUrl("https://wa.me/8801712345678?text=Hello", isInPaymentFlow = false)
                is UrlAction.OpenInExternalBrowser,
        )

        assertTrue(
            ShikorrConfig.classifyUrl("https://api.whatsapp.com/send?phone=8801712345678", isInPaymentFlow = false)
                is UrlAction.OpenInExternalBrowser,
        )
    }

    @Test
    fun `renderer termination postpones recovery in background and resets on retry`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.ui.ShikorrViewModel(app)

        vm.onRendererProcessGone(didCrash = true, isForegroundResumed = false)
        assertTrue(vm.uiState.value.isRendererRecoveryPending)
        assertTrue(vm.uiState.value.useSoftwareLayerFallback)

        vm.onActivityResumed()
        assertEquals(1, vm.uiState.value.webViewGeneration)
        assertEquals(false, vm.uiState.value.isRendererRecoveryPending)

        vm.onRendererProcessGone(didCrash = true, isForegroundResumed = true)
        assertEquals(com.example.ui.LoadFailureType.RENDERER_CRASHED, vm.uiState.value.failureType)
    }
}
