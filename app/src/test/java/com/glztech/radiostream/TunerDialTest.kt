package com.glztech.radiostream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TunerDialTest {
    private fun station(name: String, frequency: String?, tagline: String? = null, callSign: String? = null, city: String? = "San Juan, PR") =
        Station(name, null, "https://example.com/$name", frequency, callSign, tagline, city)

    private val z93 = station("Z 93", "FM 93.7", "La Emisora Nacional", "WZNT FM")
    private val nueva = station("La Nueva 94", "FM 94.7")
    private val wkaq = station("WKAQ 580", "AM 580")
    private val online = station("Salseo", "Satellite", "Salseo")
    private val unknown = station("Custom", "Live")
    private val all = listOf(online, wkaq, nueva, unknown, z93)

    @Test fun everyStationLandsOnADial() {
        assertEquals(listOf("Satellite", "AM", "FM", "Satellite", "FM"), all.map(::dialBand))
    }

    @Test fun stationsSortInDialOrder() {
        assertEquals(listOf(z93, nueva, wkaq), all.sortedWith(DialOrder).take(3))
    }

    @Test fun stopsKeepTrueFrequencySpacing() {
        val stops = dialStops("FM", all)
        assertEquals(listOf(z93, nueva), stops.map { it.station })
        assertEquals(112.0, stops[1].positionDp - stops[0].positionDp, 0.001)
    }

    @Test fun needleSnapsToNearestStation() {
        val stops = dialStops("FM", all)
        assertEquals(z93, nearestStop(stops, stops[0].positionDp + 50)?.station)
        assertEquals(nueva, nearestStop(stops, stops[0].positionDp + 60)?.station)
        assertNull(nearestStop(emptyList(), 10.0))
    }

    @Test fun frequencyNumberDropsTheBand() {
        assertEquals("93.7", frequencyNumber(z93))
        assertEquals("580", frequencyNumber(wkaq))
        assertNull(frequencyNumber(online))
        assertNull(frequencyNumber(unknown))
    }

    @Test fun summarySkipsTaglineThatRepeatsTheName() {
        assertEquals("San Juan", stationSummary(online, withCallSign = true))
        assertEquals("La Emisora Nacional · WZNT FM · San Juan", stationSummary(z93, withCallSign = true))
        assertEquals("La Emisora Nacional · San Juan", stationSummary(z93, withCallSign = false))
    }

    @Test fun themesFromOlderReleasesStillResolve() {
        assertEquals("Light", normalizeThemeName("Signal Light"))
        assertEquals("Dark", normalizeThemeName("Coastal Night"))
        assertEquals("Auto", normalizeThemeName("Auto"))
    }

    @Test fun everyDialColorHasReadableInk() {
        for (light in listOf(true, false)) for ((name, _) in AccentChoices) {
            val palette = buildGlzPalette(light, name)
            assertTrue("$name light=$light face", contrast(palette.face, palette.faceInk) >= 4.5)
            assertTrue("$name light=$light key", contrast(palette.faceKey, palette.faceInk) >= 4.5)
            assertTrue("$name light=$light accent", contrast(palette.bg, palette.accent) >= 4.5)
        }
    }

    private fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
        fun lin(c: Float) = if (c <= 0.04045f) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        fun lum(c: androidx.compose.ui.graphics.Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
        val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }
}
