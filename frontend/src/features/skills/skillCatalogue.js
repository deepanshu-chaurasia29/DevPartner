import { skillError } from './skills.js'

const popular = ['Java', 'JavaScript', 'Python', 'React', 'SpringBoot', 'GitHub', 'Maven', 'Node.js',
  'TypeScript', 'C++', 'Git', 'MySQL', 'Docker', 'Go', 'PostgreSQL', 'MongoDB', 'HTML', 'CSS', 'Kotlin']
const key = value => value.toLowerCase().replace(/\s+/gu, '')

// Use one lookup for suggestions, aliases and previously saved skills.
export function createCatalogue(entries) {
  const lookup = new Map()
  const rows = entries.map(([name, icon, ...aliases]) => {
    const row = { name, icon, terms: [name, ...aliases].map(key) }
    lookup.set(key(name), row)
    return row
  })
  for (const row of rows) for (const term of row.terms) {
    if (!lookup.has(term)) lookup.set(term, row)
  }
  const byName = name => lookup.get(key(name))
  return {
    size: rows.length,
    levelKey: name => 'level.' + key(byName(name)?.name || name).replace(/^(front|back)enddevelopment$/, '$1end'),
    icon: name => byName(name)?.icon,
    normalizeDraft: draft => draft.split(/[,\n\r]/).map(raw => {
      const name = raw.trim()
      return skillError(name) ? name : byName(name)?.name || name
    }).join(','),
    suggest(draft, saved) {
      const query = key(draft)
      const selected = new Set(saved.map(name => byName(name)?.name || name))
      if (!query) return popular.filter(name => !selected.has(name)).slice(0, 10)
      const matches = []
      for (const { name, terms } of rows) {
        if (selected.has(name)) continue
        const rank = terms.includes(query) ? 0 : terms.some(t => t.startsWith(query)) ? 1 :
          terms.some(t => t.includes(query)) ? 2 : -1
        if (rank >= 0) matches.push({ name, rank })
      }
      matches.sort((a, b) => a.rank - b.rank || a.name.length - b.name.length || a.name.localeCompare(b.name))
      return matches.slice(0, 10).map(match => match.name)
    },
  }
}
