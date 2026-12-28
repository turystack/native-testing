#!/usr/bin/env node
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'
import { parseArgs } from 'node:util'

import { readStageTarget, TestAudienceClient } from '@turystack/testing-client'

import { runScenarios, type ScenarioFile } from './runner.js'
import type { Platform, Scenario } from './scenario.js'

const USAGE =
	'turystack-native-e2e --platform <ios|android> --device <udid|serial> [--out e2e-results/native] <scenario files…>'

function isPlatform(value: string | undefined): value is Platform {
	return value === 'ios' || value === 'android'
}

/** The scenario a file declares as its default export (`export default scenario(…)`). */
async function scenarioOf(file: string): Promise<ScenarioFile> {
	const path = resolve(file)
	const module = (await import(pathToFileURL(path).href)) as {
		default?: Scenario
	}

	if (!module.default?.flow) {
		throw new Error(`${file} declares no scenario: export default scenario(…)`)
	}

	return {
		file: path,
		scenario: module.default,
	}
}

async function main(): Promise<number> {
	const { positionals, values } = parseArgs({
		allowPositionals: true,
		options: {
			device: {
				type: 'string',
			},
			out: {
				default: 'e2e-results/native',
				type: 'string',
			},
			platform: {
				type: 'string',
			},
		},
	})

	if (
		!isPlatform(values.platform) ||
		!values.device ||
		positionals.length === 0
	) {
		console.error(USAGE)
		return 2
	}

	const scenarios = await Promise.all(positionals.map(scenarioOf))
	const results = await runScenarios({
		audience: new TestAudienceClient(readStageTarget()),
		device: values.device,
		outputRoot: values.out,
		platform: values.platform,
		scenarios,
	})
	const failed = results.filter((result) => !result.passed)

	for (const result of results) {
		console.log(
			`${result.passed ? '✓' : '✗'} ${result.title} — ${result.screenshots.length} screenshot(s), ${result.videos.length} video(s)${result.failure ? `: ${result.failure}` : ''}`,
		)
	}

	return failed.length === 0 ? 0 : 1
}

process.exitCode = await main()
