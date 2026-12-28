import { spawn } from 'node:child_process'
import { mkdir, readFile, rm, writeFile } from 'node:fs/promises'
import {
	basename,
	dirname,
	isAbsolute,
	join,
	relative,
	resolve,
} from 'node:path'

import type { TestRunClient } from '@turystack/testing-client'

import { collectEvidence, type Evidence } from './evidence.js'
import { withEvidence } from './flow.js'
import { maestroArguments } from './maestro.js'
import { type Platform, type Scenario, slugOf } from './scenario.js'

/** A scenario and the file that declared it: its flow is relative to that file. */
export type ScenarioFile = {
	file: string
	scenario: Scenario
}

/** Runs a command and answers its exit code; the output goes to the terminal. */
export type Execute = (command: string, args: string[]) => Promise<number>

export type RunnerOptions = {
	/** Opens the execution's run: `new TestAudienceClient(readStageTarget())`. */
	audience: {
		openRun(): Promise<TestRunClient>
	}
	device: string
	execute?: Execute
	/** The folder every scenario's evidence and the manifest go to. */
	outputRoot: string
	platform: Platform
	scenarios: readonly ScenarioFile[]
}

export type ScenarioResult = Evidence & {
	/** Why it did not run to the end: the setup's or the flow's failure. */
	failure?: string
	folder: string
	passed: boolean
	platform: Platform
	report: string
	slug: string
	title: string
}

/** The file `runScenarios` writes beside the folders: every scenario and its evidence. */
export const MANIFEST_FILE = 'evidence.json'

const executeMaestro: Execute = (command, args) =>
	new Promise((done, fail) => {
		const child = spawn(command, args, {
			stdio: 'inherit',
		})

		child.on('error', fail)
		child.on('exit', (code) => done(code ?? 1))
	})

function flowPathOf(entry: ScenarioFile): string {
	const { flow } = entry.scenario

	return isAbsolute(flow) ? flow : resolve(dirname(entry.file), flow)
}

/**
 * Runs each scenario of the platform once, in order, inside one run of the
 * test audience.
 *
 * Per scenario: its setup creates what it needs through the run; its flow is
 * written beside the original with the recording and the step screenshots
 * (`withEvidence`) — beside it, so its own `runFlow` and `runScript` paths
 * still resolve — and removed after; `maestro test` runs it into the
 * scenario's folder. The manifest lists every scenario, failures included,
 * and the run is cleaned up at the end whatever happened.
 */
export async function runScenarios(
	options: RunnerOptions,
): Promise<ScenarioResult[]> {
	const execute = options.execute ?? executeMaestro
	const outputRoot = resolve(options.outputRoot)
	const run = await options.audience.openRun()
	const results: ScenarioResult[] = []

	await mkdir(outputRoot, {
		recursive: true,
	})

	try {
		for (const entry of options.scenarios) {
			const { scenario } = entry

			if (!scenario.platforms.includes(options.platform)) {
				continue
			}

			const slug = slugOf(scenario.title)
			const folder = join(outputRoot, options.platform, slug)
			const report = join(folder, 'report.xml')
			const flowPath = flowPathOf(entry)
			const evidenceFlow = join(
				dirname(flowPath),
				`.evidence-${basename(flowPath)}`,
			)
			let failure: string | undefined
			let passed = false

			await mkdir(folder, {
				recursive: true,
			})

			try {
				const environment =
					(await scenario.setup?.({
						platform: options.platform,
						run,
						tenant: (label) => run.createTenant(label ?? slug),
					})) ?? {}

				await writeFile(
					evidenceFlow,
					withEvidence(await readFile(flowPath, 'utf8')),
				)

				const exitCode = await execute(
					'maestro',
					maestroArguments({
						device: options.device,
						environment,
						flowFile: evidenceFlow,
						outputDir: folder,
						reportFile: report,
					}),
				)

				passed = exitCode === 0
				failure = passed ? undefined : `maestro exited with ${exitCode}`
			} catch (error) {
				failure = error instanceof Error ? error.message : String(error)
			} finally {
				await rm(evidenceFlow, {
					force: true,
				})
			}

			results.push({
				...(await collectEvidence(folder, outputRoot)),
				failure,
				folder: relative(outputRoot, folder),
				passed,
				platform: options.platform,
				report: relative(outputRoot, report),
				slug,
				title: scenario.title,
			})
		}
	} finally {
		await writeFile(
			join(outputRoot, MANIFEST_FILE),
			`${JSON.stringify(
				{
					platform: options.platform,
					run_id: run.runId,
					scenarios: results,
				},
				null,
				2,
			)}\n`,
		)
		await run.cleanup()
	}

	return results
}
