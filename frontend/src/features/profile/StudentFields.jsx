import { platforms, experiences, availability } from './student'
export { checkUsername } from './student'

export const onboardingFields = ['college','degree','branch','graduation','interests']
const year = new Date().getFullYear()
const labels = {
  availability:'Availability', needs:'Skills I need from a teammate',
  username: 'Username', languages: 'Languages known', contactEmail: 'Contact email (optional)', university: 'University', college: 'College name',
  degree: 'Degree', branch: 'Branch / specialisation', admission: 'Admission year', graduation: 'Graduation year',
  year: 'Current year', semester: 'Semester', cgpa: 'CGPA (out of 10)', interests: 'Technical interests',
  programming: 'Programming languages', tools: 'Frameworks and tools', learning: 'Currently learning', goals: 'Career goals',
  platform: 'Platform', label: 'Link label', url: 'URL', name: 'Project name', description: 'Description',
  technologies: 'Technologies used', repository: 'GitHub repository', demo: 'Live demo', status: 'Project status',
  contribution: 'Your contribution', type: 'Category', title: 'Title', organization: 'Organisation', date: 'Date or period',
}
const hints = {
  needs:'React, frontend development',
  username: 'e.g. riya_dev', languages: 'Hindi, English', college: 'Your college', degree: 'B.Tech',
  branch: 'Computer science', interests: 'Java, Spring Boot, machine learning', programming: 'Java, Python',
  tools: 'Spring Boot, Maven', learning: 'Distributed systems', date: 'Jun 2025 – Aug 2025',
}
const ranges = { admission:[1950,year+1], graduation:[1950,year+15], year:[1,10], semester:[1,20], cgpa:[0,10] }
const options = { availability:['',...availability], platform:platforms, status:['Planning','In progress','Completed','On hold'], type:experiences }
const limits = { username:30, interests:300, programming:300, tools:300, learning:300, goals:300, label:50,
  name:100, description:700, technologies:250, contribution:400, date:60 }

export const labelFor = key => labels[key]

// Reuse the same labels, limits and controls for onboarding and later edits.
export function StudentFields({ fields, values, change, required = [] }) {
  return <div className="student-fields">
    {fields.map(key => {
      const range = ranges[key]
      const isLink = ['url','repository','demo'].includes(key)
      const multiline = ['description','contribution','goals'].includes(key)
      const must = key === 'username' || required.includes(key)
      const props = { id: 'student-' + key, name: key, value: values[key] ?? '', required: must,
        onChange: event => change({ ...values, [key]: event.target.value }) }
      const limit = key === 'description' && values.type ? 600 : limits[key] || 120
      return <div key={key} className={'student-field' + (multiline || isLink || key === 'contactEmail' || fields.length === 1 ? ' wide' : '')}>
        <label htmlFor={props.id}>{labels[key]}{must ? ' *' : ''}</label>
        {options[key] ? <select {...props}>{options[key].map(value => <option key={value}>{value}</option>)}</select>
          : multiline ? <textarea {...props} maxLength={limit} rows={3} />
          : <input {...props} type={range ? 'number' : isLink ? 'url' : key === 'contactEmail' ? 'email' : 'text'}
              placeholder={isLink ? 'https://…' : hints[key]} maxLength={isLink ? 500 : limit}
              aria-describedby={key==='interests' ? 'interest-hint' : undefined}
              min={range?.[0]} max={range?.[1]} step={key === 'cgpa' ? '0.01' : undefined} />}
        {key==='interests' && <p id="interest-hint" className="interest-hint">
          List skills you know or want to learn, separated by commas. This won’t change your saved skills.
        </p>}
      </div>
    })}
  </div>
}
