export async function loadSession() {
  const res = await fetch('/api/session', { cache: 'no-store' })
  if (!res.ok) throw new Error('Cannot load your session.')
  return res.json()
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
