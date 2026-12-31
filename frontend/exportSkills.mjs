// Export the same canonical names and aliases used by autocomplete. Run after catalogue changes.
import { writeFile } from 'node:fs/promises'
import { createLibrary } from './skillAssets.js'

const { entries } = createLibrary()
const lines = entries.map(([name, , ...aliases]) => [name, ...aliases].join('\t'))
await writeFile(new URL('../backend/src/main/resources/skill-names.tsv', import.meta.url), lines.join('\n') + '\n')
