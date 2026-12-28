import NativeTesting
import NativeUI
import SwiftUI
import Testing
import UIKit

/// What a mounted view read from its environment, kept so the test can look after the frame.
@MainActor
final class EnvironmentRecord {
    var locale: Locale?
    var formatLocale: Locale?
    var labels: TuryMessages?
    var theme: TuryThemeValues?
    var colorScheme: ColorScheme?
    var permissions: TuryPermissions?
    var appeared = false
}

/// A screen that reports what the providers put above it, and paints the theme's primary colour.
struct EnvironmentProbe: View {
    let record: EnvironmentRecord

    @Environment(\.locale) private var locale
    @Environment(\.turyFormat) private var format
    @Environment(\.turyMessages) private var labels
    @Environment(\.turyTheme) private var theme
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.turyPermissions) private var permissions

    var body: some View {
        Rectangle().fill(Color.tury.primary)
            .ignoresSafeArea()
            .onAppear {
                record.locale = locale
                record.formatLocale = format.locale
                record.labels = labels
                record.theme = theme
                record.colorScheme = colorScheme
                record.permissions = permissions
                record.appeared = true
            }
    }
}

@MainActor
@Suite("mountWithProviders")
struct MountWithProvidersTests {
    @Test("With nothing named: the base locale, the light scheme, the contract's theme, no permission")
    func defaults() async throws {
        let record = EnvironmentRecord()
        let screen = mountWithProviders(EnvironmentProbe(record: record))
        defer { screen.unmount() }
        await screen.settle()

        #expect(record.appeared)
        #expect(record.formatLocale == TestProviders.baseLocale)
        #expect(record.locale == TestProviders.baseLocale)
        #expect(record.labels == TuryMessages.resolved(for: TestProviders.baseLocale))
        #expect(record.theme == TuryThemeValues.default)
        #expect(record.colorScheme == .light)
        #expect(record.permissions?.permissions == [])
        #expect(record.permissions?.can(["billing.invoice.read"]) == false)
    }

    @Test("The locale reaches the labels, the format and SwiftUI")
    func locale() async throws {
        let portuguese = Locale(identifier: "pt_BR")
        let record = EnvironmentRecord()
        let screen = mountWithProviders(EnvironmentProbe(record: record), locale: portuguese)
        defer { screen.unmount() }
        await screen.settle()

        let labels = try #require(record.labels)
        #expect(record.formatLocale == portuguese)
        #expect(record.locale == portuguese)
        #expect(labels == TuryMessages.resolved(for: portuguese))
        // The words changed language, not only the value compared above.
        #expect(labels.common.cancel != TuryMessages.resolved(for: TestProviders.baseLocale).common.cancel)
    }

    @Test("The permissions and the colour scheme a spec names")
    func permissionsAndScheme() async throws {
        let record = EnvironmentRecord()
        let screen = mountWithProviders(
            EnvironmentProbe(record: record),
            colorScheme: .dark,
            permissions: ["billing.invoice.read"]
        )
        defer { screen.unmount() }
        await screen.settle()

        #expect(record.colorScheme == .dark)
        #expect(record.permissions?.can(["billing.invoice.read"]) == true)
        #expect(record.permissions?.can(["billing.invoice.write"]) == false)
    }

    @Test("The screen is drawn with the theme it was mounted under")
    func themePixels() async throws {
        var theme = TuryThemeValues.default
        theme.colors[.primary] = TuryColorPair(light: 0xFF0000FF, dark: 0x0000FFFF)
        let record = EnvironmentRecord()
        let screen = mountWithProviders(EnvironmentProbe(record: record), theme: theme)
        defer { screen.unmount() }
        await screen.settle()

        #expect(record.theme == theme)
        let center = try pixel(screen.snapshot(), x: 0.5, y: 0.5)
        #expect(center.red > 240 && center.green < 15 && center.blue < 15, "centre pixel \(center)")

        let dark = mountWithProviders(EnvironmentProbe(record: EnvironmentRecord()), theme: theme, colorScheme: .dark)
        defer { dark.unmount() }
        await dark.settle()
        let darkCenter = try pixel(dark.snapshot(), x: 0.5, y: 0.5)
        #expect(darkCenter.blue > 240 && darkCenter.red < 15 && darkCenter.green < 15, "centre pixel \(darkCenter)")
    }

    @Test("The modifier alone puts the same providers on any view")
    func modifier() async throws {
        let record = EnvironmentRecord()
        let spanish = Locale(identifier: "es_ES")
        // A window of its own, not `mountWithProviders`: the modifier is the whole provider.
        let window = MountedProbe.host(EnvironmentProbe(record: record).mountedWithProviders(locale: spanish))
        defer { window.isHidden = true }
        try? await Task.sleep(for: .milliseconds(100))
        #expect(record.appeared)
        #expect(record.formatLocale == spanish)
        #expect(record.labels == TuryMessages.resolved(for: spanish))
        #expect(record.colorScheme == .light)
    }
}

/// A window around a view that already carries its providers.
@MainActor
enum MountedProbe {
    static func host(_ view: some View) -> UIWindow {
        let window = UIWindow(frame: CGRect(origin: .zero, size: TestProviders.screenSize))
        window.rootViewController = UIHostingController(rootView: view)
        window.isHidden = false
        window.layoutIfNeeded()
        return window
    }
}

struct Pixel: CustomStringConvertible {
    let red: UInt8
    let green: UInt8
    let blue: UInt8

    var description: String { "rgb(\(red), \(green), \(blue))" }
}

/// The colour at a point given as fractions of the picture's width and height, in sRGB.
func pixel(_ image: UIImage, x: CGFloat, y: CGFloat) throws -> Pixel {
    let picture = try #require(image.cgImage)
    var bytes = [UInt8](repeating: 0, count: 4)
    let context = try #require(CGContext(
        data: &bytes, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4,
        space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
    ))
    let column = CGFloat(picture.width) * x
    let row = CGFloat(picture.height) * y
    // Draws the picture moved so the wanted pixel lands on the context's only one.
    context.draw(picture, in: CGRect(x: -column, y: row - CGFloat(picture.height), width: CGFloat(picture.width), height: CGFloat(picture.height)))
    return Pixel(red: bytes[0], green: bytes[1], blue: bytes[2])
}
