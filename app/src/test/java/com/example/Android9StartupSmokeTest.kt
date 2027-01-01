package com.example

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.core.firebase.FirebaseConfigGuard
import com.example.core.network.InMemoryTokenStore
import com.example.core.notifications.NotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class Android9StartupSmokeTest {

    @Test
    fun runsOnAndroid9Api28() {
        assertEquals(Build.VERSION_CODES.P, Build.VERSION.SDK_INT)
    }

    @Test
    fun mainActivityLaunchesWithoutCrashingOnApi28() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        controller.pause().stop().destroy()
    }

    @Test
    fun notificationChannelsAndPermissionGuardWorkOnApi28() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NotificationHelper.ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        assertNotNull(manager)
        assertNotNull(manager!!.getNotificationChannel(NotificationHelper.CHANNEL_AUTOMATION))
        assertNotNull(manager.getNotificationChannel(NotificationHelper.CHANNEL_UPLOADS))
        assertTrue(NotificationHelper.hasNotificationPermission(context))
    }

    @Test
    fun firebaseConfigGuardAndTokenStoreInitAreSafeOnApi28() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val status = FirebaseConfigGuard.checkStatus(context)
        assertNotNull(status)
        InMemoryTokenStore.init(context)
        // Ensures no crash on API 28 regardless of whether google-services.json is present
        assertTrue(status.isReady || status.missingItems.isNotEmpty())
    }
}
