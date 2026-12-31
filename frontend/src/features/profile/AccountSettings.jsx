import { useState } from 'react'
import { FaGithub } from 'react-icons/fa6'
import { FcGoogle } from 'react-icons/fc'
import { LockKeyhole, Pencil } from 'lucide-react'
import { audiences } from './student'
import { changeLogin } from '../../shared/api/api'

const providers = { google:['Google', FcGoogle], github:['GitHub', FaGithub] }
const audienceName = { members:'All members', connections:'Connections', private:'Only me' }

// Display server-confirmed sign-in methods. A public GitHub URL has no effect on this list.
export default function AccountSettings({ session, edit }) {
  const [confirm, setConfirm] = useState('')
  const [busy, setBusy] = useState(false)
  const [failure, setFailure] = useState('')
  async function change(provider, disconnect) {
    setBusy(true)
    setFailure('')
    try {
      const result = await changeLogin(provider, disconnect, session.csrfToken)
      if (disconnect) location.replace(result.signedOut ? '/?unlinked=1' : '/profile?link=removed')
      else location.assign(result.url)
    } catch (error) { setFailure(error.message); setBusy(false) }
  }
  const methods = session.accounts
  return <div className="student-grid settings-grid">
    <section className="workspace-card student-section">
      <div className="section-title"><h2><LockKeyhole />Privacy</h2>
        <button type="button" className="section-edit" onClick={() => edit('privacy')}><Pencil size={15}/>Edit privacy</button></div>
      <p className="section-note">Profile visibility also applies to your cover, uploaded photo, résumé and contact details.</p>
      <dl className="setting-rows">
        {Object.entries(audiences).map(([key,label]) => {
          const value = session.user.privacy[key]
          return <div key={key}><dt>{label}</dt><dd>{value === 'private' && ['calls','messages'].includes(key) ? 'Nobody' : audienceName[value]}</dd></div>
        })}
      </dl>
    </section>
    <section className="workspace-card student-section">
      <h2>Connected accounts</h2>
      <p className="section-note">To add another login, verify your current account first and then the new one. Both will open this same profile.</p>
      {Object.entries(providers).map(([id,[name,Icon]]) => {
        const linked = methods.includes(id)
        return <div className="provider-entry" key={id}>
          <div className="login-method"><Icon size={22} aria-hidden="true" />
            <div><strong>{name}</strong><p>{session.activeProvider === id ? 'Signed in here' : linked ? 'Connected' : 'Not connected'}</p></div>
            {linked && methods.length === 1 ? <span>Only login</span> : !session.providers[id] ? <span>Unavailable</span> :
              <button className="secondary workspace-button" type="button" disabled={busy} onClick={() =>
                linked ? setConfirm(id) : change(id, false)}>{linked ? 'Disconnect' : 'Connect'}</button>}
          </div>
          {confirm === id && <div className="unlink-confirm">
            <p>Disconnect {name}? Sessions using this login will end. You can still sign in with {id === 'google' ? 'GitHub' : 'Google'}.</p>
            <div><button disabled={busy} onClick={() => setConfirm('')}>Cancel</button>
              <button className="delete-action" disabled={busy} onClick={() => change(id, true)}>Confirm disconnect</button></div>
          </div>}
        </div>
      })}
      {failure && <p className="warning" role="alert">{failure}</p>}
      <p className="section-note">A sign-in already used by another DevPartner account cannot be linked here.</p>
    </section>
  </div>
}
