package com.example.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.R
import com.example.webview.ShikorrConfig

/**
 * Prepares notification channels and deep-link routing contracts so Firebase Cloud Messaging (FCM)
 * or another push provider can be plugged in without modifying MainActivity or WebView navigation.
 */
object NotificationChannelManager {
    const val CHANNEL_ORDERS = "shikorr_orders"
    const val CHANNEL_PROMOTIONS = "shikorr_promotions"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val ordersChannel = NotificationChannel(
            CHANNEL_ORDERS,
            context.getString(R.string.channel_orders_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_orders_description)
        }

        val promosChannel = NotificationChannel(
            CHANNEL_PROMOTIONS,
            context.getString(R.string.channel_promotions_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.channel_promotions_description)
        }

        manager.createNotificationChannels(listOf(ordersChannel, promosChannel))
    }
}

object NotificationRouter {
    const val EXTRA_TARGET_URL = "extra_target_url"

    fun extractTargetUrl(intent: Intent?): String? {
        if (intent == null) return null

        val notificationUrl = intent.getStringExtra(EXTRA_TARGET_URL)
        val sanitizedExtra = ShikorrConfig.normalizeDeepLink(notificationUrl)
        if (sanitizedExtra != null) return sanitizedExtra

        if (intent.action == Intent.ACTION_VIEW) {
            return ShikorrConfig.normalizeDeepLink(intent.dataString)
        }
        return null
    }
}

/**
 * Extension point for future FCM token registration with the Laravel backend.
 */
interface PushMessagingGateway {
    fun onNewDeviceToken(token: String)
    fun onNotificationPayloadReceived(title: String?, body: String?, targetUrl: String?)
}
