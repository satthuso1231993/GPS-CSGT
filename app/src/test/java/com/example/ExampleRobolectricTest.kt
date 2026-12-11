package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import com.example.model.CoordFormat
import com.example.model.OverlayConfig
import com.example.overlay.OverlayRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("SpeedCam GPS", appName)
    }

    @Test
    fun `format coordinates in Vietnamese DMS matches reference style`() {
        val formatted = OverlayConfig.formatCoordinates(
            lat = 13.257378,
            lon = 109.252089,
            format = CoordFormat.DMS_VN
        )
        assertTrue(formatted.startsWith("13° 15,00′"))
        assertTrue(formatted.contains("109° 15,00′"))
    }

    @Test
    fun `overlay renderer draws cleanly in both landscape and portrait bitmaps`() {
        val config = OverlayConfig(
            manualSpeed = "63",
            distanceText = "7,4",
            showMap = true
        )
        val landscapeBmp = Bitmap.createBitmap(1600, 1066, Bitmap.Config.ARGB_8888)
        OverlayRenderer.drawOverlay(
            canvas = Canvas(landscapeBmp),
            width = 1600f,
            height = 1066f,
            config = config,
            mapBitmap = null,
            stampTypeface = null
        )
        landscapeBmp.recycle()

        val portraitBmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        OverlayRenderer.drawOverlay(
            canvas = Canvas(portraitBmp),
            width = 1080f,
            height = 1920f,
            config = config,
            mapBitmap = null,
            stampTypeface = null
        )
        portraitBmp.recycle()
    }
}
