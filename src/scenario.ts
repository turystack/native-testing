import type { TestRunClient, TestTenant } from '@turystack/testing-client'

/** The platform a scenario runs on: an iOS simulator or an Android emulator. */
export type Platform = 'android' | 'ios'

/** What a scenario's setup reaches: the execution's run and the platform it runs on. */
export type ScenarioContext = {
	platform: Platform
	run: TestRunClient
	/** A tenant of the run, labelled by the scenario unless a label is given. */
	tenant(label?: string): Promise<TestTenant>
}

/** The variables a flow reads as `${NAME}`: what the setup created, as text. */
export type FlowEnvironment = Record<string, string>

/** One E2E scenario: a Maestro flow and what it needs created before it runs. */
export type Scenario = {
	/** The flow, relative to the scenario's file, or absolute. */
	flow: string
	platforms: readonly Platform[]
	setup?: (
		context: ScenarioContext,
	) => FlowEnvironment | Promise<FlowEnvironment>
	/** What the person does, in the product's words: the title of its evidence. */
	title: string
}

const PLATFORMS: readonly Platform[] = [
	'android',
	'ios',
]

/**
 * Declares a scenario: its title, its flow and the setup that creates its
 * people through the test audience. A scenario runs on both platforms unless
 * it names the ones it runs on.
 */
export function scenario(
	title: string,
	options: Omit<Scenario, 'platforms' | 'title'> & {
		platforms?: readonly Platform[]
	},
): Scenario {
	return {
		...options,
		platforms: options.platforms ?? PLATFORMS,
		title,
	}
}

/** A title as a folder name: lowercase, accents and symbols dropped. */
export function slugOf(title: string): string {
	return title
		.normalize('NFD')
		.replace(/[̀-ͯ]/g, '')
		.toLowerCase()
		.replace(/[^a-z0-9]+/g, '-')
		.replace(/^-+|-+$/g, '')
}
