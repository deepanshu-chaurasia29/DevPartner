import { useEffect, useRef, useState } from 'react'
import { Camera, Check, X } from 'lucide-react'
import Avatar from '../../shared/components/Avatar'
import { checkField, fields, preparePhoto } from './profile'
import { StudentFields, checkUsername } from './StudentFields'

// Keep a private draft while the dialog is open. Cancel discards it without changing the dashboard.
export default function ProfileEditor({ user, save, close }) {
  const dialog = useRef(null)
  const file = useRef(null)
  const [draft, setDraft] = useState(() => Object.fromEntries(fields.map(({ key }) => [key, user[key] || ''])))
  const [errors, setErrors] = useState({})
  const [identity, setIdentity] = useState({ username: user.username || '', languages: user.student?.fields.languages || '',
    contactEmail: user.student?.fields.contactEmail || '' })
  const [photo, setPhoto] = useState(null)
  const [photoError, setPhotoError] = useState('')
  const [failure, setFailure] = useState('')
  const [busy, setBusy] = useState('')
  const avatar = photo ?? user.avatar

  useEffect(() => {
    dialog.current.showModal()
  }, [])

  async function selectPhoto(event) {
    const selected = event.target.files[0]
    if (!selected) return
    event.target.value = ''
    setBusy('photo')
    setPhotoError('')
    try {
      setPhoto(await preparePhoto(selected))
    } catch (error) {
      setPhotoError(error.message)
    } finally {
      setBusy('')
    }
  }

  async function submit(event) {
    event.preventDefault()
    if (busy) return
    const issues = Object.fromEntries(fields.map(field => [field.key, checkField(field, draft[field.key])]))
    setErrors(issues)
    const invalid = fields.find(field => issues[field.key])
    if (invalid) {
      event.currentTarget.elements.namedItem(invalid.key).focus()
      return
    }
    if (photoError) {
      dialog.current.querySelector('.choose-photo').focus()
      return
    }
    setBusy('save')
    setFailure('')
    try {
      const details = Object.fromEntries(fields.map(({ key }) => [key, draft[key].trim()]))
      if (user.student) checkUsername(identity.username)
      await save({ ...details, revision: user.revision ?? 0, photo }, identity)
      dialog.current.close()
    } catch (error) {
      setFailure(error.message)
      setBusy('')
    }
  }

  return <dialog className="profile-editor" ref={dialog} aria-labelledby="edit-title" onClose={close}
    onCancel={event => { if (busy) event.preventDefault() }}>
    <form onSubmit={submit} noValidate>
      <div className="guide-heading">
        <h2 id="edit-title">Edit profile</h2>
        <button type="button" aria-label="Close" disabled={!!busy} onClick={() => dialog.current.close()}><X size={18} /></button>
      </div>
      <fieldset disabled={!!busy}>
        <div className="photo-picker">
          <Avatar user={{ ...user, name: draft.name, avatar }} />
          <div>
            <input hidden ref={file} type="file" accept="image/jpeg,image/png,image/webp" aria-label="Profile photo" onChange={selectPhoto} />
            <div className="photo-buttons">
              <button type="button" className="choose-photo" onClick={() => file.current.click()}>
                <Camera size={17} aria-hidden="true" />{busy === 'photo' ? 'Preparing…' : avatar ? 'Change photo' : 'Add photo'}
              </button>
              {avatar && <button type="button" onClick={() => { setPhoto(''); setPhotoError('') }}>Remove</button>}
              {(!avatar || photoError) && (photo !== null || photoError) && <button type="button"
                onClick={() => { setPhoto(null); setPhotoError('') }}>Reset</button>}
            </div>
            <p>JPG, PNG or WebP · Up to 5 MB</p>
          </div>
        </div>
        {photoError && <p role="alert" className="warning">{photoError}</p>}
        <p className="profile-privacy">{user.student ? 'Control who sees these details in Settings. Your sign-in identity stays the same.' : 'Demo changes stay in this tab.'}</p>
        {user.student && <>
          <StudentFields fields={['username', 'languages', 'contactEmail']} values={identity} change={setIdentity} />
          <p className="profile-privacy">{user.email ? 'Leave contact email empty to use ' + user.email + '.' : 'Your login provider did not share an email address.'} Contact email never changes your login.</p>
        </>}
        <div className="profile-fields">
          {fields.map(field => {
            const { key, label, max, placeholder } = field
            const Input = key === 'bio' || key === 'learningGoal' ? 'textarea' : 'input'
            return <div className={'field field-' + key} key={key}>
              <div><label htmlFor={'edit-' + key}>{label}{key === 'name' && ' *'}</label>
                <span aria-hidden="true">{draft[key].length}/{max}</span></div>
              <Input id={'edit-' + key} name={key} value={draft[key]} maxLength={max} required={key === 'name'}
                rows={key === 'learningGoal' ? 2 : undefined}
                placeholder={placeholder} aria-invalid={!!errors[key]} aria-describedby={errors[key] ? key + '-error' : undefined}
                onChange={event => {
                  const value = key === 'learningGoal' ? event.target.value.replaceAll('\n', ' ') : event.target.value
                  setDraft({ ...draft, [key]: value })
                  if (errors[key]) setErrors({ ...errors, [key]: checkField(field, value) })
                }}
                onBlur={() => setErrors(current => ({ ...current, [key]: checkField(field, draft[key]) }))} />
              {errors[key] && <p id={key + '-error'} className="warning" role="alert">{errors[key]}</p>}
            </div>
          })}
        </div>
      </fieldset>
      <div className="edit-footer">
        {failure && <p className="warning" role="alert">{failure}</p>}
        <div>
          <button type="button" className="secondary" disabled={!!busy} onClick={() => dialog.current.close()}>Cancel</button>
          <button type="submit" className="primary" disabled={!!busy}><Check size={17} aria-hidden="true" />
            {busy === 'save' ? 'Saving…' : 'Save changes'}</button>
        </div>
      </div>
    </form>
  </dialog>
}
