package org.leanbitlab.files2.ui.theme

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.R
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LauncherIconTest {

    @Test
    fun launcherIconDrawablesInflateCleanlyWithWarmPastelBackground() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bg = ContextCompat.getDrawable(context, R.drawable.ic_launcher_background) as? GradientDrawable
        assertNotNull(bg)
        assertEquals(Color.parseColor("#DDD0B6"), bg?.color?.defaultColor)
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_launcher_monochrome))
    }
}
