import test from 'node:test'
import assert from 'node:assert/strict'
import { minimumError } from '../src/features/discovery/discovery.js'
import { mergeMessages } from '../src/features/chat/messages.js'
import { discover } from '../src/shared/api/api.js'

test('search accepts blank and integer percentages without rounding invalid values', () => {
  for (const valid of [undefined, '', 0, '60', 100]) assert.equal(minimumError(valid), '')
  for (const invalid of [-1, '101', '50.5', 'NaN']) assert.match(minimumError(invalid), /whole number/)
})

test('invalid search shows a filter error instead of a save error', async t => {
  t.mock.method(globalThis, 'fetch', async () => new Response('', {status:400}))
  await assert.rejects(discover({required:'[]'},'test'), /filters/)
})

test('history merges with live events once and preserves large message IDs', () => {
  const ids = ['8','10','9007199254740992','9007199254740993'].map(id => ({ id }))
  assert.deepEqual(mergeMessages(ids.slice(0,3),ids.slice(2)),ids)
  assert.deepEqual(mergeMessages(ids.slice(2),ids.slice(0,2)),ids)
  assert.deepEqual(mergeMessages(ids.slice(0,3),ids.slice(3)),ids)
  assert.deepEqual(mergeMessages([ids[0],ids[2]], [ids[1],ids[3]]),ids)
  assert.deepEqual(mergeMessages(ids,[ids[1]]),ids)
  assert.deepEqual(mergeMessages([],ids),ids)
  assert.equal(mergeMessages(ids,[]),ids)
})
