package org.leanbitlab.files2.ui.state

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VideoBrightnessHelperTest {

    @Test
    fun findActivity_returnsNullForApplicationContext() {
        val appCtx = ApplicationProvider.getApplicationContext<Context>()
        assertNull(findActivity(appCtx))
    }

    @Test
    fun findActivity_findsActivityDirectlyOrThroughWrapper() {
        val activityController = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()

        assertEquals(activity, findActivity(activity))

        val wrapped = ContextWrapper(ContextWrapper(activity))
        assertEquals(activity, findActivity(wrapped))
    }

    @Test
    fun videoBrightnessHelper_adjustWithoutActivityReturnsDefault() {
        val appCtx = ApplicationProvider.getApplicationContext<Context>()
        val helper = VideoBrightnessHelper(appCtx)
        assertEquals(50, helper.adjust(0.1f))
    }

    @Test
    fun videoBrightnessHelper_bindActivityUpdatesBrightnessAndRestores() {
        val appCtx = ApplicationProvider.getApplicationContext<Context>()
        val activityController = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()

        val helper = VideoBrightnessHelper(appCtx)
        helper.bindActivity(activity)

        val pct = helper.adjust(0.2f)
        assertNotNull(pct)

        val currentLp = activity.window.attributes.screenBrightness
        assertEquals(pct / 100f, currentLp, 0.02f)

        helper.unbindActivity()
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, activity.window.attributes.screenBrightness)
    }

    @Test
    fun videoAudioHelper_adjustSmoothlyCalculatesPercentageAndSetsVolume() {
        val appCtx = ApplicationProvider.getApplicationContext<Context>()
        val helper = VideoAudioHelper(appCtx, onFocusLost = {})

        val initialPct = helper.adjust(0f)
        val increasedPct = helper.adjust(0.1f)
        assertEquals(initialPct + 10, increasedPct)

        helper.resetAdjustment()
    }
}
