import {
	chmodSync,
	mkdtempSync,
	readFileSync,
	realpathSync,
	rmSync,
	writeFileSync,
} from 'node:fs'
import { createServer, type Server } from 'node:http'
import type { AddressInfo } from 'node:net'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { MANIFEST_FILE } from './runner.js'

let audience: Server
let folder: string
let printed: string[]
let refused: string[]
let requests: string[]

beforeEach(async () => {
	folder = realpathSync(mkdtempSync(join(tmpdir(), 'native-testing-')))
	printed = []
	refused = []
	requests = []
	audience = createServer((request, response) => {
		requests.push(`${request.method} ${request.url}`)
		response.end(
			JSON.stringify({
				run_id: 'e2e-1',
			}),
		)
	})
	await new Promise<void>((resolve) => {
		audience.listen(0, '127.0.0.1', resolve)
	})
	vi.resetModules()
	vi.stubEnv(
		'API_URL',
		`http://127.0.0.1:${(audience.address() as AddressInfo).port}`,
	)
	vi.stubEnv('PATH', folder)
	vi.stubEnv('STAGE', 'dev')
	vi.stubEnv('TEST_API_KEY', 'key-of-the-test')
	vi.spyOn(console, 'log').mockImplementation((line) => {
		printed.push(line)
	})
	vi.spyOn(console, 'error').mockImplementation((line) => {
		refused.push(line)
	})
	writeFileSync(join(folder, 'flow.yaml'), 'appId: x\n---\n- launchApp\n')
	// The only `maestro` there is: it fails the flow of the scenario called "Sai".
	writeFileSync(
		join(folder, 'maestro'),
		'#!/bin/sh\ncase "$*" in *ios/sai*) exit 1;; esac\n',
	)
	chmodSync(join(folder, 'maestro'), 0o755)
})

afterEach(async () => {
	process.exitCode = undefined
	vi.unstubAllEnvs()
	vi.restoreAllMocks()
	await new Promise<void>((resolve) => {
		audience.close(() => resolve())
		audience.closeAllConnections()
	})
	rmSync(folder, {
		force: true,
		recursive: true,
	})
})

/** Runs the command with `args`, and answers its exit code. */
async function run(...args: string[]) {
	vi.spyOn(process, 'argv', 'get').mockReturnValue([
		'node',
		'turystack-native-e2e',
		...args,
	])
	await import('./cli.js')

	return process.exitCode
}

function writeScenario(title: string) {
	const file = join(folder, `${title}.scenario.mjs`)

	writeFileSync(
		file,
		`export default ${JSON.stringify({
			flow: './flow.yaml',
			platforms: [
				'ios',
			],
			title,
		})}\n`,
	)

	return file
}

describe('turystack-native-e2e', () => {
	it('runs the scenarios in one run, and passes when all of them do', async () => {
		const output = join(folder, 'out')

		expect(
			await run(
				'--platform',
				'ios',
				'--device',
				'SIM-1',
				'--out',
				output,
				writeScenario('Entra'),
			),
		).toBe(0)
		expect(printed).toEqual([
			'✓ Entra — 0 screenshot(s), 0 video(s)',
		])
		expect(requests).toEqual([
			'POST /api/v1/test/runs',
			'DELETE /api/v1/test/runs/e2e-1',
		])
		expect(
			JSON.parse(readFileSync(join(output, MANIFEST_FILE), 'utf8')),
		).toMatchObject({
			platform: 'ios',
			run_id: 'e2e-1',
		})
	})

	it('fails when one scenario does, and says which and why', async () => {
		expect(
			await run(
				'--platform',
				'ios',
				'--device',
				'SIM-1',
				'--out',
				join(folder, 'out'),
				writeScenario('Entra'),
				writeScenario('Sai'),
			),
		).toBe(1)
		expect(printed).toEqual([
			'✓ Entra — 0 screenshot(s), 0 video(s)',
			'✗ Sai — 0 screenshot(s), 0 video(s): maestro exited with 1',
		])
	})

	it.each([
		[
			'no platform',
			[
				'--device',
				'SIM-1',
				'a.scenario.ts',
			],
		],
		[
			'a platform it does not have',
			[
				'--platform',
				'web',
				'--device',
				'SIM-1',
				'a.scenario.ts',
			],
		],
		[
			'no device',
			[
				'--platform',
				'android',
				'a.scenario.ts',
			],
		],
		[
			'no scenario',
			[
				'--platform',
				'ios',
				'--device',
				'SIM-1',
			],
		],
	])('shows how to use it with %s', async (_, args) => {
		expect(await run(...args)).toBe(2)
		expect(refused[0]).toMatch(
			/^turystack-native-e2e --platform <ios\|android>/,
		)
		expect(requests).toEqual([])
	})

	it('refuses a file that declares no scenario before it opens a run', async () => {
		const file = join(folder, 'empty.mjs')

		writeFileSync(file, 'export const title = "Entra"\n')

		await expect(
			run('--platform', 'ios', '--device', 'SIM-1', file),
		).rejects.toThrow(
			`${file} declares no scenario: export default scenario(…)`,
		)
		expect(requests).toEqual([])
	})
})
