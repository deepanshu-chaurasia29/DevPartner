import { missingProfileSkills } from '../skills/skills.js'

export const fields = [
  { key: 'name', label: 'Display name', max: 60, placeholder: 'Your name' },
  { key: 'location', label: 'Location', max: 80, placeholder: 'Patna, India' },
  { key: 'headline', label: 'Headline', max: 80, placeholder: 'Backend developer or engineering student' },
  { key: 'bio', label: 'About me', max: 400, placeholder: 'What do you enjoy building? What can you help a partner learn?' },
  { key: 'learningGoal', label: 'Learning goal', max: 160, placeholder: 'Build a REST API with Spring Boot and Maven' },
]

export function checkField(field, raw) {
  const value = raw.trim()
  if (value.length > field.max) return 'Use up to ' + field.max + ' characters.'
  if (field.key === 'name') {
    if (!value) return 'Enter your display name.'
    if (!/^[\p{L}\p{M}\p{Nd} .’'_-]+$/u.test(value) || !/\p{L}/u.test(value)) {
      return 'Include a letter. You can also use spaces, numbers, dots, apostrophes, hyphens and underscores.'
    }
  }
  const line = field.key === 'bio' ? value.replaceAll('\n', ' ') : value
  if (value && (/[\p{Cc}\p{Cs}<>\u202a-\u202e\u2066-\u2069]/u.test(line) || !/[\p{L}\p{Nd}]/u.test(value))) {
    return 'Include letters or numbers. Leave out angle brackets and control characters.'
  }
  return ''
}

// Completion counts saved information only, including the optional five-skill goal.
export function profileCompletion(user) {
  const missing = fields.filter(({ key }) => !user[key]?.trim()).map(field => field.label)
  if (!user.avatar) missing.unshift('Profile photo')
  const skillCount = missingProfileSkills(user.skills)
  if (skillCount) missing.push(skillCount + ' more ' + (skillCount === 1 ? 'skill' : 'skills'))
  const total = fields.length + 2
  const done = total - missing.length
  return { missing, done, total, percent: Math.round(100 * done / total) }
}

export function photoError(file) {
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) return 'Choose a JPG, PNG or WebP image.'
  if (!file.size || file.size > 5 * 1024 * 1024) return 'Choose a non-empty image up to 5 MB.'
  return ''
}

// Send only the cropped preview to Spring. The original file stays on this device.
export async function preparePhoto(file) {
  const error = photoError(file)
  if (error) throw new Error(error)
  const image = await createImageBitmap(file).catch(() => null)
  if (!image) throw new Error('Could not open this image. Try another file.')
  try {
    const size = Math.min(image.width, image.height)
    if (size < 64) throw new Error('Choose a photo at least 64 pixels wide and tall.')
    if (image.width * image.height > 32000000) throw new Error('Choose an image up to 32 megapixels.')
    const canvas = document.createElement('canvas')
    canvas.width = canvas.height = 320
    const context = canvas.getContext('2d')
    context.fillStyle = '#ffffff'
    context.fillRect(0, 0, 320, 320)
    context.drawImage(image, (image.width - size) / 2, (image.height - size) / 2, size, size, 0, 0, 320, 320)
    return canvas.toDataURL('image/jpeg', 0.9)
  } finally {
    image.close()
  }
}
