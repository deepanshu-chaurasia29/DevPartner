import { useState } from 'react'

export default function Avatar({ user }) {
  const [broken, setBroken] = useState(false)
  const name = user.name?.trim() || user.username || 'Developer'
  const initials = name.split(/\s+/).slice(0, 2).map(word => Array.from(word)[0]).join('')
  return <div className="avatar" aria-hidden="true">
    {user.avatar && !broken
      ? <img src={user.avatar} referrerPolicy="no-referrer" alt="" onError={() => setBroken(true)} />
      : initials.toUpperCase()}
  </div>
}

export function DeveloperIdentity({ name, username }) {
  const label = name || username || 'Developer'
  return <div className="developer-identity">
    <Avatar user={{ name: label }} />
    <div className="developer-info">
      <strong>{label}</strong>
      {username && <span>@{username}</span>}
    </div>
  </div>
}
