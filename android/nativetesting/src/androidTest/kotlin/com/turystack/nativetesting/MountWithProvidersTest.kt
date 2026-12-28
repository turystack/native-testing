package com.turystack.nativetesting

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.turystack.nativei18n.TuryMessages
import com.turystack.nativei18n.fromResources
import com.turystack.nativeui.generated.TuryColorToken
import com.turystack.nativeui.protected.LocalTuryPermissions
import com.turystack.nativeui.protected.TuryPermissions
import com.turystack.nativeui.theme.TuryColorPair
import com.turystack.nativeui.theme.TuryColorScheme
import com.turystack.nativeui.theme.TuryTheme
import com.turystack.nativeui.theme.TuryThemeValues
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What a mounted composable read from the providers above it. */
private class EnvironmentRecord {
    var formatLocale: Locale? = null
    var configurationLocale: Locale? = null
    var labels: TuryMessages? = null
    var theme: TuryThemeValues? = null
    var colorScheme: TuryColorScheme? = null
    var permissions: TuryPermissions? = null
}

/** A screen that reports what the providers put above it, paints the theme's primary and writes a library label. */
@Composable
private fun EnvironmentProbe(record: EnvironmentRecord) {
    record.formatLocale = TuryTheme.format.locale
    record.configurationLocale = LocalConfiguration.current.locales[0]
    record.labels = TuryTheme.messages
    record.theme = TuryTheme.values
    record.colorScheme = TuryTheme.colorScheme
    record.permissions = LocalTuryPermissions.current
    Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary).testTag("primary")) {
        Text(TuryTheme.messages.common.cancel)
    }
}

@RunWith(AndroidJUnit4::class)
class MountWithProvidersTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun withNothingNamedTheBaseLocaleTheLightSchemeTheContractThemeAndNoPermission() {
        val record = EnvironmentRecord()
        compose.setContentWithProviders { EnvironmentProbe(record) }
        compose.waitForIdle()

        assertEquals(TestProviders.baseLocale, record.formatLocale)
        assertEquals(TestProviders.baseLocale, record.configurationLocale)
        assertEquals(TuryMessages.fromResources(context, TestProviders.baseLocale), record.labels)
        assertEquals(TuryThemeValues.Default, record.theme)
        assertEquals(TuryColorScheme.Light, record.colorScheme)
        assertEquals(emptyList<String>(), record.permissions?.permissions)
        assertFalse(record.permissions!!.can(listOf("billing.invoice.read")))
        compose.onNodeWithText(TuryMessages.fromResources(context, TestProviders.baseLocale).common.cancel).assertExists()
    }

    @Test
    fun theLocaleReachesTheMessagesTheFormatAndTheConfiguration() {
        val portuguese = Locale.forLanguageTag("pt-BR")
        val record = EnvironmentRecord()
        compose.setContentWithProviders(locale = portuguese) { EnvironmentProbe(record) }
        compose.waitForIdle()

        val labels = TuryMessages.fromResources(context, portuguese)
        assertEquals(portuguese, record.formatLocale)
        assertEquals(portuguese, record.configurationLocale)
        assertEquals(labels, record.labels)
        // The words changed language, not only the value compared above.
        assertNotEquals(TuryMessages.fromResources(context, TestProviders.baseLocale).common.cancel, labels.common.cancel)
        compose.onNodeWithText(labels.common.cancel).assertExists()
    }

    @Test
    fun thePermissionsAndTheColourSchemeASpecNames() {
        val record = EnvironmentRecord()
        compose.setContentWithProviders(colorScheme = TuryColorScheme.Dark, permissions = listOf("billing.invoice.read")) {
            EnvironmentProbe(record)
        }
        compose.waitForIdle()

        assertEquals(TuryColorScheme.Dark, record.colorScheme)
        assertTrue(record.permissions!!.can(listOf("billing.invoice.read")))
        assertFalse(record.permissions!!.can(listOf("billing.invoice.write")))
    }

    @Test
    fun theScreenIsDrawnWithTheThemeItWasMountedUnder() {
        val theme = TuryThemeValues(colors = mapOf(TuryColorToken.Primary to TuryColorPair(light = Color.Red, dark = Color.Blue)))
        val record = EnvironmentRecord()
        compose.setContentWithProviders(theme = theme) { EnvironmentProbe(record) }
        compose.waitForIdle()

        assertEquals(theme, record.theme)
        val picture = compose.onNodeWithTag("primary").captureToImage().asAndroidBitmap()
        // A corner: the label is drawn in the middle.
        assertEquals(Color.Red.toArgb(), picture.getPixel(1, 1))
    }
}
