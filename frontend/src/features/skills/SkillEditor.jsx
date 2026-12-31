import { useEffect, useRef, useState } from 'react'
import { ArrowRight, Check, CornerDownLeft, LockKeyhole, Plus, X } from 'lucide-react'
import { preferences } from '../profile/student'
import { addSkills, MAX_SKILLS, savedSkillError, skillError } from './skills'
import { SkillIcon, catalogue } from './SkillIcon'
import { onboardingFields, StudentFields, checkUsername } from '../profile/StudentFields'

export default function SkillEditor({ user, save, cancel, avatar, onboard }) {
  const [details, setDetails] = useState(() => ({ ...user.student?.fields, username: user.username || '' }))
  const [goal, setGoal] = useState('')
  const [skills, setSkills] = useState(user.skills)
  const [draft, setDraft] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)
  const [conflict, setConflict] = useState(false)
  const input = useRef(null)
  const comparison = useRef(null)
  useEffect(() => {
    if (conflict) comparison.current?.focus()
  }, [conflict])
  const editing = !onboard && (user.skills.length > 0 || user.provider !== 'demo')
  const savedError = savedSkillError(skills)
  const draftError = draft.trim() && skillError(draft.trim())
  const filtered = catalogue.suggest(draft, skills)

  function add(text) {
    const next = addSkills(skills, catalogue.normalizeDraft(text))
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
    if (conflict || busy) return
    const next = addSkills(skills, catalogue.normalizeDraft(draft))
    if (next.error || (!onboard && !next.skills.length)) {
      setNotice(next.error || 'Add at least one skill to continue.')
      input.current.focus()
      return
    }
    setBusy(true)
    try {
      if (onboard) {
        const { username, ...fields } = details
        checkUsername(username)
        await onboard({ section: 'onboarding', username, student: { ...user.student, fields, openTo: goal ? [goal] : user.student.openTo }, skills: next.skills })
      } else await save(next.skills)
    } catch (error) {
      if (error.current) {
        setSkills(next.skills)
        setDraft('')
        setConflict(true)
      }
      setNotice(error.current ? '' : error.message || 'Could not save your skills.')
      setBusy(false)
    }
  }

  function review(list) {
    setSkills(list)
    setNotice('')
    setConflict(false)
  }

  const combined = conflict ? addSkills(user.skills, skills.join(',')) : null
  return (
    <main className={'editor panel' + (onboard ? ' onboarding' : '')}>
      <div className="mini-profile">{avatar}<div>{user.name}
        {onboard && user.email && <p className="onboard-email"><LockKeyhole size={13} aria-hidden="true"/><span>{user.email} · Private</span></p>}
      </div></div>
      <h1>{onboard ? 'Set up your profile' : editing ? 'Edit your skills' : 'What are your skills?'}</h1>
      <p className="subtitle">{onboard ? 'Choose a username and add a skill to start finding teammates.'
        : 'Search ' + catalogue.size.toLocaleString('en-US') + ' skills or add your own.'}</p>
      <form onSubmit={submit}>
        {conflict && <section ref={comparison} tabIndex={-1} className="skill-conflict" role="alert">
          <h2>Your saved skills changed</h2>
          <p>Latest saved list — {user.skills.join(', ')}</p>
          <p>Your draft — {skills.join(', ')}</p>
          <p>Choose a list to review, then save your changes.</p>
          <div>
            <button type="button" className="secondary" onClick={() => review(user.skills)}>Use latest</button>
            {combined.skills && <button type="button" className="secondary" onClick={() => review(combined.skills)}>Combine both</button>}
            <button type="button" className="secondary" onClick={() => review(skills)}>Keep my draft</button>
          </div>
        </section>}
        <fieldset disabled={busy || conflict}>
          {onboard && <StudentFields fields={['username']} values={details} change={setDetails} />}
          <div className="skill-heading"><label htmlFor="skill">Your skills</label><span>{skills.length} / {MAX_SKILLS}</span></div>
          <div className="tags-input" onClick={event => { if (event.target === event.currentTarget) input.current.focus() }}>
            {skills.map(skill => <span className="tag" key={skill} data-invalid={Boolean(skillError(skill))}>
              <SkillIcon name={skill} />{skill}
              <button type="button" aria-label={'Remove ' + skill} onClick={() => remove(skill)}><X size={15} /></button>
            </span>)}
            <div className="skill-entry">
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
          </div>
          <p id="hint">Press <kbd>Enter <CornerDownLeft size={11} /></kbd> or type a comma to add each skill.</p>
          <p className="warning" id="notice" role="status">{savedError || notice || draftError}</p>
          <div className="suggestions">
            <h2>{draft.trim() ? 'Suggestions' : 'Popular skills'}</h2>
            <div className="options">
              {filtered.map(skill =>
                <button type="button" key={skill} onClick={() => add(skill)}><SkillIcon name={skill} />{skill}<Plus size={14} /></button>)}
              {!filtered.length && !draftError && (draft.trim()
                ? <button type="button" onClick={() => add(draft)}><Plus size={15} /> Add “{draft.trim().slice(0, 40)}”</button>
                : <span>Type another skill above to add it.</span>)}
            </div>
          </div>
          {onboard && <>
            <label className="setup-goal">Open to (optional)
              <select value={goal} onChange={e => setGoal(e.target.value)}>
                <option value="">Choose later</option>
                {preferences.map(value => <option key={value}>{value}</option>)}
              </select>
            </label>
            {['Project collaboration','Hackathon teammates','Offering mentorship'].includes(goal) &&
              <p className="onboard-hint">Members may ask for an introduction for a skill you offer. You decide whether to accept.</p>}
            <details className="setup-extra" onInvalidCapture={e => { e.currentTarget.open = true }}>
              <summary>Education and interests (optional)</summary>
              <StudentFields fields={onboardingFields} values={details} change={setDetails} />
            </details>
          </>}
          {onboard && <p className="onboard-hint">Members can view your profile. Your email, CGPA and résumé start private. Change visibility in Settings.</p>}
          <div className="actions">
            {onboard && <button type="button" className="secondary" onClick={async () => {
              setBusy(true)
              try { await onboard({ section: 'skip' }) } catch (error) { setNotice(error.message); setBusy(false) }
            }}>Skip for Now</button>}
            {editing && <button type="button" className="secondary" onClick={cancel}>Cancel</button>}
            <button type="submit" className="primary" disabled={busy || (!onboard && !skills.length && !draft.trim())}>
              {busy ? 'Saving…' : onboard ? 'Save & Continue' : editing ? 'Save changes' : 'View my profile'}
              {editing ? <Check size={18} /> : <ArrowRight size={18} />}
            </button>
          </div>
        </fieldset>
      </form>
    </main>
  )
}
