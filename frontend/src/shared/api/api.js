export async function loadSession() {
  const res = await fetch('/api/session', { cache: 'no-store' })
  if (!res.ok) throw new Error('Cannot load your session.')
  return res.json()
}

export async function sendConnectionRequest(recipientKey, csrf, introduction) {
  const res = await fetch('/api/me/connection-requests', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': csrf },
    body: JSON.stringify({ recipientKey, introduction }),
  })
  if (res.status === 401 || res.status === 403) {
    throw new Error('Your session expired. Refresh this page and sign in again.')
  }
  if (res.status === 404 || res.status === 409) {
    throw new Error('This match is no longer available. Search again to refresh your results.')
  }
  if (!res.ok) throw new Error('Could not send the connection request. Please try again.')
}

export const loadCounts = signal => studentRequest('me/network', 'GET', null, null, signal)
export function loadDirectory(section, before, selected, signal) {
  const params = new URLSearchParams()
  if (before) params.set('before', before)
  if (selected) params.set('selected', selected)
  return studentRequest('me/network/' + section + '?' + params, 'GET', null, null, signal)
}
export const markRead = (peer, through, csrf) =>
  studentRequest('me/connections/' + peer + '/read/' + through, 'POST', null, csrf)

export async function loadChatHistory(developerKey, before, signal) {
  const path = '/api/me/connections/' + encodeURIComponent(developerKey) + '/messages'
  const query = before === null ? '' : '?before=' + encodeURIComponent(before)
  const res = await fetch(path + query, { cache: 'no-store', signal })
  if (res.status === 401) throw new Error('Your session expired. Refresh and sign in again.')
  if (res.status === 403) throw new Error('Chat is available after a connection request is accepted.')
  if (!res.ok) throw new Error('Could not load messages. Please try again.')
  return res.json()
}

export async function respondToConnectionRequest(senderKey, decision, csrf) {
  const path = '/api/me/connection-requests/' + encodeURIComponent(senderKey) + '/' + decision
  const res = await fetch(path, {
    method: 'POST',
    headers: { 'X-CSRF-TOKEN': csrf },
  })
  if (res.status === 401 || res.status === 403) {
    throw new Error('Your session expired. Refresh this page and sign in again.')
  }
  if (res.status === 404 || res.status === 409) {
    throw new Error('This request has changed. Your connection requests are being refreshed.')
  }
  if (!res.ok) throw new Error('Could not update this request. Please try again.')
}

export async function updateSkills(skills, originalSkills, csrf) {
  const res = await fetch('/api/me/skills', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': csrf },
    body: JSON.stringify({ skills, originalSkills }),
  })
  if (res.status === 401 || res.status === 403) {
    throw new Error('Your session expired. Refresh this page and sign in again.')
  }
  if (res.status === 409) {
    const problem = await res.json()
    throw Object.assign(new Error(problem.detail), { current: problem.current })
  }
  if (res.status === 400) {
    const problem = await res.json().catch(() => null)
    throw new Error(problem?.detail || 'Check your skill names and try again.')
  }
  if (!res.ok) throw new Error('Could not save your skills. Please try again.')
  return res.json()
}

export async function signOut(csrf) {
  const res = await fetch('/api/logout', { method: 'POST', headers: { 'X-CSRF-TOKEN': csrf } })
  if (!res.ok && res.status !== 403 && res.status !== 401) throw new Error('Could not sign out.')
}

// Profile writes share CSRF and error handling. The browser sets the multipart boundary for files.
async function studentRequest(path, method, payload, csrf, signal) {
  const file = payload instanceof FormData
  const headers = csrf ? { 'X-CSRF-TOKEN': csrf } : {}
  if (payload && !file) headers['Content-Type'] = 'application/json'
  const res = await fetch('/api/' + path, { method, headers, cache: 'no-store', signal,
    body: file ? payload : payload ? JSON.stringify(payload) : undefined })
  if (res.status === 204) return
  if (res.ok) return res.json()
  const problem = await res.json().catch(() => null)
  if ([401, 403].includes(res.status)) throw new Error('Sign in again to continue.')
  if (path === 'me/discovery') {
    throw new Error(res.status === 400 ? 'Check your filters and skill names. Use at most 30 skills.'
      : 'Could not load developers. Please try again.')
  }
  if (res.status === 404) throw new Error('This profile is private or unavailable.')
  if (res.status === 409) throw new Error(problem?.detail || 'This information changed. Reload and review it before saving.')
  if (res.status === 413) throw new Error('Choose a file no larger than 5 MB.')
  if (method === 'GET') throw new Error('Could not load this information. Please try again.')
  throw new Error(problem?.detail || 'Could not save your changes. Check the details and try again.')
}

export const saveStudent = (edit, csrf) => studentRequest('me/student', 'PUT', edit, csrf)
export const discover = (query, csrf, signal) => studentRequest('me/discovery', 'POST', query, csrf, signal)
export const sendFeedback = (id, action, csrf) => studentRequest('me/discovery/' + id + '/' + action, 'POST', null, csrf)
export const getWorked = (id, signal) => studentRequest('me/discovery/' + id + '/worked', 'GET', null, null, signal)
export const getVisitor = (id, signal) => studentRequest('profiles/' + encodeURIComponent(id), 'GET', null, null, signal)
export const changeLogin = (provider, disconnect, csrf) => studentRequest(
  'me/accounts/' + provider + (disconnect ? '/disconnect' : '/link'), 'POST', disconnect ? { confirmed: true } : null, csrf)
export function changeFile(kind, file, revision, csrf) {
  const data = new FormData()
  if (file) data.append('file', file, kind === 'cover' ? 'cover.jpg' : 'resume.pdf')
  return studentRequest('me/files/' + kind + '?revision=' + revision, file ? 'POST' : 'DELETE', file ? data : null, csrf)
}

export const changeRelationship = (id, action, csrf) =>
  studentRequest('me/relationships/' + id + '/' + action, 'POST', null, csrf)
export const recordImpressions = (ids, csrf) => studentRequest('me/discovery/impressions', 'POST', ids, csrf)
