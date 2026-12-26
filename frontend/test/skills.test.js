import { test } from 'node:test'
import assert from 'node:assert/strict'
import { addSkills } from '../src/skills.js'

test('adds one box per skill and preserves input order', () => {
  const { skills } = addSkills([], 'Java')
  assert.deepEqual(addSkills(skills, 'JavaScript').skills, ['Java', 'JavaScript'])
  assert.deepEqual(skills, ['Java'])
})

test('trims names and ignores duplicates, keeping original case', () => {
  assert.deepEqual(addSkills(['Java'], ' java, SpringBoot, ,HTML5,CSS3\nNodeJS, JAVA ').skills,
    ['Java', 'SpringBoot', 'HTML5', 'CSS3', 'NodeJS'])
  assert.equal(addSkills(['Java'], 'java').duplicate, true)
})

test('preserves punctuation in technology names and ignores case when checking duplicates', () => {
  const names = ['C++', 'C#', 'Node.js', '.NET', 'CI/CD', 'C++17', 'UI_UX', 'Git-Hub']
  assert.deepEqual(addSkills([], [...names, 'c++'].join(',')).skills, names)
})

test('rejects brackets, braces, symbol-only tags and internal spaces, even in a pasted list', () => {
  const original = ['Java']
  for (const bad of ['[]', '{', '}', '{}', 'Java[]', '{Java}', 'Spring Boot', '++', '#', '...', '🚀']) {
    assert.match(addSkills([], bad).error, /skill name/)
    const result = addSkills(original, 'HTML5,' + bad + ',CSS3')
    assert.match(result.error, /skill name/)
    assert.equal(result.skills, undefined)
    assert.deepEqual(original, ['Java'])
  }
})

test('identifies older invalid tags without silently changing a saved profile', () => {
  const saved = ['Java', 'Spring Boot']
  assert.match(addSkills(saved, '').error, /Remove “Spring Boot”/)
  assert.deepEqual(saved, ['Java', 'Spring Boot'])
  assert.deepEqual(addSkills(['Java'], 'SpringBoot').skills, ['Java', 'SpringBoot'])
})

test('rejects oversized edits before changing the list', () => {
  assert.ok(addSkills([], 'a'.repeat(41)).error)
  assert.ok(addSkills(Array.from({ length: 30 }, (_, i) => String(i)), 'Kotlin').error)
})
