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
import org.xmlpull.v1.XmlPullParser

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

        val fillColors = mutableListOf<Int>()
        val strokeColors = mutableListOf<Int>()
        val strokeWidths = mutableListOf<String>()
        val androidNs = "http://schemas.android.com/apk/res/android"
        context.resources.getXml(R.drawable.ic_launcher_foreground).use { parser ->
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "path") {
                    fillColors += parser.getAttributeIntValue(androidNs, "fillColor", 0)
                    strokeColors += parser.getAttributeIntValue(androidNs, "strokeColor", 0)
                    strokeWidths += parser.getAttributeValue(androidNs, "strokeWidth").orEmpty()
                }
                event = parser.next()
            }
        }
        assertEquals(listOf(Color.parseColor("#5E8368"), Color.parseColor("#7CA185")), fillColors)
        assertEquals(listOf(Color.parseColor("#2F4836"), Color.parseColor("#2F4836")), strokeColors)
        assertEquals(listOf("2.2", "2.2"), strokeWidths)
    }
}
