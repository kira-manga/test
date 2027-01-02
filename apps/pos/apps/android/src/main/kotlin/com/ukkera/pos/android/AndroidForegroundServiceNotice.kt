package com.ukkera.pos.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build

/**
 * Shared Android Foreground Service (FGS) notification channel and `specialUse` startup builder
 * used by [AndroidLocalBranchService] and [AndroidLocalTrainingBranchService].
 */
internal object AndroidForegroundServiceNotice {
    fun ensureChannel(service: Service, channelId: String, channelNameResId: Int) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = service.getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(
                channelId,
                service.getString(channelNameResId),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    fun startSpecialUseForeground(
        service: Service,
        channelId: String,
        channelNameResId: Int,
        notificationId: Int,
        titleResId: Int,
        textResId: Int,
    ) {
        ensureChannel(service, channelId, channelNameResId)
        val entry = PendingIntent.getActivity(
            service,
            0,
            Intent(service, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(service, channelId)
        } else {
            Notification.Builder(service)
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentTitle(service.getString(titleResId))
            .setContentText(service.getString(textResId))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(entry)
            .apply {
                if (Build.VERSION.SDK_INT >= 31) {
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            service.startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            service.startForeground(notificationId, notification)
        }
    }
}
