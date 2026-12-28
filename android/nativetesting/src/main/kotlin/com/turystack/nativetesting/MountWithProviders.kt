package com.turystack.nativetesting

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.turystack.nativeui.protected.TuryPermissions
import com.turystack.nativeui.theme.TuryColorScheme
import com.turystack.nativeui.theme.TuryFormatDefaults
import com.turystack.nativeui.theme.TuryProvider
import com.turystack.nativeui.theme.TuryThemeValues
import java.util.Locale

/**
 * What a spec mounts a screen in when it names nothing else: the base locale of react-i18n's words, the light scheme
 * (the web harness's `defaultColorScheme: 'light'`), the contract's theme and no permission held, as with no provider
 * at all.
 */
public object TestProviders {
    /** English (United States): react-i18n's base language. */
    public val baseLocale: Locale = Locale.US

    /** The format a mount puts in scope: [format] with its locale replaced by [locale]. */
    public fun format(
        locale: Locale,
        format: TuryFormatDefaults = TuryFormatDefaults(),
    ): TuryFormatDefaults = format.copy(locale = locale)
}

/**
 * [content] under the providers an app's root mounts: native-ui's `TuryProvider` with [locale] (the labels and the
 * error words in its language, `LocalConfiguration` too), [theme], [colorScheme] and [permissions]. A spec mounts
 * through it (or [setContentWithProviders]) and never assembles the provider by hand (TST-8).
 *
 * @param locale the locale of this mount; [TestProviders.baseLocale] when absent.
 * @param theme colours, radii and faces; the contract's when absent.
 * @param colorScheme light unless the spec asks for dark or system.
 * @param permissions what the signed-in person may do, for every `TuryProtected`; none held when absent.
 * @param format currency, time zone and patterns; its locale is replaced by [locale].
 * @param errorMessages the package's own error words by dictionary key (`iam.errors.out_of_scope`).
 */
@Composable
public fun MountedWithProviders(
    locale: Locale = TestProviders.baseLocale,
    theme: TuryThemeValues = TuryThemeValues.Default,
    colorScheme: TuryColorScheme = TuryColorScheme.Light,
    permissions: List<String> = emptyList(),
    format: TuryFormatDefaults = TuryFormatDefaults(),
    errorMessages: Map<String, String> = emptyMap(),
    content: @Composable () -> Unit,
) {
    TuryProvider(
        theme = theme,
        format = TestProviders.format(locale, format),
        colorScheme = colorScheme,
        permissions = TuryPermissions(permissions),
        errorMessages = errorMessages,
        content = content,
    )
}

/**
 * Sets [content] on this Compose test rule under [MountedWithProviders]: the native `renderWithProviders`.
 *
 * ```
 * @get:Rule val compose = createComposeRule()
 *
 * @Test fun showsTheRefusal() {
 *     compose.setContentWithProviders(locale = Locale.forLanguageTag("pt-BR")) { ProfileScreen(model) }
 *     compose.onNodeWithText("Tentar novamente").assertExists()
 * }
 * ```
 */
public fun ComposeContentTestRule.setContentWithProviders(
    locale: Locale = TestProviders.baseLocale,
    theme: TuryThemeValues = TuryThemeValues.Default,
    colorScheme: TuryColorScheme = TuryColorScheme.Light,
    permissions: List<String> = emptyList(),
    format: TuryFormatDefaults = TuryFormatDefaults(),
    errorMessages: Map<String, String> = emptyMap(),
    content: @Composable () -> Unit,
) {
    setContent {
        MountedWithProviders(
            locale = locale,
            theme = theme,
            colorScheme = colorScheme,
            permissions = permissions,
            format = format,
            errorMessages = errorMessages,
            content = content,
        )
    }
}
