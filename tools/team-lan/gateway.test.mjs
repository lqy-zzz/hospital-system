import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createServer } from 'node:http'
import { once } from 'node:events'
import { gateway } from './gateway.mjs'

// 仅在回环地址启动两个临时测试端口，不连接团队数据库。
async function listen(t, server) {
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  t.after(() => server.close())
  return 'http://127.0.0.1:' + server.address().port
}

async function setup(t, cidr = '127.0.0.1/32') {
  const requests = []
  const upstream = await listen(
    t,
    createServer((req, res) => {
      requests.push({ url: req.url, headers: req.headers })
      res.setHeader('Content-Type', 'application/json')
      res.end(
        JSON.stringify({
          code: 200,
          data: req.url.endsWith('/login')
            ? { user: { role: 'DOCTOR', phone: '13800000901', id: 8 } }
            : { patientSignupSms: true, patientSms: true, demoData: false },
        }),
      )
    }),
  )
  const gatewayServer = createServer()
  const origin = await listen(t, gatewayServer)
  gatewayServer.on('request', gateway({ origin, cidr, upstream, invite: 'test-invitation' }))
  const join = (invite = 'test-invitation') =>
    fetch(origin + '/join', {
      method: 'POST',
      body: new URLSearchParams({ invite }),
      headers: { origin },
      redirect: 'manual',
    })
  return { origin, requests, join }
}

test('uninvited or off-subnet requests cannot access the upstream', async (t) => {
  const { origin, requests, join } = await setup(t)
  assert.equal((await fetch(origin + '/api/v1/auth/reset-options')).status, 401)
  assert.equal((await join('wrong')).headers.get('set-cookie'), null)
  assert.equal(requests.length, 0)
  const excluded = await setup(t, '192.168.1.0/24')
  assert.equal((await excluded.join()).status, 403)
})

test('quick-create deep link opens the invitation page without exposing other routes', async (t) => {
  const { origin, requests } = await setup(t)
  for (const path of ['/tech', '/journey', '/patients/new']) {
    assert.equal((await fetch(origin + path)).status, 200)
  }
  assert.equal((await fetch(origin + '/patients/new/extra')).status, 404)
  assert.equal((await fetch(origin + '/admin')).status, 404)
  assert.equal(requests.length, 0)
})

test('registration is available and team cookie stays at the gateway', async (t) => {
  const { origin, requests, join } = await setup(t)
  const value = (await join()).headers.get('set-cookie')
  assert.match(value, /Secure; HttpOnly; SameSite=Strict; Path=\//)
  const headers = { origin, cookie: value.split(';')[0] }
  const result = await fetch(origin + '/api/v1/auth/reset-options', { headers })
  assert.deepEqual((await result.json()).data, {
    patientSignupSms: true,
    patientSms: true,
    demoData: false,
  })
  const signup = await fetch(origin + '/api/v1/auth/patient-sms/signup', {
    headers,
    method: 'POST',
    body: '{}',
  })
  assert.equal(signup.status, 200)
  assert.equal(requests[1].url, '/api/v1/auth/patient-sms/signup')
  assert.equal(requests[1].headers.cookie, undefined)
})

test('simulated recovery is bound to the logged-in team account and browser', async (t) => {
  const {origin, requests, join} = await setup(t)
  const team = (await join()).headers.get('set-cookie').split(';')[0]
  const phone = '13800000901'
  const post = (path, data, cookie = team) => fetch(origin + '/api/v1/auth/' + path, {
    method:'POST', headers:{origin, cookie, 'X-Team-Account':'1'}, body:JSON.stringify(data),
  })
  assert.equal((await post('patient-sms',{phone})).status,403)
  const login = await post('login',{username:phone})
  const device = login.headers.get('set-cookie').split(';')[0]
  for (const path of ['patient-sms','patient-sms/reset']) {
    assert.equal((await post(path,{phone: '13800000902'},team+'; '+device)).status,403)
    assert.equal((await post(path,{phone},team+'; '+device)).status,200)
    assert.equal(requests.at(-1).headers['x-team-account'],'8')
    assert.equal(requests.at(-1).headers.cookie,undefined)
  }
})

test('administration, unbound reset SMS, and cross-origin requests stay blocked', async (t) => {
  const { origin, requests, join } = await setup(t)
  const cookie = (await join()).headers.get('set-cookie').split(';')[0]
  for (const path of [
    'admin/users',
    'auth/patient-sms',
    'auth/patient-sms/reset',
    'demo/reset-rush-hour',
    'auth/register',
    'auth/login',
  ]) {
    const denied = await fetch(origin + '/api/v1/' + path, {
      method: 'POST',
      headers: { origin, cookie },
      body: '{"username":"admin"}',
    })
    assert.equal(denied.status, 403)
  }
  const denied = await fetch(origin + '/api/v1/auth/signup', {
    method: 'POST',
    headers: { origin: 'https://example.org', cookie },
    body: '{}',
  })
  assert.equal(denied.status, 403)
  assert.equal(requests.length, 0)
})
