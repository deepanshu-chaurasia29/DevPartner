import { CodeXml } from 'lucide-react'
import { FaJava } from 'react-icons/fa6'
import {
  SiJavascript, SiPython, SiReact, SiSpringboot, SiTypescript, SiNodedotjs, SiDocker,
  SiCplusplus, SiGit, SiGo, SiMysql, SiMongodb, SiPostgresql, SiHtml5, SiCss, SiKotlin,
} from 'react-icons/si'

const icons = {
  Java: [FaJava, '#ca5028'],
  JavaScript: [SiJavascript, '#32312d'],
  Python: [SiPython, '#3977ab'],
  React: [SiReact, '#0083a9'],
  SpringBoot: [SiSpringboot, '#519b2d'],
  'Node.js': [SiNodedotjs, '#52923c'],
  TypeScript: [SiTypescript, '#3178c6'],
  'C++': [SiCplusplus, '#2366af'],
  MySQL: [SiMysql, '#116585'],
  Git: [SiGit, '#e84d30'],
  Docker: [SiDocker, '#1573ce'],
  Go: [SiGo, '#008299'],
  PostgreSQL: [SiPostgresql, '#32658f'],
  MongoDB: [SiMongodb, '#158646'],
  HTML: [SiHtml5, '#de5227'],
  CSS: [SiCss, '#6945b1'],
  Kotlin: [SiKotlin, '#a339c5'],
}
export const suggestions = Object.keys(icons)

export function SkillIcon({ name }) {
  const key = name.toLowerCase() === 'spring boot' ? 'springboot' : name.toLowerCase()
  const match = suggestions.find(s => s.toLowerCase() === key)
  const [Icon, color] = icons[match] ?? [CodeXml, '#7044d9']
  return <Icon size={18} color={color} aria-hidden="true" className={match === 'JavaScript' ? 'js-icon' : ''} />
}
