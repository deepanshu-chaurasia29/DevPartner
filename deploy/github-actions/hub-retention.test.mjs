// All registry operations are simulated. Tests never use Docker Hub credentials.
import test from 'node:test'
import assert from 'node:assert/strict'
import { retainHubReleases, retentionPlan } from './hub-retention.mjs'

const v = n => `${'a'.repeat(40)}-${n}-1`
const parts = n => ['backend', 'frontend', 'compose'].map(p => `${p}-${v(n)}`)
const marker = n => `success-${1700000000000 + n}-${v(n)}`
const complete = n => [...parts(n), marker(n)]
const inventory = [...parts(6), ...[3, 1, 5, 4, 2].flatMap(complete)]

test('sixth release expires only the oldest verified version and all its tags', () => {
  const tags = [...inventory, ...parts(7), 'backend-1.0', 'latest', 'success-1700000000001-manual']
  assert.deepEqual(retentionPlan(tags, v(6)), { mark: true, remove: complete(1) })
})

test('a retry of the same version is not counted twice', () => {
  const tags = [...inventory, marker(6), `success-1700000000000-${v(6)}`]
  assert.deepEqual(retentionPlan(tags, v(6)), { mark: false, remove: complete(1) })
})

test('protect a redeployed version and rank others by verification time', () => {
  const tags = [...inventory, marker(6)]
  assert.deepEqual(retentionPlan(tags, v(1)), { mark: true, remove: complete(2) })
})

test('missing protected tags or malformed version block deletion', () => {
  assert.throws(() => retentionPlan(inventory.filter(t => t !== parts(4)[1]), v(6)), /Incomplete/)
  assert.throws(() => retentionPlan(inventory, '../other'), /Invalid/)
})

test('unmarked uploads cannot evict verified releases', () => {
  assert.deepEqual(retentionPlan([...parts(6), ...parts(5), ...complete(1)], v(6)).remove, [])
})

function mockRegistry(tags, calls) {
  return (...args) => {
    calls.push(args)
    if (args[0] === 'repo') return tags.join('\n')
    assert.equal(args[0], 'tag')
    assert.equal(args[1], `docker.io/example/devpartner:compose-${v(6)}`)
    assert.match(args[2], /^success-\d{13}-[a-f0-9]{40}-6-1$/)
  }
}

test('without delete credentials the success tag is still recorded', async () => {
  const calls = []
  await retainHubReleases('example', v(6), '', mockRegistry(inventory, calls), assert.fail)
  assert.equal(calls.length, 2)
})

test('recording failure stops all deletion', async () => {
  const registry = command => {
    if (command === 'repo') return inventory.join('\n')
    throw new Error('marker failed')
  }
  await assert.rejects(retainHubReleases('example', v(6), 'test', registry, assert.fail), /marker failed/)
})

test('delete only individual tags, stop on failure and retry the remainder later', async () => {
  const removed = []
  let blocked = true
  const request = async (url, opts) => {
    assert.equal(opts.redirect, 'error')
    if (opts.method === 'POST') {
      assert.equal(url, 'https://hub.docker.com/v2/auth/token')
      return { ok: true, json: async () => ({ access_token: 'fixture' }) }
    }
    assert.equal(opts.method, 'DELETE')
    assert.equal(opts.headers.Authorization, 'Bearer fixture')
    const prefix = 'https://hub.docker.com/v2/repositories/example/devpartner/tags/'
    assert.equal(url, prefix + complete(1)[removed.length] + '/')
    if (blocked && removed.length === 1) return { ok: false, status: 403 }
    removed.push(complete(1)[removed.length])
    return { ok: true }
  }
  const run = tags => retainHubReleases('example', v(6), 'test', mockRegistry(tags, []), request)
  await assert.rejects(run(inventory), /403/)
  assert.deepEqual(removed, [parts(1)[0]])
  blocked = false
  await run([...inventory.filter(t => !removed.includes(t)), marker(6)])
  assert.deepEqual(removed, complete(1))
})
