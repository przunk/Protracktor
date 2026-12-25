// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.alarms

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNotificationManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [AlarmFullScreenAccessTest.AccessShadow::class])
class AlarmFullScreenAccessTest {
    @Implements(NotificationManager::class, minSdk = 34)
    class AccessShadow : ShadowNotificationManager() {
        companion object { var allowed = true }
        @Implementation fun canUseFullScreenIntent() = allowed
    }
    @get:Rule val temp = TemporaryFolder()
    @Before fun reset() { AccessShadow.allowed = true }
    private fun ready(): Pair<Context, AlarmCoordinator> {
        val context = object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
            private val root = temp.newFolder()
            override fun getApplicationContext(): Context = this
            override fun createDeviceProtectedStorageContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
        }
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        AlarmNotifications.channel(context)
        val control = AlarmCoordinator.from(context)
        val song = AlarmSong("song", "a".repeat(64), "Morning", platformId = "amiga", durationMillis = 3000)
        control.repository.add(song, File(temp.newFolder(), "audio").apply { writeBytes(byteArrayOf(1, 2, 3)) })
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        return context to control
    }
    private val alarm = MusicAlarm("alarm", 7, 30, songIds = listOf("song"), enabled = true)
    private fun notices(context: Context) = shadowOf(context.getSystemService(NotificationManager::class.java))
    private fun updated(context: Context) {
        AlarmReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        // The receiver answers from another thread; reconciling is what it does before it can say anything.
        val until = System.nanoTime() + 2_000_000_000L
        while (notices(context).getNotification(AlarmPlatform.ACCESS_NOTIFICATION) == null && System.nanoTime() < until) Thread.sleep(10)
    }

    @Test fun `an alarm is armed without full screen access`() {
        val (context, control) = ready()
        AccessShadow.allowed = false
        control.save(alarm)
        assertFalse(AlarmReadiness.inspect(context).fullScreen)
        assertNotNull(control.scheduling.value.armedAt)
        assertNotNull(shadowOf(context.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm())
    }
    @Test fun `an alarm that is due rings without full screen access`() {
        val (context, control) = ready()
        AccessShadow.allowed = false
        val now = AlarmPlatform.clock(context).wallMillis
        val date = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
        control.repository.change { it.copy(alarms = listOf(alarm.copy(nextAtMillis = now, occurrenceDate = date))) }
        control.deliver(control.repository.book.revision, now)
        assertNotNull(control.repository.book.ringing)
    }
    @Test fun `without full screen access the notification asks for the screen and shows on the lock screen`() {
        val (context, control) = ready()
        val song = control.repository.book.songs.single()
        val quiz = AlarmQuizFactory(listOf("amiga" to "Amiga", "pc" to "PC", "c64" to "C64")).create(song, listOf(song))!!
        val ringing = RingingAlarm("token", setOf("alarm"), song, quiz, 0, 600000, 1)
        assertEquals(Notification.VISIBILITY_SECRET, AlarmNotifications.ringing(context, ringing).visibility)
        AccessShadow.allowed = false
        val notification = AlarmNotifications.ringing(context, ringing)
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
        assertNotNull(notification.fullScreenIntent)
        assertNotNull(notification.contentIntent)
    }
    @Test fun `an update that took the access away says so and leads to the setting`() {
        val (context, control) = ready()
        control.save(alarm)
        AccessShadow.allowed = false
        updated(context)
        val notice = notices(context).getNotification(AlarmPlatform.ACCESS_NOTIFICATION)
        assertNotNull(notice)
        assertEquals(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, shadowOf(notice.contentIntent).savedIntent.action)
        assertNotNull(control.scheduling.value.armedAt)
    }
    @Test fun `an update says nothing with the access or without an alarm`() {
        val (context, control) = ready()
        AccessShadow.allowed = false
        updated(context)
        assertNull(notices(context).getNotification(AlarmPlatform.ACCESS_NOTIFICATION))
        AccessShadow.allowed = true
        control.save(alarm)
        updated(context)
        assertNull(notices(context).getNotification(AlarmPlatform.ACCESS_NOTIFICATION))
    }
    @Test fun `a channel without high importance cannot silently stand in for a full screen alarm`() {
        val (context, control) = ready()
        context.getSystemService(NotificationManager::class.java).getNotificationChannel(AlarmPlatform.CHANNEL).importance = NotificationManager.IMPORTANCE_DEFAULT
        control.save(MusicAlarm("alarm", 7, 30, songIds = listOf("song"), enabled = true))
        assertFalse(AlarmReadiness.notifications(context))
        assertNull(control.scheduling.value.armedAt)
    }
}
