// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Which "Open with" and "Share" requests reach the app. */
@RunWith(RobolectricTestRunner::class)
class BackupIntentTest {
    private fun handled(action: String, type: String, uri: String? = null): Boolean {
        val context = RuntimeEnvironment.getApplication()
        val intent = Intent(action).addCategory(Intent.CATEGORY_DEFAULT).setPackage(context.packageName)
        if (uri == null) intent.type = type else intent.setDataAndType(Uri.parse(uri), type)
        return context.packageManager.queryIntentActivities(intent, 0)
            .any { it.activityInfo.name == SettingsActivity::class.java.name }
    }

    @Test
    fun openWith() {
        val view = Intent.ACTION_VIEW
        assertEquals(true, handled(view, "application/octet-stream", "content://files/document/12"))
        assertEquals(true, handled(view, "text/plain", "content://files/dir/backup.dctl"))
        assertEquals(true, handled(view, "text/plain", "content://my.files/a.b/home.v1.2.dctl"))
        assertEquals(false, handled(view, "text/plain", "content://files/dir/notes.txt"))
        assertEquals(false, handled(view, "image/png", "content://files/document/12"))
    }

    @Test
    fun backLeadsIntoTheAppOnlyWhenOpenedFromAnother() {
        fun nextAfter(action: String, back: (SettingsActivity) -> Unit): String? {
            val activity = Robolectric.buildActivity(SettingsActivity::class.java, Intent(action)).setup().get()
            back(activity)
            assertEquals(true, activity.isFinishing)
            return shadowOf(activity).nextStartedActivity?.component?.className
        }
        val arrow: (SettingsActivity) -> Unit = { it.onSupportNavigateUp() }
        val system: (SettingsActivity) -> Unit = { it.onBackPressedDispatcher.onBackPressed() }
        for (back in listOf(arrow, system)) {
            assertEquals(MainActivity::class.java.name, nextAfter(Intent.ACTION_VIEW, back))
            assertEquals(MainActivity::class.java.name, nextAfter(Intent.ACTION_SEND, back))
            assertEquals(null, nextAfter(Intent.ACTION_APPLICATION_PREFERENCES, back))
        }
    }

    @Test
    fun share() {
        assertEquals(true, handled(Intent.ACTION_SEND, "application/octet-stream"))
        assertEquals(true, handled(Intent.ACTION_SEND, "*/*"))
        assertEquals(false, handled(Intent.ACTION_SEND, "text/plain"))
    }
}
