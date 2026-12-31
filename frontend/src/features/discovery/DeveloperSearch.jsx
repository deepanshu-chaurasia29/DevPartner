import { useEffect, useRef, useState } from 'react'
import { ChevronDown, CircleHelp, Compass } from 'lucide-react'
import { recordImpressions, discover, sendConnectionRequest, sendFeedback } from '../../shared/api/api'
import { useRealtime } from '../../shared/api/Realtime'
import WorkspaceLink from '../../shared/components/WorkspaceLink'
import { searchSkills } from '../skills/skills'
import DiscoveryControls, { modes } from './DiscoveryControls'
import RecommendationCard from './RecommendationCard'
import { minimumError } from './discovery'
import '../../styles/discovery.css'

const listTitles = { FOR_YOU: 'Recommended for you', SAVED: 'Saved profiles', HIDDEN: 'Hidden profiles' }
const initial = {mode:'SIMILAR'}
const blank = {results:[],page:0,corrections:[]}

// Keep the last submitted filters in this tab only, scoped to the signed-in account.
function resumeSearch(owner) {
  try {
    const saved = JSON.parse(sessionStorage.getItem('discover:' + owner))
    if (saved && Object.hasOwn(modes,saved.mode) && !minimumError(saved.minimum)) return saved
  } catch { /* Storage is optional. */ }
  return null
}

export default function DeveloperSearch({ active, csrfToken, ownerKey, skills, navigate, measure }) {
  const { revision } = useRealtime()
  const [seen] = useState(()=>new Set())
  const [saved] = useState(() => resumeSearch(ownerKey))
  const [tab,setTab] = useState(saved ? 'SEARCH' : 'FOR_YOU')
  const [input,setInput] = useState(saved || initial)
  const [editing,setEditing] = useState(false)
  const [query,setQuery] = useState(saved || {mode:'FOR_YOU',page:0})
  const [data,setData] = useState(blank)
  const [busy,setBusy] = useState(false)
  const [acting,setActing] = useState(false)
  const [failedAction, setFailedAction] = useState(null)
  const focusAfterRemoval = useRef(null)
  const [error,setError] = useState('')
  const [notice,setNotice] = useState('')
  const invalid = tab === 'SEARCH' && minimumError(input.minimum)
  const emptyProfile = !searchSkills(skills).length
  const visible = data.results
  const title = tab === 'SEARCH' ? modes[input.mode] : listTitles[tab]

  useEffect(() => {
    if (!active || !measure || tab === 'HIDDEN' || busy || editing || !window.IntersectionObserver) return
    const pending = new Set()
    let timer
    function flush() {
      clearTimeout(timer)
      if (!pending.size) return
      const keys = [...pending]
      pending.clear()
      recordImpressions(keys, csrfToken).catch(() => keys.forEach(key => seen.delete(key)))
    }
    const observer = new IntersectionObserver(entries => {
      for (const entry of entries) {
        const key = entry.target.dataset.peer
        if (entry.intersectionRatio < 0.25 || seen.has(key)) continue
        seen.add(key)
        pending.add(key)
        observer.unobserve(entry.target)
      }
      clearTimeout(timer)
      timer = setTimeout(flush, 500)
    }, {threshold:0.25})
    document.querySelectorAll('.recommendation[data-peer]').forEach(card => observer.observe(card))
    return () => { observer.disconnect(); flush() }
  }, [active, measure, tab, busy, editing, data, csrfToken, seen])

  useEffect(() => {
    if (!active) return
    try {
      if (tab === 'SEARCH') sessionStorage.setItem('discover:' + ownerKey, JSON.stringify(query))
      else sessionStorage.removeItem('discover:' + ownerKey)
    } catch { /* The in-memory search continues without browser storage. */ }
  }, [tab, query, ownerKey, active])

  function submit(values=input) {
    if (minimumError(values.minimum)) return
    setFailedAction(null)
    setEditing(false)
    setNotice('')
    setQuery({...values, minimum:Number(values.minimum||0),page:0})
  }
  function clearFilters() {
    const reset = {mode:input.mode}
    setInput(reset)
    submit(reset)
  }
  function switchTab(next) {
    if (next === tab) return
    setTab(next)
    setData(blank)
    submit(next==='SEARCH'?input:{mode:next})
  }
  function go(page) {
    setQuery(old=>({...old,page}))
    document.getElementById('developer-search-title')?.scrollIntoView({block:'nearest'})
  }

  useEffect(()=>{
    if(!active || tab!=='SEARCH' || !editing || invalid) return
    const timer=setTimeout(()=>submit(input),350)
    return ()=>clearTimeout(timer)
  },[input,tab,active,editing,invalid])

  useEffect(()=>{
    if(!active || editing || invalid) return
    const request=new AbortController()
    setBusy(true)
    setError('')
    discover(query,csrfToken,request.signal).then(result=>{
      if(request.signal.aborted) return
      if(query.page>0 && !result.results.length) {
        setQuery(current=>({...current,page:current.page-1}))
        return
      }
      setData(result)
    }).catch(e=>{
      if(!request.signal.aborted) {setData(blank);setError(e.message)}
    }).finally(()=>{if(!request.signal.aborted) setBusy(false)})
    return ()=>request.abort()
  },[active,query,revision,csrfToken,editing,invalid])

  useEffect(() => {
    if (busy || editing || acting || focusAfterRemoval.current === null) return
    const index = focusAfterRemoval.current
    focusAfterRemoval.current = null
    const cards = document.querySelectorAll('.recommendation .visitor-link,.muted-card button')
    const target = cards[Math.min(index, cards.length - 1)] ?? document.getElementById('developer-search-title')
    target?.focus()
  }, [busy, editing, acting, data])

  async function action(person,kind) {
    if (acting || busy || editing) return
    setFailedAction(null)
    setActing(true)
    setNotice('')
    setError('')
    try {
      if(kind==='CONNECT' || kind==='INTRODUCE') await sendConnectionRequest(person.developerKey,csrfToken,kind==='INTRODUCE'?person.introduction:undefined)
      else await sendFeedback(person.developerKey,kind,csrfToken)
      const messages={INTRODUCE:'Introduction sent.',SAVE:'Profile saved.',UNSAVE:'Removed from saved profiles.',RELEVANT:'Marked as relevant.',
        RESET:'Feedback removed.',PASS:'Removed from recommendations. Restore it in Hidden.',HIDE:'Profile hidden. Restore it in Hidden.',
        BLOCK:'Blocked for both of you in discovery. Restore it in Hidden.',RESTORE:'Profile restored.',CONNECT:'Connection request sent.'}
      setNotice(messages[kind])
      const toggle = ['SAVE','UNSAVE','RELEVANT','RESET'].includes(kind)
      if (toggle && !(kind === 'UNSAVE' && tab === 'SAVED')) {
        const change = ['SAVE','UNSAVE'].includes(kind) ? {saved:kind==='SAVE'} : {relevant:kind==='RELEVANT'}
        setData(current => ({...current, results:current.results.map(row =>
          row.developerKey === person.developerKey ? {...row,...change} : row)}))
      } else {
        if (['HIDE','BLOCK','PASS','RESTORE','UNSAVE'].includes(kind)) {
          focusAfterRemoval.current = visible.indexOf(person)
        }
        setBusy(true)
        setQuery(old=>({...old}))
      }
    } catch(e) {
      setFailedAction({ person, kind, message:e.message })
    }
    finally {setActing(false)}
  }

  // Preserve query state between routes without keeping hidden cards and observers mounted.
  if (!active) return null

  return <section className="discovery" aria-labelledby="developer-search-title">
    <div className="page-heading discovery-heading">
      <h1 id="developer-search-title" tabIndex={-1}>Discover teammates</h1>
      <details className="invite-guide">
        <summary><CircleHelp size={17} aria-hidden="true" />Who can I invite?<ChevronDown size={15} aria-hidden="true" /></summary>
        <p><strong>Connect</strong> when someone shares at least 60% of your saved skills. You can also
          request an <strong>introduction</strong> if they offer a skill you need for a project, hackathon
          or mentoring. You can chat or call once they accept.</p>
      </details>
    </div>
    <DiscoveryControls tab={tab} switchTab={switchTab} input={input} change={(key,value)=>{
      setFailedAction(null)
      setEditing(true)
      setInput(old=>({...old,[key]:value}))
    }} search={()=>submit()} reset={clearFilters} busy={busy && !editing} invalid={invalid}/>
    {invalid ? <p className="warning" role="alert" id="minimum-error">{invalid}</p> :
    <div id="developer-search-results" aria-busy={busy || editing}>
      {error && <p className="warning" role="alert">{error} <button onClick={()=>setQuery(old=>({...old}))}>Retry</button></p>}
      {failedAction && <p className="warning" role="alert">{failedAction.message}{' '}
        <button disabled={acting || busy || editing} onClick={() => action(failedAction.person,failedAction.kind)}>
          Retry {failedAction.kind.toLowerCase().replace('introduce','introduction')} for {failedAction.person.name}
        </button>
      </p>}
      {notice && <p role="status" className="discovery-note">{notice}</p>}
      {data.corrections.length>0 && <p className="discovery-note">Spelling corrections · {data.corrections.join(', ')}</p>}
      {data.limited && <p className="discovery-help">Showing a shortlist of 600 candidates. Narrow the filters to see other matches.</p>}
      {!error && !visible.length && <div role="status" className="workspace-card workspace-empty">
        <div className="empty-icon"><Compass size={26}/></div>
        <p>{busy?'Finding developers…':tab==='SAVED'?'No saved profiles yet.':tab==='HIDDEN'?'No hidden profiles.':
          emptyProfile && input.mode==='SIMILAR' && tab==='SEARCH'?'Add a skill or search for a skill you need.':
          tab==='SEARCH'?'No matches for these filters.':'No new matches yet.'}</p>
        {!busy && (tab==='SAVED' || tab==='HIDDEN'
          ? <button type="button" className="reset-search" onClick={()=>switchTab('SEARCH')}>Find people</button>
          : tab==='SEARCH' && Object.entries(input).some(([key,value])=>key!=='mode' && value)
            ? <button type="button" className="primary workspace-button" onClick={clearFilters}>Clear search filters</button>
            : <WorkspaceLink to="/skills" navigate={navigate}>Edit skills</WorkspaceLink>)}
      </div>}
      {visible.length > 0 && (busy || editing) && <p role="status" className="discovery-note">Updating results…</p>}
      {visible.length > 0 && <section className="rec-section" inert={busy || editing}>
        <ul className="match-list" aria-label={title}>{visible.map(person=>
          <RecommendationCard key={person.developerKey} person={person} tab={tab} action={action}
            busy={acting||busy||editing} navigate={navigate}/>)}</ul>
      </section>}
      {(data.page>0||data.hasNext) && <nav className="search-pages" aria-label="Search pages">
        <button className="secondary" disabled={!data.page||busy||editing} onClick={()=>go(data.page-1)}>Previous</button>
        <span>Page {data.page+1}</span>
        <button className="secondary" disabled={!data.hasNext||busy||editing} onClick={()=>go(data.page+1)}>Next</button>
      </nav>}
    </div>}
  </section>
}
