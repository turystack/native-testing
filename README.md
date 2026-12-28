<div align="center">
  <a href="https://tury.dev"><img src="https://tury.dev/logo.svg" alt="Turystack" width="88" height="88" /></a>
  <h1>@turystack/native-testing</h1>
  <p>Tests for native apps: a screen under its providers, and end-to-end flows with video and screenshots.</p>
  <p>
    <a href="https://www.npmjs.com/package/@turystack/native-testing"><img src="https://img.shields.io/npm/v/@turystack/native-testing" alt="npm version" /></a>
    <a href="https://github.com/turystack/native-testing/actions/workflows/typecheck.yml"><img src="https://github.com/turystack/native-testing/actions/workflows/typecheck.yml/badge.svg?branch=main" alt="Typecheck and Lint" /></a>
    <a href="https://github.com/turystack/native-testing/actions/workflows/tests.yml"><img src="https://github.com/turystack/native-testing/actions/workflows/tests.yml/badge.svg?branch=main" alt="Tests" /></a>
    <a href="https://github.com/turystack/native-testing/actions/workflows/ios.yml"><img src="https://github.com/turystack/native-testing/actions/workflows/ios.yml/badge.svg?branch=main" alt="iOS" /></a>
    <a href="https://github.com/turystack/native-testing/actions/workflows/android.yml"><img src="https://github.com/turystack/native-testing/actions/workflows/android.yml/badge.svg?branch=main" alt="Android" /></a>
    <a href="https://github.com/turystack/native-testing/actions/workflows/build.yml"><img src="https://github.com/turystack/native-testing/actions/workflows/build.yml/badge.svg?branch=main" alt="Build" /></a>
    <a href="https://github.com/turystack/native-testing/actions/workflows/tests.yml"><img src="https://img.shields.io/badge/typescript%20coverage-%E2%89%A585%25%20per%20file-brightgreen" alt="Coverage of at least 85% in every file" /></a>
    <a href="https://www.swift.org"><img src="https://img.shields.io/badge/Swift-F05138?logo=swift&amp;logoColor=white" alt="Swift" /></a>
    <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&amp;logoColor=white" alt="Kotlin" /></a>
    <a href="https://www.typescriptlang.org"><img src="https://img.shields.io/badge/TypeScript-3178C6?logo=typescript&amp;logoColor=white" alt="TypeScript" /></a>
    <a href="https://github.com/turystack/native-testing/blob/main/LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue" alt="MIT license" /></a>
  </p>
  <p>
    <a href="https://tury.dev/libs/native-testing">Documentation</a> ·
    <a href="https://www.npmjs.com/package/@turystack/native-testing">npm</a> ·
    <a href="https://github.com/turystack/native-testing/issues">Issues</a>
  </p>
</div>

## What it solves

- **A screen in one call:** it mounts under native-ui's providers, with the locale, theme and permissions you choose.
- **The API from memory:** `StubTransport` answers the generated client, with no server.
- **Refusals as the app sees them:** `apiFailure` builds the error the generated client throws.
- **People ready to use:** an end-to-end scenario opens a test run, creates its people and cleans up.
- **Evidence of every step:** each scenario leaves a video and a screenshot per labelled step.

## Installation

The npm package has the end-to-end runner, and the Swift package and the Gradle module that test a screen (see *Screens*).

```bash
pnpm add -D @turystack/native-testing
```

Node 20 or later. The runner uses [Maestro](https://maestro.mobile.dev), which has to be installed on the machine.

## Screens

The same three pieces as `@turystack/react-testing` gives a web screen, built on native-ui and native-molda's runtime. Depend on them by path, from tests only.

- **iOS**: `ios/NativeTesting` is a SwiftPM package; add `.package(path: "node_modules/@turystack/native-testing/ios/NativeTesting")` and use the product `NativeTesting`. The manifest sits one folder down because native-ui's package is already called `ios`.
- **Android**: `android/nativetesting` is a Gradle module. Add `include(":nativetesting")` with its `projectDir`, plus native-ui's `:nativeui` and `:nativei18n` and `includeBuild("node_modules/@turystack/native-molda/runtime/kotlin")`, as `android/settings.gradle.kts` does.

Mount a screen with `mountWithProviders(view, locale:, theme:, colorScheme:, permissions:)` or `.mountedWithProviders(…)` (Swift). On Android, use `compose.setContentWithProviders(locale, theme, colorScheme, permissions) { … }` or `MountedWithProviders(…)`. Both default to `en-US`, the light scheme, the contract's theme and no permission held.

`StubTransport` is native-molda's transport answered from memory: `answer(method, path, …)` or `enqueue(…)`, then read `requests`. A refusal is `apiFailure(status, code, message, metadata, headers)`, exactly as the generated client throws it. `StubAnswer.apiFailure(…)` answers with the same refusal over the stub. No answer at all is `networkFailure()`.

## E2E over Maestro (initial base)

A scenario is a Maestro flow and the setup that creates its people through the test audience:

```ts
// e2e/address/create.scenario.ts
import { scenario } from '@turystack/native-testing'

export default scenario('Cadastra um endereço', {
  flow: './create.yaml',
  async setup({ tenant }) {
    const person = await tenant()
    return { PHONE: String(person.phone) }
  },
})
```

```yaml
# e2e/address/create.yaml — a step is a command with a label
appId: br.com.acme.customer
---
- launchApp
- tapOn: { id: address-add, label: Abre o cadastro }
- inputText: ${PHONE}
- tapOn: { text: Salvar, label: Salva o endereço }
```

```bash
turystack-native-e2e --platform ios --device <simulator UDID> e2e/**/*.scenario.js
turystack-native-e2e --platform android --device emulator-5554 e2e/**/*.scenario.js
```

- **One run per execution:** `API_URL`, `TEST_API_KEY` and `STAGE` from the environment (`readStageTarget` of `@turystack/testing-client`); the run is cleaned up at the end, failures included.
- **Evidence:** the flow runs with `startRecording` in `onFlowStart` and `stopRecording` in `onFlowComplete` (Maestro runs it pass or fail), and a `takeScreenshot` after every labelled step, named `NN-<label>`. Each scenario leaves `<out>/<platform>/<slug>/` with the screenshots, the `.mp4` and `report.xml` (JUnit); `<out>/evidence.json` lists every scenario.
- **Paths:** the wrapped flow is written beside the original (`.evidence-<name>.yaml`) so its own `runFlow`/`runScript` paths resolve, and removed after.
- **Not yet:** the HTML gallery (the web's), booting the simulator or emulator, reading a code from the run's mailbox inside a flow, and an Appium driver for what a flow cannot express.

## Documentation

Options, API reference and examples:

**https://tury.dev/libs/native-testing**

## Development

```bash
pnpm install
pnpm typecheck
pnpm check
pnpm test
pnpm build
```

The Swift package and the Gradle module:

```bash
cd ios/NativeTesting && xcodebuild test -scheme NativeTesting -destination 'platform=iOS Simulator,name=iPhone 17'
cd android && ./gradlew :nativetesting:test                        # JVM: transport and failures
cd android && ./gradlew :nativetesting:connectedDebugAndroidTest   # device: the mount
```

## License

[MIT](https://github.com/turystack/native-testing/blob/main/LICENSE) © Turystack
