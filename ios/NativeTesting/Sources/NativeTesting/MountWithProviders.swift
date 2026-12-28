import NativeUI
import SwiftUI
import UIKit

/// What a spec mounts a screen in when it names nothing else: the base locale of react-i18n's words,
/// the light scheme (the web harness's `defaultColorScheme: 'light'`), the contract's theme and no
/// permission held, as with no provider at all.
public enum TestProviders {
    /// English (United States): react-i18n's base language.
    public static let baseLocale = Locale(identifier: "en_US")
    /// The phone a mounted screen is laid out on, in points: an iPhone 16's portrait window.
    public static let screenSize = CGSize(width: 393, height: 852)
}

extension View {
    /// This view under the providers an app's root mounts: native-ui's `TuryProvider` with `locale`
    /// (the labels and the error words in its language, SwiftUI's own locale too), `theme`,
    /// `colorScheme` and `permissions`. A spec mounts through it and never assembles the provider by
    /// hand (TST-8); `mountWithProviders` hosts the result in a window.
    ///
    /// - Parameters:
    ///   - locale: The locale of this mount; `TestProviders.baseLocale` when absent.
    ///   - theme: Colours, radii and faces; the contract's when absent.
    ///   - colorScheme: `light` unless the spec asks for `dark` or `system`.
    ///   - permissions: What the signed-in person may do, for every `TuryProtected`; none held when absent.
    ///   - format: Currency, time zone and patterns; its locale is replaced by `locale`.
    ///   - errorMessages: The package's own error words by dictionary key (`iam.errors.out_of_scope`).
    public func mountedWithProviders(
        locale: Locale = TestProviders.baseLocale,
        theme: TuryThemeValues = .default,
        colorScheme: TuryColorScheme = .light,
        permissions: [String] = [],
        format: TuryFormatDefaults = TuryFormatDefaults(),
        errorMessages: [String: String] = [:]
    ) -> some View {
        var localized = format
        localized.locale = locale
        return TuryProvider(
            theme: theme,
            format: localized,
            colorScheme: colorScheme,
            permissions: TuryPermissions(permissions: permissions),
            errorMessages: errorMessages
        ) {
            self
        }
    }
}

/// A screen hosted in a window under the providers, as `renderWithProviders` gives the web its
/// container: SwiftUI evaluates its body, runs `onAppear` and `task`, and draws it.
///
///     let screen = mountWithProviders(ProfileScreen(model: model), locale: Locale(identifier: "pt_BR"))
///     await screen.settle()
///     let picture = screen.snapshot()
///     screen.unmount()
@MainActor
public final class MountedScreen {
    /// The window the screen is the root of, `TestProviders.screenSize` unless the spec gave a size.
    public let window: UIWindow
    /// What hosts the view; its `rootView` is the view under the providers.
    public let controller: UIHostingController<AnyView>

    init(view: AnyView, size: CGSize) {
        controller = UIHostingController(rootView: view)
        window = UIWindow(frame: CGRect(origin: .zero, size: size))
        window.rootViewController = controller
        window.isHidden = false
        controller.view.frame = window.bounds
        window.layoutIfNeeded()
    }

    /// Lays the screen out again and lets the main run loop turn for `duration`, so what the first
    /// frames scheduled (an `onAppear`, a `task`, a state change, an animation) has happened when
    /// the spec reads.
    public func settle(for duration: Duration = .milliseconds(100)) async {
        controller.view.setNeedsLayout()
        window.layoutIfNeeded()
        try? await Task.sleep(for: duration)
        window.layoutIfNeeded()
    }

    /// The screen as drawn now, at the device's scale.
    public func snapshot() -> UIImage {
        window.layoutIfNeeded()
        let format = UIGraphicsImageRendererFormat()
        format.opaque = true
        return UIGraphicsImageRenderer(bounds: window.bounds, format: format).image { context in
            window.layer.render(in: context.cgContext)
        }
    }

    /// Takes the screen out of its window, so its `onDisappear` runs and nothing it holds outlives the spec.
    public func unmount() {
        window.isHidden = true
        window.rootViewController = nil
    }
}

/// Hosts `view` in a window under the providers an app's root mounts (`mountedWithProviders`): the
/// native `renderWithProviders`. The screen is laid out when this returns; `settle()` lets what it
/// scheduled run.
@MainActor
public func mountWithProviders(
    _ view: some View,
    locale: Locale = TestProviders.baseLocale,
    theme: TuryThemeValues = .default,
    colorScheme: TuryColorScheme = .light,
    permissions: [String] = [],
    format: TuryFormatDefaults = TuryFormatDefaults(),
    errorMessages: [String: String] = [:],
    size: CGSize = TestProviders.screenSize
) -> MountedScreen {
    MountedScreen(
        view: AnyView(
            view.mountedWithProviders(
                locale: locale,
                theme: theme,
                colorScheme: colorScheme,
                permissions: permissions,
                format: format,
                errorMessages: errorMessages
            )
        ),
        size: size
    )
}
