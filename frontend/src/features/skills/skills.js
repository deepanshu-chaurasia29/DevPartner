export const MAX_SKILLS = 30
export const MAX_LENGTH = 40
// Match SkillPolicy for .NET, joined names like CI/CD and endings like C++17.
const SKILL_NAME = /^\.?[\p{L}\p{Nd}]+(?:[._/-][\p{L}\p{Nd}]+)*(?:(?:\+{1,2}|#)[0-9]*)?$/u

// Older profiles can contain spaced names. Match the backend's distinct search keys.
export function searchSkills(skills) {
  const distinct = new Map()
  for (const label of skills) {
    const name = label.replace(/\s+/gu, '')
    const key = name.toLowerCase()
    if (SKILL_NAME.test(name) && !distinct.has(key)) distinct.set(key, label)
  }
  return [...distinct.values()]
}

// Five skills is a profile completion goal. Discover works with a single skill.
export function missingProfileSkills(skills) {
  return Math.max(0, 5 - searchSkills(skills).length)
}

export function skillError(name) {
  if (name.length > MAX_LENGTH) return 'Use up to 40 characters per skill.'
  if (!SKILL_NAME.test(name)) {
    return 'Use a skill name like Java, C++ or Node.js. Leave out spaces, brackets and braces.'
  }
  return ''
}

export function savedSkillError(skills) {
  for (const name of skills) {
    const error = skillError(name)
    if (error) return 'Remove “' + name + '” before saving. ' + error
  }
  return ''
}

// A draft can be a single label, a comma-separated paste or multiple lines.
export function addSkills(skills, draft) {
  const items = draft.split(/[,\r\n]/).map(s => s.trim()).filter(Boolean)
  const error = savedSkillError(skills)
  if (error) return { error }
  const names = new Set(skills.map(skill => skill.toLowerCase()))
  const next = [...skills]
  for (const name of items) {
    const error = skillError(name)
    if (error) return { error }
    const key = name.toLowerCase()
    if (!names.has(key)) {
      names.add(key)
      next.push(name)
    }
  }
  if (next.length > MAX_SKILLS) return { error: 'You can add up to 30 skills.' }
  return { skills: next, duplicate: items.length > 0 && next.length === skills.length }
}
