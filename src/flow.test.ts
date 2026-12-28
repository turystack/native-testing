import { describe, expect, it } from 'vitest'
import { parseAllDocuments } from 'yaml'

import { withEvidence } from './flow.js'

function partsOf(source: string): unknown[] {
	return parseAllDocuments(source).map((document) => document.toJS())
}

const FLOW = `appId: br.com.acme.member
---
- launchApp
- tapOn:
    id: sign-in
    label: Abre o login
- inputText: \${PHONE}
- tapOn:
    text: Entrar
    label: Entra com o código
`

describe('withEvidence', () => {
	it('records the whole flow, from its start to its end, pass or fail', () => {
		const [config] = partsOf(withEvidence(FLOW))

		expect(config).toEqual({
			appId: 'br.com.acme.member',
			onFlowComplete: [
				'stopRecording',
			],
			onFlowStart: [
				{
					startRecording: {
						path: 'flow',
					},
				},
			],
		})
	})

	it('takes a screenshot after each labelled step, named by its order and label', () => {
		const [, commands] = partsOf(withEvidence(FLOW))

		expect(commands).toEqual([
			'launchApp',
			{
				tapOn: {
					id: 'sign-in',
					label: 'Abre o login',
				},
			},
			{
				takeScreenshot: {
					path: '01-abre-o-login',
				},
			},
			{
				// biome-ignore lint/suspicious/noTemplateCurlyInString: the flow's own variable, as Maestro reads it.
				inputText: '${PHONE}',
			},
			{
				tapOn: {
					label: 'Entra com o código',
					text: 'Entrar',
				},
			},
			{
				takeScreenshot: {
					path: '02-entra-com-o-codigo',
				},
			},
		])
	})

	it("keeps the flow's own hooks, inside the recording", () => {
		const [config] = partsOf(
			withEvidence(`appId: x
onFlowStart:
  - runFlow: login.yaml
onFlowComplete:
  - runScript: teardown.js
---
- launchApp
`),
		)

		expect(config).toMatchObject({
			onFlowComplete: [
				{
					runScript: 'teardown.js',
				},
				'stopRecording',
			],
			onFlowStart: [
				{
					startRecording: {
						path: 'flow',
					},
				},
				{
					runFlow: 'login.yaml',
				},
			],
		})
	})

	it('refuses a flow with no list of commands', () => {
		expect(() => withEvidence('appId: x\n')).toThrow(
			'the flow has no list of commands after its config',
		)
	})

	it('refuses a flow that does not parse', () => {
		expect(() => withEvidence('appId: [\n---\n- launchApp\n')).toThrow(
			/the flow does not parse/,
		)
	})
})
