import { test } from 'node:test'
import assert from 'node:assert/strict'
import { loadChatHistory, discover, loadDirectory, updateSkills } from '../src/shared/api/api.js'

test('a stale skill edit sends its starting list and returns the latest saved profile for review', async t => {
  const current = { name: 'Student', skills: ['Java', 'Rust'] }
  const draft = ['Java', 'Go']
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(url, '/api/me/skills')
    assert.equal(options.method, 'PUT')
    assert.equal(options.headers['X-CSRF-TOKEN'], 'session-token')
    assert.deepEqual(JSON.parse(options.body), { skills: draft, originalSkills: ['Java'] })
    return Response.json({ detail: 'Review the latest skills', current }, { status: 409 })
  })
  await assert.rejects(updateSkills(draft, ['Java'], 'session-token'), error => {
    assert.deepEqual(error.current, current)
    return true
  })
  assert.deepEqual(draft, ['Java', 'Go'])
})

test('Discover posts current filters and exposes a failed read', async t => {
  const { signal } = new AbortController()
  const query = { mode: 'PROJECT', required: 'React', page: 1 }
  let calls = 0
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(url, '/api/me/discovery')
    assert.equal(options.signal, signal)
    assert.equal(options.headers['X-CSRF-TOKEN'], 'session-token')
    assert.deepEqual(JSON.parse(options.body), query)
    return ++calls === 1 ? Response.json({ results: [], hasNext: false }) : new Response(null,{status:503})
  })
  assert.deepEqual(await discover(query, 'session-token', signal), {results:[],hasNext:false})
  await assert.rejects(discover(query, 'session-token', signal), /Could not load developers/)
})

test('directory keeps the selected chat while paging', async t => {
  t.mock.method(globalThis, 'fetch', async url => {
    assert.equal(url, '/api/me/network/partners?before=42&selected=peer')
    return Response.json({ people: [], selected: {developerKey:'peer'} })
  })
  assert.equal((await loadDirectory('partners','42','peer')).selected.developerKey,'peer')
})

test('a failed chat page can be requested again with the same conversation and cursor', async t => {
  const requests = []
  t.mock.method(globalThis, 'fetch', async url => {
    requests.push(url)
    if (requests.length === 1) return new Response(null, { status: 503 })
    return Response.json({ messages: [{ id: '10' }], before: null })
  })
  await assert.rejects(loadChatHistory('partner', null), /Could not load messages/)
  const latest = await loadChatHistory('partner', null)
  await loadChatHistory('partner', latest.messages[0].id)
  const path = '/api/me/connections/partner/messages'
  assert.deepEqual(requests, [path, path, path + '?before=10'])
})
