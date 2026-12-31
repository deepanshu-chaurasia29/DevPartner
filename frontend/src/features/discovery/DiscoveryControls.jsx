import { useId, useState } from 'react'
import { Bookmark, EyeOff, Search, SlidersHorizontal, Sparkles } from 'lucide-react'
import { catalogue } from '../skills/SkillIcon'
import { preferences, availability, levels } from '../profile/student'

export const modes = {
  SIMILAR: 'Similar Skills', COMPLEMENTARY: 'Complementary Skills', PROJECT: 'Project Teammates',
  HACKATHON: 'Hackathon Teammates', CODING: 'Coding Partners', STUDY: 'Study Partners',
  MENTORSHIP: 'Mentorship', OPEN: 'Open Collaboration',
}
const tabs = [
  ['FOR_YOU','For you',Sparkles], ['SEARCH','Find people',Search],
  ['SAVED','Saved',Bookmark], ['HIDDEN','Hidden',EyeOff],
]
const filters = [
  ['required','Must-have skills','Java, React'], ['collaboration','Open to',preferences],
  ['optional','Preferred skills','Docker, Git'], ['level','Minimum proficiency',levels],
  ['availability','Availability',availability], ['college','College','College name'],
  ['branch','Branch','Computer science'], ['year','Academic year',Array.from({length:10},(_,i)=>String(i+1))],
  ['minimum','Minimum compatibility (%)','0 to 100'], ['project','Project keywords','e.g. React dashboard'],
]

// The catalogue is loaded once. Only the last comma-separated skill is replaced.
function SuggestedInput({ name, value, change, placeholder }) {
  const list = useId()
  const parts = value.split(',')
  const last = parts.pop().trim()
  const matches = last ? catalogue.suggest(last,parts.map(x => x.trim())) : []
  const prefix = parts.length ? parts.join(',') + ', ' : ''
  return <>
    <input name={name} list={list} autoComplete="off" value={value} placeholder={placeholder}
      maxLength={name==='keywords'?100:1200} onChange={e=>change(e.target.value)} />
    <datalist id={list}>{matches.map(skill => <option key={skill} value={prefix+skill}/>)}</datalist>
  </>
}

export default function DiscoveryControls({ tab, switchTab, input, change, search, busy, reset, invalid }) {
  const [expanded, setExpanded] = useState(false)
  const applied = filters.filter(([key])=>input[key])
  const [advanced,setAdvanced] = useState(false)
  return <div className="discovery-controls">
    <nav aria-label="Discovery views" className="discovery-tabs">
      {tabs.map(([key,label,Icon])=><button key={key} type="button" aria-pressed={tab===key}
        onClick={()=>switchTab(key)}><Icon size={17} aria-hidden="true" />{label}</button>)}
    </nav>
    {tab==='SEARCH' && <form className="workspace-card" onSubmit={e=>{e.preventDefault();search()}}>
      <div className="discovery-bar">
        <label>Find
          <select value={input.mode} onChange={e=>change('mode',e.target.value)}>
            {Object.entries(modes).map(([key,name])=><option key={key} value={key}>{name}</option>)}
          </select>
        </label>
        <label>{['PROJECT','HACKATHON'].includes(input.mode) ? 'Skill or keyword' : 'Keywords'}
          <SuggestedInput name="keywords" value={input.keywords || ''} change={v=>change('keywords',v)}
            placeholder="Skill, name or topic"/>
        </label>
        <button className="secondary workspace-button" type="button" aria-expanded={expanded}
          onClick={()=>setExpanded(!expanded)}><SlidersHorizontal size={16}/>Filters{applied.length>0?' ('+applied.length+')':''}</button>
        <button type="submit" className="primary workspace-search" disabled={busy || Boolean(invalid)} aria-controls={invalid ? undefined : "developer-search-results"}>
          <Search size={17}/>{busy?'Searching…':'Search'}</button>
      </div>
      {['PROJECT','HACKATHON','MENTORSHIP'].includes(input.mode) && <p className="discovery-help">
        {input.mode === 'MENTORSHIP' ? 'Mentors who offer help appear first. Use Open to for a specific role.' :
          'Willing teammates with the skills you need appear first. Use Must-have skills to require a skill.'}
      </p>}
      {expanded && <div className="discovery-filters">
        {filters.slice(0,advanced ? filters.length : 2).map(([key,name,options])=><label key={key}>{name}
          {Array.isArray(options)?<select name={key} value={input[key]||''} onChange={e=>change(key,e.target.value)}>
            <option value="">Any</option>{options.map(x=><option key={x}>{x}</option>)}
          </select>: ['required','optional'].includes(key)
            ? <SuggestedInput name={key} value={input[key]||''} change={v=>change(key,v)} placeholder={options}/>
            : <input name={key} placeholder={options} value={input[key]??''} maxLength={key==='project'?300:120}
                type={key==='minimum'?'number':'text'} min="0" max="100" step="1"
                aria-invalid={key==='minimum' && invalid ? true : undefined}
                aria-describedby={key==='minimum' && invalid ? 'minimum-error' : undefined} onChange={e=>change(key,e.target.value)}/>}
        </label>)}
        <button type="button" className="reset-search advanced-toggle" aria-expanded={advanced}
          onClick={() => setAdvanced(!advanced)}>{advanced ? 'Fewer filters' : 'More filters'}</button>
        <p>Separate skills with commas. Every must-have skill is required. Only skills and collaboration goals affect compatibility.</p>
        <button className="reset-search" type="button" onClick={reset}>Clear filters</button>
      </div>}
      {applied.length > 0 && <div className="applied-filters" aria-label="Applied filters">
        {applied.map(([key,label]) => <button key={key} type="button" onClick={() => change(key,'')}
          aria-label={'Remove ' + label}><span>{label} · {input[key]}</span> ×</button>)}
        {!expanded && <button type="button" onClick={reset}>Clear filters</button>}
      </div>}
    </form>}
  </div>
}
