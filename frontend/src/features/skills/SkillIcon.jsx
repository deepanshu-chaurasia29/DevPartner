import { useState } from 'react'
import { Brain, CodeXml, Cpu, Database, Palette, Server, UsersRound } from 'lucide-react'
import entries from 'virtual:skill-library'
import { createCatalogue } from './skillCatalogue'

export const catalogue = createCatalogue(entries)
export const levelKey = catalogue.levelKey
const topics = { brain: Brain, code: CodeXml, chip: Cpu, database: Database, design: Palette, server: Server, users: UsersRound }

// Keep custom skills readable even if a logo is unavailable.
export function SkillIcon({ name }) {
  const [broken, setBroken] = useState(null)
  const icon = catalogue.icon(name)
  if (icon?.startsWith('/') && icon !== broken) {
    return <img className="skill-icon" src={icon} width="18" height="18" alt="" onError={() => setBroken(icon)} />
  }
  const Icon = topics[icon] || CodeXml
  return <Icon size={18} color="#216249" aria-hidden="true" />
}
