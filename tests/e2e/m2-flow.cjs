// Run only against a fresh isolated demo database and local M1-integrated app.
const assert = require('node:assert/strict')
const { chromium } = require('playwright-core')
;(async () => {
  const b = await chromium.launch({
    channel: 'chrome',
    headless: true,
    chromiumSandbox: true,
  })
  try {
    const errors = []
    assert(process.env.M2_DEMO_PASSWORD && process.env.WEBROOT)
    let first = true
    const host = 'http://127.0.0.1:18317'
    for (const [username, path, button, action] of [
      ['admin01', 'rules', '保存', 'rules'],
      ['teacher01', 'apply', '提交申请', 'submit'],
      ['approver01', 'approvals', '通过本级审批', 'approve'],
      ['classroom01', 'approvals', '通过本级审批', 'approve'],
      ['teacher01', 'my', '撤销申请', 'cancel'],
      ['teacher01', 'apply', '提交申请', 'submit'],
      ['approver01', 'approvals', '驳回申请', 'reject'],
      ['teacher01', 'apply', '提交申请', 'submit'],
    ]) {
      const p = await b.newPage()
      p.setDefaultTimeout(10000)
      const res = await p.request.post(host + '/api/v1/auth/login', {
        data: { username, password: process.env.M2_DEMO_PASSWORD },
      })
      if (!res.ok()) throw Error('login ' + res.status())
      await p.addInitScript(
        (data) => {
          localStorage.cr_access_token = data.accessToken
          localStorage.cr_user = JSON.stringify(data.user)
        },
        await res.json(),
      )
      await p.route('**/*', (r) => {
        const u = new URL(r.request().url())
        if (u.origin !== host) return r.abort()
        if (u.pathname.startsWith('/api/')) return r.continue()
        return r.fulfill({
          path:
            process.env.WEBROOT +
            (u.pathname.startsWith('/assets/') ? u.pathname : '/index.html'),
        })
      })
      p.on('pageerror', (e) => errors.push(e.message))
      p.on('response', (r) => {
        if (r.status() >= 400)
          errors.push(r.status(), new URL(r.url()).pathname)
      })
      if (action === 'cancel') await p.waitForTimeout(2000)
      if (action === 'approve' || action === 'reject') {
        await p.goto(host + '/home/admin')
        const level = username === 'classroom01' ? 2 : 1
        const row = p.locator('.el-table__row').filter({ hasText: '测试组织' })
        await row.getByText(`第 ${level} 级`, { exact: true }).first().waitFor()
        await p.getByText('进入审批中心', { exact: true }).click()
        await p.waitForURL(host + '/classrooms/approvals')
      } else {
        await p.goto(host + '/classrooms/' + path)
      }
      if (action === 'rules') {
        await p.getByText('新增规则', { exact: true }).click()
        const form = p.locator('.el-dialog')
        const field = (label) =>
          form
            .locator('.el-form-item')
            .filter({ hasText: label })
            .locator('input')
            .first()
        await field('规则编码').fill('M2TEST')
        await field('规则名称').fill('联调规则')
        await form.getByText('添加节点').click()
        const save = async (method, suffix) => {
          const waiting = p.waitForResponse(
            (r) => r.request().method() === method && r.url().endsWith(suffix),
          )
          await form.getByText('保存', { exact: true }).click()
          const r = await waiting
          if (!r.ok())
            throw Error('rule ' + r.status() + ' ' + (await r.json()).code)
          await form.waitFor({ state: 'hidden' })
        }
        await save('POST', '/approval-rules')
        await p.getByText('编辑', { exact: true }).first().click()
        await field('规则名称').fill('双级审批')
        await save('PUT', '/approval-rules/1')
        await p.getByText('双级审批', { exact: true }).first().waitFor()
        for (let i = 0; i < 3; i++) {
          const change = p.waitForResponse((r) => r.url().endsWith('/status'))
          await p.locator('.el-switch').first().click()
          if (!(await change).ok()) throw Error('rule status')
          await p.waitForResponse((r) => r.url().includes('/approval-rules?'))
        }
        console.log('rules OK')
        await p.close()
        continue
      }
      if (action === 'submit') {
        const date = p.locator('.el-date-editor input').first()
        await date.fill(
          new Date(Date.now() + 172800000).toISOString().slice(0, 10),
        )
        await date.press('Enter')
        await p.getByRole('button', { name: '查询教室' }).click()
        await p
          .getByRole('button', { name: '选择', exact: true })
          .first()
          .click()
        await p
          .locator('.el-form-item')
          .filter({ hasText: '组织名称' })
          .locator('input')
          .fill('测试组织')
        await p.locator('textarea').first().fill('会议')
      } else {
        if (action === 'cancel')
          await p.getByText('已批准', { exact: false }).first().waitFor()
        await p.getByText('查看详情').first().click()
        await p.locator('.el-dialog textarea').fill('操作备注')
      }
      const response = p.waitForResponse(
        (r) =>
          r.request().method() === 'POST' &&
          r
            .url()
            .endsWith(
              action === 'submit' ? '/classroom-applications' : '/' + action,
            ),
      )
      await p.getByRole('button', { name: button, exact: true }).click()
      const result = await response
      console.log(username, action, result.status())
      if (!result.ok()) throw Error((await result.json()).code)
      assert.equal(result.status(), action === 'submit' ? 201 : 204)
      if (first && action === 'submit') {
        first = false
        const data = result.request().postDataJSON()
        const auth = async (username) => {
          const login = await p.request.post(host + '/api/v1/auth/login', {
            data: { username, password: process.env.M2_DEMO_PASSWORD },
          })
          assert.equal(login.status(), 200)
          return { Authorization: 'Bearer ' + (await login.json()).accessToken }
        }
        const headers = await auth('teacher01')
        const replay = () => p.request.post(result.url(), { headers, data })
        const repeated = await Promise.all([replay(), replay(), replay()])
        for (const response of repeated) {
          assert.equal(response.status(), 200)
          assert.equal(
            (await response.json()).applicationId,
            (await result.json()).applicationId,
          )
        }
        assert.equal(
          (
            await p.request.post(result.url(), {
              headers: await auth('student01'),
              data,
            })
          ).status(),
          403,
        )
        assert.equal(
          (
            await p.request.get(
              result.url() + '/' + (await result.json()).applicationId,
              { headers: await auth('teacher02') },
            )
          ).status(),
          404,
        )
        console.log('replay and access isolation OK')
      }
      await p.close()
    }
    if (errors.length) throw Error(errors.join(' '))
  } finally {
    await b.close()
  }
})()
