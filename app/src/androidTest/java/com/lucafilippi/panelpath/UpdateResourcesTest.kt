package com.lucafilippi.panelpath

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lucafilippi.panelpath.data.Universe
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateResourcesTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()

    @Test fun bothLanguagesIncludeAllUpdateStatesAndNotificationCopy() {
        val states = listOf(R.string.updates_waiting, R.string.updates_checking, R.string.updates_current,
            R.string.updates_available, R.string.updates_no_apk, R.string.updates_connection_error,
            R.string.updates_github_error, R.string.updates_rate_limit, R.string.updates_download,
            R.string.updates_installed, R.string.updates_last_checked, R.string.updates_manual_install,
            R.string.notifications_allow, R.string.notifications_updates, R.string.notifications_reminders,
            R.string.notifications_goals, R.string.notifications_news)
        val en = app.withPanelLanguage(PanelLanguage.ENGLISH)
        val pt = app.withPanelLanguage(PanelLanguage.PORTUGUESE)
        states.forEach { id ->
            assertTrue(en.getString(id).isNotBlank())
            assertTrue(pt.getString(id).isNotBlank())
            assertNotEquals(en.getString(id), pt.getString(id))
        }
        assertEquals("Updates", en.getString(R.string.updates_title))
        assertEquals("Atualizações", pt.getString(R.string.updates_title))
        assertEquals("Notifications", en.getString(R.string.notifications_title))
        assertEquals("Notificações", pt.getString(R.string.notifications_title))
        assertEquals("The notification system will be available in a future PanelPath update.", en.getString(R.string.notifications_future))
        assertEquals("O sistema de notificações estará disponível em uma atualização futura do PanelPath.", pt.getString(R.string.notifications_future))
    }

    @Test fun notificationPermissionIsDeclaredWithoutPackageInstallationOrExactAlarms() {
        val permissions = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty()
        assertTrue(permissions.contains("android.permission.POST_NOTIFICATIONS"))
        assertFalse(permissions.contains("android.permission.REQUEST_INSTALL_PACKAGES"))
        assertFalse(permissions.contains("android.permission.SCHEDULE_EXACT_ALARM"))
    }

    @Test fun bothUniversesRetainSeparateThemeAccents() {
        assertNotEquals(colorsFor(Universe.MARVEL).accent, colorsFor(Universe.DC).accent)
        assertNotEquals(colorsFor(Universe.MARVEL).action, colorsFor(Universe.DC).action)
    }
}
