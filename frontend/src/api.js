export async function loadSession() {
  const res = await fetch('/api/session', { cache: 'no-store' })
  if (!res.ok) throw new Error('Cannot load your session.')
  return res.json()
}

export async function searchMatches() {
  const res = await fetch('/api/me/matches', { cache: 'no-store' })
  if (res.status === 401 || res.status === 403) {
    throw new Error('Your session expired. Refresh this page and sign in again.')
  }
  if (!res.ok) throw new Error('Could not search for developers. Please try again.')
  return res.json()
}

export async function sendConnectionRequest(recipientKey, csrf) {
  const res = await fetch('/api/me/connection-requests', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': csrf },
    body: JSON.stringify({ recipientKey }),
  })
  if (res.status === 401 || res.status === 403) {
    throw new Error('Your session expired. Refresh this page and sign in again.')
  }
  if (res.status === 404 || res.status === 409) {
    throw new Error('This match is no longer available. Search again to refresh your results.')
  }
  if (!res.ok) throw new Error('Could not send the connection request. Please try again.')
}

export async function loadIncomingConnectionRequests(signal) {
  const res = await fetch('/api/me/connection-requests', { cache: 'no-store', signal })
  if (!res.ok) throw new Error('Could not load connection requests.')
  return res.json()
}

export async function loadConnections(signal) {
  const res = await fetch('/api/me/connections', { cache: 'no-store', signal })
  if (!res.ok) throw new Error('Could not load your connections.')
  return res.json()
}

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

export async function updateSkills(skills, csrf) {
  const res = await fetch('/api/me/skills', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': csrf },
    body: JSON.stringify({ skills }),
  })
  if (res.status === 401 || res.status === 403) {
    throw new Error('Your session expired. Refresh this page and sign in again.')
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
