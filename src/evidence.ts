import { readdir } from 'node:fs/promises'
import { join, relative } from 'node:path'

/** What a scenario left in its folder: its screenshots in order, and its video. */
export type Evidence = {
	screenshots: string[]
	videos: string[]
}

async function filesUnder(folder: string): Promise<string[]> {
	const entries = await readdir(folder, {
		withFileTypes: true,
	}).catch(() => [])
	const nested = await Promise.all(
		entries.map((entry) => {
			const path = join(folder, entry.name)

			return entry.isDirectory()
				? filesUnder(path)
				: Promise.resolve([
						path,
					])
		}),
	)

	return nested.flat()
}

/**
 * The evidence of one scenario, read from Maestro's artifact folder: every
 * `.png` sorted by name (the runner names them by step order), and every
 * `.mp4`. Paths are relative to `root`, so the manifest travels with the folder.
 */
export async function collectEvidence(
	folder: string,
	root: string,
): Promise<Evidence> {
	const files = (await filesUnder(folder))
		.map((file) => relative(root, file))
		.sort()

	return {
		screenshots: files.filter((file) => file.endsWith('.png')),
		videos: files.filter((file) => file.endsWith('.mp4')),
	}
}
