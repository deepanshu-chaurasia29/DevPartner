import { useState } from 'react'

export default function Avatar({ user }) {
  const [broken, setBroken] = useState(null)
  const name = user.name?.trim() || user.username || 'Developer'
  const initials = name.split(/\s+/).slice(0, 2).map(word => Array.from(word)[0]).join('')
  const tone = (name.codePointAt(0) + name.length) % 4
  return <div className="avatar" data-tone={tone} aria-hidden="true">
    {user.avatar && broken !== user.avatar
      ? <img src={user.avatar} referrerPolicy="no-referrer" alt="" onError={() => setBroken(user.avatar)} />
      : initials.toUpperCase()}
  </div>
}

export function DeveloperIdentity({ name, username, avatar }) {
  const label = name || username || 'Developer'
  return <div className="developer-identity">
    <Avatar user={{ name: label, avatar }} />
    <div className="developer-info">
      <strong>{label}</strong>
      {username && <span>@{username}</span>}
    </div>
  </div>
}
