import { test } from 'node:test'
import assert from 'node:assert/strict'
import { build } from 'vite'

test('defers workspace code and budgets two seconds for sign-in artwork at 1.6 Mbps', async () => {
  const result = await build({ logLevel: 'silent', build: { write: false } })
  const files = [result].flat().flatMap(bundle => bundle.output)
  const entry = files.find(file => file.type === 'chunk' && file.isEntry)
  assert.ok(entry, 'Expected the sign-in entry point')
  const initial = Object.keys(entry.modules)
  assert.ok(!initial.some(path => /\/(Dashboard|VoiceCalling|ChatPanel|Workspace)\.jsx$/.test(path)),
    'Load the authenticated workspace only after sign-in')

  const images = files.filter(file => file.type === 'asset' && file.fileName.startsWith('assets/community-'))
  assert.ok(images.length > 0, 'Expected the bundled sign-in artwork')

  // Each visitor downloads just one size. Reserve the rest of the 10 seconds for the app and API.
  const maxBytes = 1_600_000 / 8 * 2
  for (const image of images) {
    assert.ok(image.source.length <= maxBytes, `${image.fileName} exceeds ${maxBytes} bytes`)
  }
})
