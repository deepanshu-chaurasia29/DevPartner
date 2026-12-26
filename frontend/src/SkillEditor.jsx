import { useRef, useState } from 'react'
import { ArrowRight, Check, CornerDownLeft, Plus, X } from 'lucide-react'
import { addSkills, MAX_SKILLS, savedSkillError, skillError } from './skills'
import { SkillIcon, suggestions } from './SkillIcon'

export default function SkillEditor({ user, save, cancel, avatar }) {
  const [skills, setSkills] = useState(user.skills)
  const [draft, setDraft] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)
  const input = useRef(null)
  const editing = user.skills.length > 0
  const savedError = savedSkillError(skills)
  const draftError = draft.trim() && skillError(draft.trim())
  const available = suggestions.filter(name => !skills.some(s => s.toLowerCase() === name.toLowerCase()))
  const filtered = available.filter(s => s.toLowerCase().includes(draft.trim().toLowerCase()))

  function add(text) {
    const next = addSkills(skills, text)
    if (next.error) {
      setNotice(next.error)
    } else {
      setSkills(next.skills)
      setNotice(next.duplicate ? 'That skill is already on your list.' : '')
      setDraft('')
    }
    input.current.focus()
  }

  function remove(name) {
    setSkills(skills.filter(skill => skill !== name))
    setNotice('')
    input.current.focus()
  }

  function keyDown(event) {
    if (event.nativeEvent.isComposing) return
    if (event.key === 'Enter' || event.key === ',') {
      event.preventDefault()
      add(draft)
    } else if (event.key === 'Backspace' && !draft && skills.length) {
      remove(skills.at(-1))
    }
  }

  async function submit(event) {
    event.preventDefault()
    const next = addSkills(skills, draft)
    if (next.error || !next.skills.length) {
      setNotice(next.error || 'Add at least one skill to continue.')
      input.current.focus()
      return
    }
    setBusy(true)
    try {
      await save(next.skills)
    } catch (error) {
      setNotice(error.message || 'Could not save your skills.')
      setBusy(false)
    }
  }

  return (
    <main className="editor panel">
      <div className="mini-profile">{avatar}<span>{user.name}</span></div>
      <h1>{editing ? 'Edit your skills' : 'What are your skills?'}</h1>
      <p className="subtitle">Add the languages, tools and frameworks you use or are learning.</p>
      <form onSubmit={submit}>
        <fieldset disabled={busy}>
          <div className="skill-heading"><label htmlFor="skill">Your skills</label><span>{skills.length} / {MAX_SKILLS}</span></div>
          <div className="tags-input" onClick={event => { if (event.target === event.currentTarget) input.current.focus() }}>
            {skills.map(skill => <span className="tag" key={skill} data-invalid={Boolean(skillError(skill))}>
              <SkillIcon name={skill} />{skill}
              <button type="button" aria-label={'Remove ' + skill} onClick={() => remove(skill)}><X size={15} /></button>
            </span>)}
            <input id="skill" ref={input} value={draft} autoComplete="off" aria-describedby="hint notice"
              aria-invalid={Boolean(draftError)}
              placeholder={skills.length ? 'Add another skill' : 'Type a skill, e.g. Java'}
              onChange={event => { setDraft(event.target.value); setNotice('') }}
              onKeyDown={keyDown}
              onPaste={event => {
                const pasted = event.clipboardData.getData('text')
                if (/[,\n\r]/.test(pasted)) {
                  event.preventDefault()
                  add([draft, pasted].join(','))
                }
              }} />
            <button type="button" className="add" onClick={() => add(draft)} disabled={!draft.trim()} aria-label="Add skill"><Plus size={19} /></button>
          </div>
          <p id="hint">Try Java, C++ or SpringBoot. Press <kbd>Enter <CornerDownLeft size={11} /></kbd> or type a comma to add a skill.</p>
          <p className="warning" id="notice" role="status">{savedError || notice || draftError}</p>
          <div className="suggestions">
            <h2>{draft.trim() ? 'Suggestions' : 'Popular skills'}</h2>
            <div className="options">
              {filtered.slice(0, 10).map(skill =>
                <button type="button" key={skill} onClick={() => add(skill)}><SkillIcon name={skill} />{skill}<Plus size={14} /></button>)}
              {!filtered.length && !draftError && (draft.trim()
                ? <button type="button" onClick={() => add(draft)}><Plus size={15} /> Add “{draft.trim().slice(0, 40)}”</button>
                : <span>Type another skill above to add it.</span>)}
            </div>
          </div>
          <div className="actions">
            {editing && <button type="button" className="secondary" onClick={cancel}>Cancel</button>}
            <button type="submit" className="primary" disabled={busy || (!skills.length && !draft.trim())}>
              {busy ? 'Saving…' : editing ? 'Save changes' : 'View my profile'}
              {editing ? <Check size={18} /> : <ArrowRight size={18} />}
            </button>
          </div>
        </fieldset>
      </form>
    </main>
  )
}
