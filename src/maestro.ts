import type { FlowEnvironment } from './scenario.js'

/** One run of `maestro test`: the device, the flow and where its evidence goes. */
export type MaestroRun = {
	/** The simulator's UDID or the emulator's serial (`xcrun simctl list`, `adb devices`). */
	device: string
	environment: FlowEnvironment
	flowFile: string
	/** Maestro's artifact folder for the flow: screenshots, the video, logs. */
	outputDir: string
	/** The JUnit report of the flow. */
	reportFile: string
}

/**
 * The arguments of `maestro` for one flow. `--device` goes before `test`, as
 * Maestro reads it; every variable of the setup is one `--env NAME=value`.
 */
export function maestroArguments(run: MaestroRun): string[] {
	const environment = Object.entries(run.environment)
		.sort(([left], [right]) => left.localeCompare(right))
		.flatMap(([name, value]) => [
			'--env',
			`${name}=${value}`,
		])

	return [
		'--device',
		run.device,
		'test',
		'--test-output-dir',
		run.outputDir,
		'--format',
		'junit',
		'--output',
		run.reportFile,
		...environment,
		run.flowFile,
	]
}
