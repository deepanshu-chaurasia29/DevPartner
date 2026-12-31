// Mark verified releases and expire older tags without deleting shared image digests.
import { execFileSync } from 'node:child_process'
import { pathToFileURL } from 'node:url'

const versionPattern = /^[a-f0-9]{40}-[0-9]{1,20}-[0-9]{1,10}$/
const releaseTags = version => ['backend', 'frontend', 'compose'].map(part => `${part}-${version}`)

export function retentionPlan(tags, current) {
  if (!versionPattern.test(current)) throw new Error('Invalid release version')
  const inventory = new Set(tags)
  const releases = new Map()
  // The current version is always protected, including a retry of an earlier run.
  releases.set(current, [])
  const markers = tags.filter(t => /^success-[0-9]{13}-/.test(t)).sort().reverse()
  for (const marker of markers) {
    const version = marker.slice('success-0000000000000-'.length)
    if (!versionPattern.test(version)) continue
    if (!releases.has(version)) releases.set(version, [])
    releases.get(version).push(marker)
  }
  const keep = [...releases.keys()].slice(0, 5)
  for (const version of keep) {
    if (!releaseTags(version).every(t => inventory.has(t))) {
      throw new Error('Incomplete Docker Hub inventory for a protected release. Cleanup stopped.')
    }
  }

  const remove = []
  for (const [version, successTags] of releases) {
    if (keep.includes(version)) continue
    // Remove markers last so a partially deleted version can be retried.
    remove.push(...releaseTags(version).filter(t => inventory.has(t)), ...successTags)
  }
  const alreadyLatest = markers.length > 0 && markers[0] === releases.get(current)[0]
  return { mark: !alreadyLatest, remove }
}

async function deleteTags(user, secret, tags, request) {
  const auth = await request('https://hub.docker.com/v2/auth/token', {
    method: 'POST', redirect: 'error', signal: AbortSignal.timeout(20000),
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ identifier: user, secret })
  })
  if (!auth.ok) throw new Error(`Docker Hub login failed (HTTP ${auth.status})`)
  const { access_token: token } = await auth.json()
  if (!token) throw new Error('Missing Docker Hub access token')

  for (const tag of tags) {
    // Use the single-tag endpoint used by docker/hub-tool. Never delete a manifest by digest.
    const url = `https://hub.docker.com/v2/repositories/${user}/devpartner/tags/${tag}/`
    const response = await request(url, {
      method: 'DELETE', redirect: 'error', signal: AbortSignal.timeout(20000),
      headers: { Authorization: `Bearer ${token}` }
    })
    if (!response.ok) throw new Error(`Cannot remove ${tag} (HTTP ${response.status}). Stopping cleanup.`)
  }
}

function oras(...args) {
  return execFileSync('oras', args, { encoding: 'utf8', timeout: 60000 })
}

export async function retainHubReleases(user, current, secret, registry = oras, request = fetch) {
  if (!user || !/^[a-z0-9][a-z0-9_-]*$/.test(user)) throw new Error('Invalid Docker Hub username')
  const repository = `docker.io/${user}/devpartner`
  const tags = registry('repo', 'tags', repository).trim().split(/\s+/)
  const { mark, remove } = retentionPlan(tags, current)
  if (mark) {
    registry('tag', `${repository}:compose-${current}`, `success-${Date.now()}-${current}`)
  }
  if (secret && remove.length) await deleteTags(user, secret, remove, request)
  return secret ? remove : []
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const { HUB_USER, VERSION, DOCKERHUB_CLEANUP_TOKEN } = process.env
  delete process.env.DOCKERHUB_CLEANUP_TOKEN
  const removed = await retainHubReleases(HUB_USER, VERSION, DOCKERHUB_CLEANUP_TOKEN)
  if (!DOCKERHUB_CLEANUP_TOKEN) {
    console.warn('::warning::Set DOCKERHUB_CLEANUP_TOKEN to enable Docker Hub deletion. No tags removed.')
  }
  for (const tag of removed) console.log(`Removed Docker Hub tag ${tag}`)
}
