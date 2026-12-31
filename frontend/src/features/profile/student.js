import { missingProfileSkills } from '../skills/skills.js'

export const academics = ['college','university','degree','branch','admission','graduation','year','semester','cgpa']
export const focus = ['programming','tools','learning','goals','interests','needs','availability']
export const availability = ['Weekdays','Evenings','Weekends','Flexible']
export const levels = ['Beginner','Intermediate','Advanced','Expert']
export const preferences = ['Project collaboration','Hackathon teammates','Coding partners','Study partners',
  'Internship opportunities','Job opportunities','Startup collaboration','Mentorship','Offering mentorship','Seeking mentorship','Research collaboration','Open-source contributions']
export const platforms = ['LinkedIn','GitHub','LeetCode','Codeforces','CodeChef','GeeksforGeeks','HackerRank',
  'HackerEarth','AtCoder','Kaggle','Unstop','Portfolio','Custom']
export const experiences = ['Internship','Work experience','Certification','Hackathon','Award or achievement',
  'Research publication','Position of responsibility']
export const sections = {
  academic: 'Education', focus: 'Skills & interests', openTo: 'Open to', projects: 'Project',
  experience: 'Experience or achievement', links: 'Profile link', privacy: 'Privacy settings',
  cover: 'Cover photo', resume: 'Résumé',
}
export const audiences = {
  visibility: 'Profile visibility', contact: 'Email address', cgpa: 'CGPA', resume: 'Résumé',
  messages: 'Who can message me', calls: 'Who can call me', online: 'Online status', lastSeen: 'Last seen',
}

export function checkUsername(value) {
  if (!/^[a-z][a-z0-9_-]{2,29}$/i.test(value.trim())) {
    throw new Error('Start your username with a letter. Use 3–30 letters, numbers, hyphens or underscores.')
  }
}

export function completion(user) {
  const { fields, openTo, projects, links, experience } = user.student
  const tasks = [
    ['personal','Add your name and username', user.name && user.username],
    ['personal','Add a headline or bio', user.headline || user.bio],
    ['academic','Add your college or degree', fields.college || fields.degree],
    ['skills','Build toward five skills (optional)', !missingProfileSkills(user.skills)],
    ['focus','Share an interest or learning goal', fields.interests || fields.learning || fields.goals || user.learningGoal],
    ['openTo','Choose what you’re open to', openTo.length],
    ['portfolio','Add a link, project or achievement', links.length || projects.length || experience.length],
  ]
  const missing = tasks.filter(([, , done]) => !done)
  return { percent: Math.round(100 * (tasks.length - missing.length) / tasks.length), missing }
}

export function checkYears(values) {
  if (values.admission && values.graduation && +values.graduation < +values.admission) {
    throw new Error('Graduation cannot be before admission.')
  }
  if (values.semester && values.year && Math.ceil(+values.semester / 2) !== +values.year) {
    throw new Error('Check the study year and semester.')
  }
}

export function editList(list, index, item) {
  if (index == null) return [...list, item]
  if (!item) return list.filter((_, i) => i !== index)
  return list.map((entry, i) => i === index ? item : entry)
}

export async function prepareCover(file) {
  if (!['image/jpeg','image/png','image/webp'].includes(file.type)) throw new Error('Choose a JPG, PNG or WebP cover.')
  const bitmap = await createImageBitmap(file).catch(() => null)
  if (!bitmap) throw new Error('This image could not be opened.')
  try {
    if (bitmap.width < 300 || bitmap.height < 80 || bitmap.width * bitmap.height > 32000000) {
      throw new Error('Choose an image at least 300 × 80 pixels and up to 32 megapixels.')
    }
    const canvas = document.createElement('canvas')
    canvas.width = 1200
    canvas.height = 320
    const ctx = canvas.getContext('2d')
    const scale = Math.max(1200 / bitmap.width, 320 / bitmap.height)
    const w = bitmap.width * scale, h = bitmap.height * scale
    ctx.fillStyle = '#fcfaf4'
    ctx.fillRect(0, 0, 1200, 320)
    ctx.drawImage(bitmap, (1200 - w) / 2, (320 - h) / 2, w, h)
    const result = await new Promise(resolve => canvas.toBlob(resolve, 'image/jpeg', .9))
    if (!result) throw new Error('Try another image.')
    return result
  } finally { bitmap.close() }
}
