import {
	chmodSync,
	mkdtempSync,
	readdirSync,
	readFileSync,
	writeFileSync,
} from 'node:fs'
import { mkdir, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

import type { TestRunClient } from '@turystack/testing-client'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { maestroArguments } from './maestro.js'
import { type Execute, MANIFEST_FILE, runScenarios } from './runner.js'
import { scenario, slugOf } from './scenario.js'

function workspace() {
	const root = mkdtempSync(join(tmpdir(), 'native-testing-'))
	const flow = join(root, 'flows', 'sign-in.yaml')

	return {
		flow,
		output: join(root, 'out'),
		root,
		async writeFlow() {
			await mkdir(join(root, 'flows'), {
				recursive: true,
			})
			writeFileSync(
				flow,
				'appId: x\n---\n- launchApp\n- tapOn:\n    id: go\n    label: Entra\n',
			)
		},
	}
}

function fakeRun() {
	return {
		cleanup: vi.fn(async () => ({
			ledger_removed: true,
			run_id: 'e2e-1',
			tables: {},
		})),
		createTenant: vi.fn(async (label: string) => ({
			email: `${label}@e2e.test`,
			organization_id: 'org_1',
			phone: '+12015550100',
			user_id: 'usr_1',
		})),
		runId: 'e2e-1',
	} as unknown as TestRunClient & {
		cleanup: ReturnType<typeof vi.fn>
		createTenant: ReturnType<typeof vi.fn>
	}
}

/** Maestro as the runner sees it: writes a screenshot and a video into the output folder. */
function maestroThatPasses(exitCode = 0): Execute & ReturnType<typeof vi.fn> {
	return vi.fn(async (_command: string, args: string[]) => {
		const outputDir = args[args.indexOf('--test-output-dir') + 1] as string

		await mkdir(join(outputDir, 'takeScreenshot'), {
			recursive: true,
		})
		await mkdir(join(outputDir, 'startRecording'), {
			recursive: true,
		})
		await writeFile(join(outputDir, 'takeScreenshot', '01-entra.png'), '')
		await writeFile(join(outputDir, 'startRecording', 'flow.mp4'), '')

		return exitCode
	})
}

describe('maestroArguments', () => {
	it('puts the device before test, and each variable as --env', () => {
		expect(
			maestroArguments({
				device: 'SIM-1',
				environment: {
					NAME: 'Ana',
					PHONE: '+12015550100',
				},
				flowFile: '/flows/a.yaml',
				outputDir: '/out/a',
				reportFile: '/out/a/report.xml',
			}),
		).toEqual([
			'--device',
			'SIM-1',
			'test',
			'--test-output-dir',
			'/out/a',
			'--format',
			'junit',
			'--output',
			'/out/a/report.xml',
			'--env',
			'NAME=Ana',
			'--env',
			'PHONE=+12015550100',
			'/flows/a.yaml',
		])
	})
})

describe('slugOf', () => {
	it('names a folder by the title, accents and symbols dropped', () => {
		expect(slugOf('Cadastra o equipamento (prancha)')).toBe(
			'cadastra-o-equipamento-prancha',
		)
	})
})

describe('runScenarios', () => {
	it('runs the flow with what the setup created, and lists its evidence', async () => {
		const space = workspace()
		const run = fakeRun()
		const execute = maestroThatPasses()

		await space.writeFlow()

		const results = await runScenarios({
			audience: {
				openRun: async () => run,
			},
			device: 'SIM-1',
			execute,
			outputRoot: space.output,
			platform: 'ios',
			scenarios: [
				{
					file: join(space.root, 'flows', 'sign-in.scenario.ts'),
					scenario: scenario('Entra pelo celular', {
						flow: './sign-in.yaml',
						async setup({ tenant }) {
							const person = await tenant()

							return {
								PHONE: String(person.phone),
							}
						},
					}),
				},
			],
		})

		expect(run.createTenant).toHaveBeenCalledWith('entra-pelo-celular')
		expect(execute.mock.calls[0]?.[1]).toContain('PHONE=+12015550100')
		expect(results).toEqual([
			{
				failure: undefined,
				folder: 'ios/entra-pelo-celular',
				passed: true,
				platform: 'ios',
				report: 'ios/entra-pelo-celular/report.xml',
				screenshots: [
					'ios/entra-pelo-celular/takeScreenshot/01-entra.png',
				],
				slug: 'entra-pelo-celular',
				title: 'Entra pelo celular',
				videos: [
					'ios/entra-pelo-celular/startRecording/flow.mp4',
				],
			},
		])
		expect(
			JSON.parse(readFileSync(join(space.output, MANIFEST_FILE), 'utf8')),
		).toMatchObject({
			platform: 'ios',
			run_id: 'e2e-1',
			scenarios: [
				{
					passed: true,
				},
			],
		})
		expect(run.cleanup).toHaveBeenCalledOnce()
	})

	it('runs the wrapped flow beside the original, and removes it after', async () => {
		const space = workspace()
		const execute = maestroThatPasses()

		await space.writeFlow()
		await runScenarios({
			audience: {
				openRun: async () => fakeRun(),
			},
			device: 'SIM-1',
			execute,
			outputRoot: space.output,
			platform: 'ios',
			scenarios: [
				{
					file: join(space.root, 'flows', 'x.scenario.ts'),
					scenario: scenario('Entra', {
						flow: './sign-in.yaml',
					}),
				},
			],
		})

		const args = execute.mock.calls[0]?.[1] as string[]

		expect(args.at(-1)).toBe(
			join(space.root, 'flows', '.evidence-sign-in.yaml'),
		)
		expect(readdirSync(join(space.root, 'flows'))).toEqual([
			'sign-in.yaml',
		])
	})

	it('records a failed flow and a failed setup, and still cleans the run up', async () => {
		const space = workspace()
		const run = fakeRun()

		await space.writeFlow()

		const results = await runScenarios({
			audience: {
				openRun: async () => run,
			},
			device: 'SIM-1',
			execute: maestroThatPasses(1),
			outputRoot: space.output,
			platform: 'android',
			scenarios: [
				{
					file: join(space.root, 'flows', 'a.scenario.ts'),
					scenario: scenario('Falha no fluxo', {
						flow: './sign-in.yaml',
					}),
				},
				{
					file: join(space.root, 'flows', 'b.scenario.ts'),
					scenario: scenario('Falha no setup', {
						flow: './sign-in.yaml',
						setup: () => {
							throw new Error('no tenant')
						},
					}),
				},
			],
		})

		expect(
			results.map((result) => [
				result.title,
				result.passed,
				result.failure,
				result.videos.length,
			]),
		).toEqual([
			[
				'Falha no fluxo',
				false,
				'maestro exited with 1',
				1,
			],
			[
				'Falha no setup',
				false,
				'no tenant',
				0,
			],
		])
		expect(run.cleanup).toHaveBeenCalledOnce()
	})

	it('skips a scenario of another platform', async () => {
		const space = workspace()
		const execute = maestroThatPasses()

		await space.writeFlow()

		const results = await runScenarios({
			audience: {
				openRun: async () => fakeRun(),
			},
			device: 'emulator-5554',
			execute,
			outputRoot: space.output,
			platform: 'android',
			scenarios: [
				{
					file: join(space.root, 'flows', 'a.scenario.ts'),
					scenario: scenario('Só no iOS', {
						flow: './sign-in.yaml',
						platforms: [
							'ios',
						],
					}),
				},
			],
		})

		expect(results).toEqual([])
		expect(execute).not.toHaveBeenCalled()
	})
})

describe('runScenarios with the maestro on the PATH', () => {
	afterEach(() => {
		vi.unstubAllEnvs()
	})

	/** The result of one scenario, its flow absolute, with `script` as the only `maestro` there is. */
	async function runWith(script: string | undefined) {
		const space = workspace()

		await space.writeFlow()

		if (script !== undefined) {
			const program = join(space.root, 'maestro')

			writeFileSync(program, `#!/bin/sh\n${script}\n`)
			chmodSync(program, 0o755)
		}

		vi.stubEnv('PATH', space.root)

		const [result] = await runScenarios({
			audience: {
				openRun: async () => fakeRun(),
			},
			device: 'SIM-1',
			outputRoot: space.output,
			platform: 'ios',
			scenarios: [
				{
					file: '/elsewhere/a.scenario.ts',
					scenario: scenario('Entra', {
						flow: space.flow,
					}),
				},
			],
		})

		return {
			...space,
			result,
		}
	}

	it('calls it with the arguments of the run', async () => {
		const { result, root } = await runWith(
			'echo "$@" > "$(/usr/bin/dirname "$0")/asked"',
		)

		expect(result).toMatchObject({
			failure: undefined,
			passed: true,
		})
		expect(readFileSync(join(root, 'asked'), 'utf8')).toMatch(
			/^--device SIM-1 test .*\/flows\/\.evidence-sign-in\.yaml\n$/,
		)
	})

	it.each([
		[
			'its own exit code',
			'exit 3',
			'maestro exited with 3',
		],
		[
			'1 when a signal ends it',
			'kill -KILL $$',
			'maestro exited with 1',
		],
		[
			'that it is not installed',
			undefined,
			'spawn maestro ENOENT',
		],
	])('fails with %s', async (_, script, failure) => {
		const { result } = await runWith(script)

		expect(result).toMatchObject({
			failure,
			passed: false,
		})
	})
})

describe('a setup that throws something other than an error', () => {
	it('keeps it as the reason', async () => {
		const space = workspace()

		await space.writeFlow()

		const [result] = await runScenarios({
			audience: {
				openRun: async () => fakeRun(),
			},
			device: 'SIM-1',
			execute: maestroThatPasses(),
			outputRoot: space.output,
			platform: 'ios',
			scenarios: [
				{
					file: join(space.root, 'flows', 'a.scenario.ts'),
					scenario: scenario('Entra', {
						flow: './sign-in.yaml',
						setup: () => Promise.reject('no phone left'),
					}),
				},
			],
		})

		expect(result?.failure).toBe('no phone left')
	})
})
