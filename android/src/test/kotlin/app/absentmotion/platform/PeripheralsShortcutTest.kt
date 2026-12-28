package app.absentmotion.platform

import androidx.compose.ui.input.key.Key
import app.absentmotion.desk.MenuKey
import app.absentmotion.desk.Shortcut
import app.absentmotion.ui.adaptive.DeskLayout
import app.absentmotion.ui.adaptive.EditorLayoutMode
import app.absentmotion.ui.adaptive.PhoneLandscape
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeripheralsShortcutTest {
    @After fun resetDeskLayout() {
        DeskLayout.keyboard = false
        DeskLayout.mouse = false
        DeskLayout.detected = false
        DeskLayout.allowed = true
        DeskLayout.always = false
    }

    @Test fun landscapeFreeEnablesAutomaticallyOnExternalKeyboardOrMouse() {
        assertFalse(Peripherals.landscapeFree(multiWindow = false, tablet = false, allowLandscape = false))
        assertTrue(Peripherals.landscapeFree(multiWindow = false, tablet = false, allowLandscape = false, keyboard = true, mouse = false))
        assertTrue(Peripherals.landscapeFree(multiWindow = false, tablet = false, allowLandscape = false, keyboard = false, mouse = true))

        DeskLayout.keyboard = true
        assertTrue(Peripherals.hasExternalInput)
        assertTrue(Peripherals.landscapeFree(multiWindow = false, tablet = false, allowLandscape = false))

        DeskLayout.keyboard = false
        DeskLayout.mouse = true
        assertTrue(Peripherals.hasExternalInput)
        assertTrue(Peripherals.landscapeFree(multiWindow = false, tablet = false, allowLandscape = false))

        DeskLayout.mouse = false
        assertFalse(Peripherals.hasExternalInput)
        assertFalse(Peripherals.landscapeFree(multiWindow = false, tablet = false, allowLandscape = false))
    }

    @Test fun globalShortcutsResolveWhenExternalKeyboardActiveEvenWithoutDeskLayout() {
        assertFalse(DeskKeys.globalAllowed(deskLayout = false, keyboard = false, isKeyDown = true, typingActive = 0))
        assertTrue(DeskKeys.globalAllowed(deskLayout = false, keyboard = true, isKeyDown = true, typingActive = 0))
        assertTrue(DeskKeys.globalAllowed(deskLayout = true, keyboard = false, isKeyDown = true, typingActive = 0))
        assertFalse(DeskKeys.globalAllowed(deskLayout = false, keyboard = true, isKeyDown = false, typingActive = 0))
        assertFalse(DeskKeys.globalAllowed(deskLayout = false, keyboard = true, isKeyDown = true, typingActive = 1))

        val settingsChord = MenuKey(Key.Comma, command = true)
        val newProjectChord = MenuKey(Key.N, command = true)
        val saveChord = MenuKey(Key.S, command = true)

        assertEquals(Shortcut.Settings, DeskKeys.resolveGlobal(settingsChord, deskLayout = false, keyboard = true, isKeyDown = true, typingActive = 0))
        assertEquals(Shortcut.NewProject, DeskKeys.resolveGlobal(newProjectChord, deskLayout = false, keyboard = true, isKeyDown = true, typingActive = 0))
        assertNull(DeskKeys.resolveGlobal(settingsChord, deskLayout = false, keyboard = false, isKeyDown = true, typingActive = 0))
        assertNull(DeskKeys.resolveGlobal(saveChord, deskLayout = false, keyboard = true, isKeyDown = true, typingActive = 0))
        assertNull(DeskKeys.resolveGlobal(newProjectChord, deskLayout = false, keyboard = true, isKeyDown = true, typingActive = 1))
    }

    @Test fun phoneLandscapeBreakpointClassifiesCompactWideScreens() {
        assertEquals(EditorLayoutMode.Portrait, PhoneLandscape.classify(widthDp = 390, heightDp = 844))
        assertEquals(EditorLayoutMode.Portrait, PhoneLandscape.classify(widthDp = 480, heightDp = 400))
        assertEquals(EditorLayoutMode.Portrait, PhoneLandscape.classify(widthDp = 0, heightDp = 0))
        assertEquals(EditorLayoutMode.PhoneLandscape, PhoneLandscape.classify(widthDp = 844, heightDp = 390))
        assertEquals(EditorLayoutMode.PhoneLandscape, PhoneLandscape.classify(widthDp = 915, heightDp = 412))
        assertEquals(EditorLayoutMode.PhoneLandscape, PhoneLandscape.classify(widthDp = 720, heightDp = 360))
        assertEquals(EditorLayoutMode.Desktop, PhoneLandscape.classify(widthDp = 1280, heightDp = 720, desktop = true))

        val wideMetrics = PhoneLandscape.metrics(widthDp = 844, heightDp = 390)
        assertEquals(EditorLayoutMode.PhoneLandscape, wideMetrics.mode)
        assertTrue(wideMetrics.compactChrome)
        assertEquals(1f, wideMetrics.previewFraction + wideMetrics.timelineFraction, 1e-6f)

        val compactMetrics = PhoneLandscape.metrics(widthDp = 640, heightDp = 360)
        assertEquals(EditorLayoutMode.PhoneLandscape, compactMetrics.mode)
        assertTrue(compactMetrics.compactChrome)
        assertEquals(1f, compactMetrics.previewFraction + compactMetrics.timelineFraction, 1e-6f)

        val desktopMetrics = PhoneLandscape.metrics(widthDp = 1280, heightDp = 720, desktop = true)
        assertEquals(EditorLayoutMode.Desktop, desktopMetrics.mode)
        assertFalse(desktopMetrics.compactChrome)
    }
}
