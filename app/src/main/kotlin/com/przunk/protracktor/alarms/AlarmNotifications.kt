// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.alarms

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import androidx.core.net.toUri
import com.przunk.protracktor.R
import com.przunk.protracktor.permissions.AppAccess
import com.przunk.protracktor.permissions.SystemAccess

internal object AlarmNotifications {
    fun channel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(AlarmPlatform.CHANNEL,
            context.getString(R.string.alarm_title), NotificationManager.IMPORTANCE_HIGH).apply {
            description = context.getString(R.string.alarm_channel_description)
            setSound(null, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        })
        manager.createNotificationChannel(NotificationChannel(AlarmPlatform.STARTUP_CHANNEL,
            context.getString(R.string.alarm_loading), NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null); enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        })
    }
    fun ringing(context: Context, active: RingingAlarm?, announce: Boolean = false): Notification {
        val local = if (active != null && context.getSystemService(android.os.UserManager::class.java).isUserUnlocked)
            com.przunk.protracktor.AppLocale.wrap(context) else context
        val token = active?.token.orEmpty()
        fun open(action: String) = Intent(context, AlarmRingingActivity::class.java)
            .setAction(action).setData("protracktor-alarm://ring/$token".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        val content = PendingIntent.getActivity(context, 7401, open(Intent.ACTION_VIEW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // Asked for without the access too: Android then keeps the alert at the top of the screen for longer (C158).
        val fullScreen = if (active != null) {
            // An explicit immutable alarm capability, handed only to Android's notification UI.
            val options = if (Build.VERSION.SDK_INT >= 35) ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle() else null
            PendingIntent.getActivity(context, 7403, open("com.przunk.protracktor.ALARM_FULLSCREEN"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE, options)
        } else null
        // On the lock screen the challenge stands in for the notification; without the access nothing else is there.
        val alone = active != null && !SystemAccess.allowed(context, AppAccess.FULL_SCREEN_ALARMS)
        return Notification.Builder(context, if (active == null) AlarmPlatform.STARTUP_CHANNEL else AlarmPlatform.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_protracktor)
            .setContentTitle(local.getString(if (active == null) R.string.alarm_loading else R.string.alarm_ringing))
            .setContentText(local.getString(if (active?.backup == true) R.string.alarm_backup else R.string.alarm_open_challenge))
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(if (alone) Notification.VISIBILITY_PUBLIC else Notification.VISIBILITY_SECRET)
            .setContentIntent(content).setOngoing(true).setAutoCancel(false).setLocalOnly(true)
            .setOnlyAlertOnce(!announce)
            .apply {
                if (fullScreen != null) setFullScreenIntent(fullScreen, true)
                if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }.build()
    }

    /**
     * After an update: says that an alarm that is set can no longer open by itself, and leads to the setting. Android's
     * installer of APK files takes the access away at every installation (C158).
     */
    fun remindOfFullScreen(context: Context, scheduled: AlarmScheduleResult) {
        if (scheduled !is AlarmScheduleResult.Armed || SystemAccess.allowed(context, AppAccess.FULL_SCREEN_ALARMS)) return
        val local = if (context.getSystemService(android.os.UserManager::class.java).isUserUnlocked)
            com.przunk.protracktor.AppLocale.wrap(context) else context
        val text = local.getString(R.string.alarm_fullscreen_lost)
        val settings = PendingIntent.getActivity(context, AlarmPlatform.ACCESS_NOTIFICATION,
            AlarmReadiness.settings(context, AlarmAccess.FULL_SCREEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(AlarmPlatform.ACCESS_CHANNEL,
            local.getString(R.string.alarm_access), NotificationManager.IMPORTANCE_DEFAULT))
        manager.notify(AlarmPlatform.ACCESS_NOTIFICATION, Notification.Builder(context, AlarmPlatform.ACCESS_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_protracktor)
            .setContentTitle(local.getString(R.string.alarm_fullscreen_lost_title))
            .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(settings).setAutoCancel(true).setLocalOnly(true).build())
    }
}
