package com.ukrailtracker.localtimetable.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.ukrailtracker.localtimetable.ui.station.BoardRowUi
import com.ukrailtracker.localtimetable.ui.station.StationBoardChrome
import com.ukrailtracker.localtimetable.ui.station.StationBoardUiState
import java.io.File
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardDesignSystemTest {

    @Test
    fun statusColoursMeetFourPointFiveAgainstCanvas() {
        assertTrue(contrast(NeonCyan, NeonBackground) >= 4.5)
        assertTrue(contrast(NeonAmber, NeonBackground) >= 4.5)
        assertTrue(contrast(NeonMagenta, NeonBackground) >= 4.5)
        assertTrue(contrast(NeonOnBackground, NeonBackground) >= 4.5)
        assertTrue(contrast(NeonMuted, NeonBackground) >= 4.5)
        assertFalse(NeonAmber == NeonMagenta)
    }

    @Test
    fun stripWidthIsThree() {
        assertEquals(3, NeonRow.STRIP_WIDTH_PX)
        assertEquals(3f, NeonRow.stripWidth.value)
    }

    @Test
    fun chromeTouchTargetsAreFortyEightDp() {
        assertEquals(48, StationBoardChrome.MIN_TOUCH_DP)
        assertEquals(48, BoardChromeMetrics.MIN_TOUCH_DP)
    }

    @Test
    fun forbiddenChromeTokensAreAbsentFromStringsAndBoardModels() {
        val strings = readAndroid("src/main/res/values/strings.xml")
        val forbidden = listOf("ticket", "fare", "advert", "railcard", "upgrade")
        forbidden.forEach { token ->
            assertFalse(token, strings.contains(token, ignoreCase = true))
        }
        val dump = listOf(
            BoardRowUi::class.java.declaredFields.joinToString { it.name },
            StationBoardUiState::class.java.declaredFields.joinToString { it.name },
            StationBoardChrome.MORE_OPTIONS,
        ).joinToString(" ")
        forbidden.forEach { token ->
            assertFalse(token, dump.contains(token, ignoreCase = true))
        }
    }

    @Test
    fun outlineStrongIsDefinedBesideExistingNeonTokens() {
        assertTrue(contrast(NeonOutlineStrong, NeonBackground) >= 3.0)
        assertEquals(0xFF0B0F1A.toInt(), NeonBackground.toArgb())
    }

    @Test
    fun neonGreenMeetsFourPointFiveAgainstCanvas() {
        assertTrue(contrast(NeonGreen, NeonBackground) >= 4.5)
        assertEquals(0xFF3DDC97.toInt(), NeonGreen.toArgb())
    }

    @Test
    fun disruptionCloseTargetIsFortyEightDp() {
        assertEquals(48, BoardChromeMetrics.MIN_TOUCH_DP)
    }

    @Test
    fun u7ChromeKeepsFortyEightDpAndModeChipNames() {
        assertEquals(48, BoardChromeMetrics.MIN_TOUCH_DP)
        val source = readAndroid("src/main/java/com/ukrailtracker/localtimetable/ui/theme/BoardDesignSystem.kt")
        assertTrue(source.contains("fun ModeSwitch("))
        assertTrue(source.contains("fun ChipRow("))
        assertTrue(source.contains("fun EarlierStrip("))
        assertTrue(source.contains("fun PinStar("))
        assertTrue(source.contains("minHeight = 48.dp") || source.contains("MIN_TOUCH_DP"))
    }

    @Test
    fun noDataStillHidesModeAndChipsInTheScreenSource() {
        val source = readAndroid("src/main/java/com/ukrailtracker/localtimetable/ui/station/StationBoardScreen.kt")
        assertTrue(source.contains("hideModeChipsFreshness"))
        assertTrue(source.contains("FilterEmptyCopy"))
    }

    private fun readAndroid(relative: String): String {
        val roots = listOf(
            File(relative),
            File("app/$relative"),
            File("apps/local-timetable/android/app/$relative"),
        )
        return roots.first { it.isFile }.readText()
    }

    private fun contrast(a: Color, b: Color): Double {
        val l1 = luminance(a)
        val l2 = luminance(b)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val c = value.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }
}
