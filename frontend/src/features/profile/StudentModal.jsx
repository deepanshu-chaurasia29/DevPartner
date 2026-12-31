import { useEffect, useRef, useState } from 'react'
import { Check, FileText, Trash2, Upload, X } from 'lucide-react'
import { StudentFields } from './StudentFields'
import { academics, audiences, checkYears, editList, focus, preferences, prepareCover, sections, levels } from './student'
import { levelKey } from '../skills/SkillIcon'

const forms = {
  projects: ['name','status','description','technologies','repository','demo','contribution'],
  experience: ['type','title','organization','date','description','url'],
  academic: academics, focus,
}
const defaults = { links: { platform: 'LinkedIn' }, projects: { status: 'In progress' }, experience: { type: 'Internship' } }

function PrivacyFields({ values, change }) {
  return <>
    <p className="modal-help">Profile visibility limits everything you share. Only accepted connections can message or call you.</p>
    {Object.entries(audiences).map(([key, title]) => {
      const action = ['messages','calls'].includes(key)
      return <div className="audience" key={key}>
        <label htmlFor={'audience-' + key}>{title}</label>
        <select id={'audience-' + key} value={values[key]} onChange={e => change({ ...values, [key]: e.target.value })}>
          {!action && <option value="members">All members</option>}
          <option value="connections">Connections</option>
          <option value="private">{action ? 'Nobody' : 'Only me'}</option>
        </select>
      </div>
    })}
  </>
}

function FilePicker({ cover, selected, change, fail }) {
  const [preview, setPreview] = useState('')
  useEffect(() => {
    if (!selected || !cover) { setPreview(''); return }
    const url = URL.createObjectURL(selected)
    setPreview(url)
    return () => URL.revokeObjectURL(url)
  }, [selected, cover])
  async function pick(event) {
    const input = event.target
    const file = input.files[0]
    change(null)
    fail('')
    if (!file) return
    try {
      if (!file.size || file.size > 5 * 1024 * 1024) throw new Error('Choose a non-empty file up to 5 MB.')
      if (!cover && file.type !== 'application/pdf') throw new Error('Select a PDF résumé.')
      const ready = cover ? await prepareCover(file) : file
      if (input.files[0] === file) change(ready)
    } catch (error) {
      if (input.files[0] !== file) return
      input.value = ''
      fail(error.message)
    }
  }
  return <div className="file-picker">
    {cover ? <Upload /> : <FileText />}
    <p>{cover ? 'Choose a JPG, PNG or WebP image. It will be cropped to fit the cover.'
      : 'Upload a PDF with up to 30 pages. Check résumé visibility in Settings before sharing.'} Up to 5 MB.</p>
    <input type="file" aria-label={cover ? 'Cover image' : 'Résumé PDF'} accept={cover ? 'image/jpeg,image/png,image/webp' : 'application/pdf'} onChange={pick} />
    {preview && <img src={preview} alt="New cover preview" />}
  </div>
}

// Open one section or one repeatable entry. Only Save sends the draft to the signed-in account.
export default function StudentModal({ user, edit, save, close }) {
  const { kind, index } = edit
  const student = user.student
  const repeat = Object.hasOwn(defaults, kind)
  const media = kind === 'cover' || kind === 'resume'
  const dialog = useRef(null)
  const [file, setFile] = useState(null)
  const [busy, setBusy] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [error, setError] = useState('')
  const [draft, change] = useState(() => repeat ? student[kind][index] || defaults[kind]
    : kind === 'openTo' ? student.openTo : kind === 'privacy' ? user.privacy : student.fields)
  useEffect(() => { dialog.current.showModal() }, [])
  const keys = kind === 'links' ? ['platform', ...(draft.platform === 'Custom' ? ['label'] : []), 'url'] : forms[kind]
  const allowDelete = (repeat && index != null) || (media && user[kind])
  async function commit(event) {
    event.preventDefault()
    if (busy) return
    setBusy(true)
    setError('')
    try {
      let edit
      if (media) {
        if (!deleting && !file) throw new Error('Choose a file first.')
        edit = { fileKind: kind, file: deleting ? null : file }
      } else if (kind === 'privacy') {
        edit = { section:'privacy', privacy:draft }
      } else {
        if (kind === 'academic') checkYears(draft)
        const key = repeat || kind === 'openTo' ? kind : 'fields'
        const value = repeat ? editList(student[kind], index, deleting ? null : draft) : draft
        edit = { section:'details', student:{ ...student, [key]:value } }
      }
      await save(edit, deleting ? 'Removed successfully.' : 'Changes saved.')
      dialog.current?.close()
    } catch (error) {
      setError(error.message)
      setBusy(false)
    }
  }

  return <dialog className="student-modal" ref={dialog} onClose={close} aria-labelledby="section-title"
    onCancel={event => { if (busy) event.preventDefault() }}>
    <form onSubmit={commit}>
      <div className="guide-heading"><h2 id="section-title">{repeat ? (index == null ? 'Add ' : 'Edit ') + sections[kind].toLowerCase() : sections[kind]}</h2>
        <button type="button" disabled={busy} aria-label="Close" onClick={() => dialog.current.close()}><X size={18} /></button>
      </div>
      <fieldset disabled={busy}>
        {deleting ? <p className="modal-help">Remove this {sections[kind].toLowerCase()} from your profile?</p>
          : media ? <FilePicker cover={kind === 'cover'} selected={file} change={setFile} fail={setError} />
          : kind === 'privacy' ? <PrivacyFields values={draft} change={change} />
          : kind === 'openTo' ? <div className="preference-grid"><p className="modal-help">Project collaboration, Hackathon teammates and Offering mentorship let members request an introduction for a skill you offer. You decide whether to accept.</p>{preferences.map(item =>
            <button key={item} type="button" aria-pressed={draft.includes(item)} onClick={() =>
              change(draft.includes(item) ? draft.filter(value => value !== item) : [...draft, item])}>
              {draft.includes(item) && <Check size={15} />}{item}
            </button>)}</div>
          : <>
            {kind === 'links' && <p className="modal-help">Use an HTTPS profile URL. Adding GitHub here does not connect your sign-in.</p>}
            {kind === 'academic' && <p className="modal-help">All fields are optional. Choose who can see your CGPA in Settings.</p>}
            <StudentFields fields={keys} values={draft} change={change}
              required={['title','name','label', ...(kind === 'links' ? ['url'] : [])]} />
            {kind==='focus' && <>
              {user.skills.length>0 && <><h3>Skill proficiency</h3>
                <div className="student-fields">{user.skills.map(name=><div className="student-field" key={name}>
                  <label>{name}<select value={draft[levelKey(name)]||''}
                    onChange={e=>change({...draft,[levelKey(name)]:e.target.value})}>
                    <option value="">Unspecified</option>{levels.map(x=><option key={x}>{x}</option>)}
                  </select></label>
                </div>)}</div></>}
              <label className="measure-choice"><input type="checkbox" checked={draft.measureDiscovery==='yes'}
                onChange={e=>change({...draft,measureDiscovery:e.target.checked?'yes':''})}/>
                Allow private counts of recommendations viewed, profiles visited and invitations accepted.
              </label>
            </>}
          </>}
      </fieldset>
      <div className="edit-footer">
        {error && <p className="warning" role="alert">{error}</p>}
        <div>
          {allowDelete && !deleting && <button type="button" className="delete-action" disabled={busy}
            onClick={() => { setDeleting(true); setError('') }}><Trash2 size={16} />Remove</button>}
          <button type="button" className="secondary" disabled={busy} onClick={() => deleting ? setDeleting(false) : dialog.current.close()}>Cancel</button>
          <button className={'primary' + (deleting ? ' danger' : '')} disabled={busy || (media && !file && !deleting)}>
            {busy ? 'Saving…' : deleting ? 'Confirm removal' : 'Save changes'}</button>
        </div>
      </div>
    </form>
  </dialog>
}
