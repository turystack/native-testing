import { parseAllDocuments, stringify } from 'yaml'

import { slugOf } from './scenario.js'

/** The file name of the flow's video, inside Maestro's `startRecording` folder. */
export const RECORDING_PATH = 'flow'

type Command = unknown

type FlowConfig = Record<string, unknown>

/** The label a command carries (`tapOn: { id: …, label: … }`), the step it names. */
function labelOf(command: Command): string | undefined {
	if (typeof command !== 'object' || command === null) {
		return undefined
	}

	const values = Object.values(command)

	if (values.length !== 1) {
		return undefined
	}

	const [options] = values

	if (typeof options !== 'object' || options === null) {
		return undefined
	}

	const { label } = options as {
		label?: unknown
	}

	return typeof label === 'string' && label.trim() !== '' ? label : undefined
}

function hookOf(config: FlowConfig, name: string): Command[] {
	const hook = config[name]

	return Array.isArray(hook) ? hook : []
}

/**
 * A flow as the runner runs it: the whole flow recorded, and a screenshot
 * after every labelled step.
 *
 * The recording starts in `onFlowStart` and stops in `onFlowComplete`, which
 * Maestro runs whether the flow passed or failed, so a failure keeps its video.
 * A step is a command with a `label` — the flow's own `test.step` — and the
 * screenshot after it is named by its order and its label, so the evidence
 * reads in the order the person went.
 */
export function withEvidence(source: string): string {
	const documents = parseAllDocuments(source)

	if (!Array.isArray(documents) || documents.length === 0) {
		throw new Error('the flow has no document')
	}

	const errors = documents.flatMap((document) => document.errors)

	if (errors.length > 0) {
		throw new Error(`the flow does not parse: ${errors[0]?.message}`)
	}

	const parts = documents.map((document) => document.toJS() as unknown)
	const config = (parts.length > 1 ? parts[0] : {}) as FlowConfig
	const commands = parts[parts.length - 1]

	if (!Array.isArray(commands)) {
		throw new Error('the flow has no list of commands after its config')
	}

	const stepped: Command[] = []
	let step = 0

	for (const command of commands) {
		stepped.push(command)

		const label = labelOf(command)

		if (label === undefined) {
			continue
		}

		step += 1
		stepped.push({
			takeScreenshot: {
				path: `${String(step).padStart(2, '0')}-${slugOf(label)}`,
			},
		})
	}

	const recorded: FlowConfig = {
		...config,
		onFlowComplete: [
			...hookOf(config, 'onFlowComplete'),
			'stopRecording',
		],
		onFlowStart: [
			{
				startRecording: {
					path: RECORDING_PATH,
				},
			},
			...hookOf(config, 'onFlowStart'),
		],
	}

	return `${stringify(recorded)}---\n${stringify(stepped)}`
}
