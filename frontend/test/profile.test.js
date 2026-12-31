import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createLibrary } from '../skillAssets.js'
import { createCatalogue } from '../src/features/skills/skillCatalogue.js'
import { checkField, fields, photoError, profileCompletion } from '../src/features/profile/profile.js'
import { skillError } from '../src/features/skills/skills.js'

const { entries, images } = createLibrary()
const catalogue = createCatalogue(entries)

test('proficiency uses the same skill ID for old tags and aliases', () => {
  for (const [label,id] of Object.entries({JS:'javascript',ReactJS:'react',ML:'machinelearning',
    'Spring Boot':'springboot','C++':'c++',Java:'java','MyTool':'mytool'})) {
    assert.equal(catalogue.levelKey(label),'level.'+id)
  }
})

test('all catalogue suggestions can be saved and have a usable icon', () => {
  assert.ok(entries.length >= 1000)
  for (const [name, icon] of entries) {
    assert.equal(skillError(name), '', name)
    assert.equal(catalogue.icon(name), icon)
    if (icon.startsWith('/')) assert.match(images.get(icon), /^<svg/)
    else assert.ok(['brain','chip','code','design','database','users','server'].includes(icon))
    assert.equal(catalogue.suggest(name, [])[0], name, name)
  }
})

test('exact matches and aliases take priority over partial names', () => {
  for (const [input, name] of Object.entries({
    github: 'GitHub', maven: 'Maven', mvn: 'Maven', 'Apache Maven': 'Maven', springboot: 'SpringBoot',
    'Spring Boot': 'SpringBoot', CPP: 'C++', 'c#': 'C#', 'NodeJS': 'Node.js', '.net': '.NET',
    k8s: 'Kubernetes', js: 'JavaScript', SQL: 'SQL', 'machine learning': 'MachineLearning',
  })) {
    assert.equal(catalogue.suggest(input, [])[0], name)
    assert.equal(catalogue.icon(input), catalogue.icon(name))
    assert.ok(!catalogue.suggest(input, [name]).includes(name))
  }
  assert.equal(catalogue.normalizeDraft('github,mvn,MyOwnTool'), 'GitHub,Maven,MyOwnTool')
  assert.equal(catalogue.normalizeDraft('[],{}'), '[],{}')
  assert.equal(catalogue.suggest('', []).length, 10)
})

test('completion counts seven sections and ignores duplicate skills', () => {
  const profile = { name: 'Maya', headline: 'Student', location: 'Delhi', learningGoal: 'Learn Java',
    avatar: '/photo', bio: 'I build games.', skills: ['Java', 'Maven', 'GitHub', 'Docker', 'java'] }
  assert.equal(profileCompletion(profile).percent, 86)
  assert.deepEqual(profileCompletion(profile).missing, ['1 more skill'])
  profile.skills.push('Python')
  assert.equal(profileCompletion(profile).percent, 100)
  profile.avatar = ''
  assert.deepEqual(profileCompletion(profile).missing, ['Profile photo'])
  assert.equal(profileCompletion({ skills: [] }).percent, 0)
})

test('profile fields validate inclusive names, text, limits and optional details', () => {
  const name = fields[0]
  for (const value of ['A', 'अनु', "D’Souza", 'Jo Doe-2', 'Maya_K']) assert.equal(checkField(name, value), '')
  for (const value of [' ', '123', '<Sam>', '[]', 'a'.repeat(61)]) assert.ok(checkField(name, value))
  for (const field of fields.slice(1)) {
    assert.equal(checkField(field, ''), '')
    assert.ok(checkField(field, 'x'.repeat(field.max + 1)))
    assert.ok(checkField(field, '<b>HTML</b>'))
    assert.ok(checkField(field, '[]'))
  }
  assert.equal(checkField(fields.find(f => f.key === 'bio'), 'Java\nSpring Boot'), '')
})

test('the file picker rejects empty, oversized and non-photo uploads', () => {
  const file = { type: 'image/png', size: 100000 }
  assert.equal(photoError(file), '')
  assert.ok(photoError({ ...file, type: 'image/svg+xml' }))
  assert.ok(photoError({ ...file, size: 0 }))
  assert.ok(photoError({ ...file, size: 5242881 }))
})
