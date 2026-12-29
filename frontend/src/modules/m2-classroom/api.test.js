import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

test('M2 real views retain query, decision and rule API exports together', async () => {
  const source = readFileSync(new URL('../../api/m2-classroom.js', import.meta.url), 'utf8')
  const isolated = source.replace("import http from './http'", 'const http = { get: path => path }')
  const api = await import('data:text/javascript,' + encodeURIComponent(isolated))
  assert.equal(api.getClassroomApplication('91'), '/classroom-applications/91')
  for (const method of ['listClassroomApplications', 'approveClassroomApplication', 'rejectClassroomApplication',
    'cancelClassroomApplication', 'listApprovalRules', 'createApprovalRule', 'updateApprovalRule', 'toggleApprovalRule']) {
    assert.equal(typeof api[method], 'function', method)
  }
})
