package com.docscan.app

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import com.docscan.app.ui.Cairo
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.Inter
import com.docscan.app.ui.txt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** The interface font follows the language: Cairo in Arabic, Inter in English. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FontTest {
    @get:Rule val rule = createComposeRule()

    private var own: TextStyle? = null
    private var body: TextStyle? = null
    private var label: TextStyle? = null

    private fun show(text: String) {
        rule.setContent {
            DocScanTheme {
                own = txt(16)
                body = MaterialTheme.typography.bodyLarge
                label = MaterialTheme.typography.labelSmall
                Text(text, style = txt(16))
            }
        }
        rule.waitForIdle()
    }

    @Test @Config(qualifiers = "ar") fun arabicUsesCairoInABoundedLine() {
        show("مستند")
        for (style in listOf(own!!, body!!, label!!)) {
            assertEquals(Cairo, style.fontFamily)
            assertEquals(1.6.em, style.lineHeight)
            assertEquals(LineHeightStyle.Alignment.Center, style.lineHeightStyle?.alignment)
            assertEquals(LineHeightStyle.Trim.None, style.lineHeightStyle?.trim)
        }
    }

    /** Cairo as published draws a 1.87 em line (30 px here), whatever lineHeight says; ours must not. */
    @Test @Config(qualifiers = "ar-mdpi") fun oneArabicLineIsNotStretched() {
        show("مستند")
        val height = rule.onNodeWithText("مستند").fetchSemanticsNode().size.height
        assertTrue("one 16 sp line is $height px tall", height in 25..27)
    }

    @Test @Config(qualifiers = "en") fun englishUsesInter() {
        show("Document")
        for (style in listOf(own!!, body!!, label!!)) assertEquals(Inter, style.fontFamily)
    }

    /** Previews draw both languages in one process, so nothing may stick from the first one. */
    @Test @Config(qualifiers = "en") fun switchingLanguageSwitchesTheFont() {
        var language by mutableStateOf("en")
        rule.setContent {
            val config = Configuration(LocalConfiguration.current).apply { setLocale(Locale(language)) }
            CompositionLocalProvider(LocalConfiguration provides config) { DocScanTheme { own = txt(16) } }
        }
        rule.waitForIdle()
        assertEquals(Inter, own!!.fontFamily)
        rule.runOnIdle { language = "ar" }
        rule.waitForIdle()
        assertEquals(Cairo, own!!.fontFamily)
        rule.runOnIdle { language = "en" }
        rule.waitForIdle()
        assertEquals(Inter, own!!.fontFamily)
    }
}
