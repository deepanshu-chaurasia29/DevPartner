import { test } from 'node:test'
import assert from 'node:assert/strict'
import { completion, checkUsername, checkYears, editList } from '../src/features/profile/student.js'

test('completion uses saved work and never requires a résumé, CGPA or contact details', () => {
  const user = { name:'Maya',username:'maya',headline:'Student',skills:['Java','Maven','React','C++','Git'],
    student:{fields:{ college:'College', interests:'AI' },openTo:['Mentorship'],links:[],projects:[],experience:[]} }
  assert.equal(completion(user).percent,86)
  user.student.projects.push({name:'Study group'})
  assert.equal(completion(user).percent,100)
  user.skills[0] = 'git'
  assert.equal(completion(user).missing[0][0],'skills')
})

test('section editors check handles and dates', () => {
  for (const handle of ['abc','maya-student','m_123']) assert.doesNotThrow(() => checkUsername(handle))
  for (const handle of ['1234','xy','user name','user@example.test','a'.repeat(31)]) assert.throws(() => checkUsername(handle))
  assert.throws(() => checkYears({admission:'2024',graduation:'2020'}))
  assert.throws(() => checkYears({year:'1',semester:'4'}))
  assert.doesNotThrow(() => checkYears({year:'2',semester:'4'}))
})

test('editing or deleting one item does not rewrite the other entries', () => {
  const before = [{name:'A'},{name:'B'}]
  const changed = editList(before,1,{name:'C'})
  assert.deepEqual(before.map(x=>x.name),['A','B'])
  assert.deepEqual(changed.map(x=>x.name),['A','C'])
  assert.deepEqual(editList(changed,0,null),[{name:'C'}])
  assert.equal(editList(changed,null,{name:'D'}).length,3)
})
