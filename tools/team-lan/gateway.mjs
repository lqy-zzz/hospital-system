import { readFile } from 'node:fs/promises'
import { randomBytes } from 'node:crypto'
import { BlockList } from 'node:net'

const dist = new URL('../../frontend/dist/', import.meta.url)
const gate = new URL('invite.html', import.meta.url)
const mime = {
  js: 'text/javascript',
  css: 'text/css',
  jpg: 'image/jpeg',
  png: 'image/png',
  svg: 'image/svg+xml',
  woff2: 'font/woff2',
}
const appPage =
  /^\/(?:tech|journey|queue|registration|patients(?:\/new|\/\d+\/chart)?|scheduling|audit|billing|pharmacy|analytics)?$/
const modules =
  /^(?:departments|schedules|registrations|patients|doctor|pharmacy|billing|scheduling|analytics|audit|ai)(?:\/[a-zA-Z0-9_-]+)*$/
const accountRoutes = new Set([
  'GET auth/me',
  'GET auth/reset-options',
  'POST auth/login',
  'POST auth/signup',
  'POST auth/patient-sms/signup',
  'POST auth/patient-sms',
  'POST auth/patient-sms/reset',
  'POST auth/reset-password',
])

function reject(res, code, message) {
  res.writeHead(code, { 'Content-Type': 'application/json;charset=UTF-8' })
  res.end(JSON.stringify({ code, message, data: null, timestamp: Date.now() }))
}

async function body(req, maxBytes) {
  const chunks = []
  let size = 0
  for await (const chunk of req) {
    size += chunk.length
    if (size > maxBytes) throw new RangeError('body too large')
    chunks.push(chunk)
  }
  return Buffer.concat(chunks).toString('utf8')
}

// 仅转发应用 JSON 接口。来访者无法指定目标主机、代理请求头或访问主机的管理接口。
async function relay(req, res, route, search, upstream, devices) {
  if (
    !['GET', 'POST', 'PUT', 'DELETE'].includes(req.method) ||
    !(accountRoutes.has(req.method + ' ' + route) || modules.test(route))
  ) {
    return reject(res, 403, '该操作仅限主机办理')
  }
  const headers = { 'Content-Type': 'application/json' }
  if (req.headers.authorization) headers.Authorization = req.headers.authorization
  let data
  if (req.method === 'POST' || req.method === 'PUT') {
    const raw = await body(req, 1024 * 1024)
    if (raw) data = JSON.parse(raw)
  }
  if (route === 'auth/login') {
    if (typeof data?.username !== 'string' || !/^1[3-9][0-9]{9}$/.test(data.username))
      return reject(res, 403, '队友请使用注册手机号登录，管理员仅可在主机登录')
    data = { username: data.username, password: data.password }
  }
  // 模拟验证码会直接回显。团队邀请码不能作为重置任意成员账号的凭据。
  const proof = req.headers.cookie?.split(/;\s*/).find(c => c.startsWith('__Host-his-device='))
  if (route === 'auth/patient-sms' || route === 'auth/patient-sms/reset') {
    const device = devices.get(proof)
    if (!device || device.expires <= Date.now() || device.phone !== data?.phone)
      return reject(res, 403, '请用注册或登录过此账号的浏览器找回，或切换到管理员重置码')
    headers['X-Team-Account'] = String(device.id)
  }
  const response = await fetch(upstream + '/api/v1/' + route + search, {
    method: req.method,
    headers,
    body: JSON.stringify(data),
    redirect: 'error',
    signal: AbortSignal.timeout(12000),
  })
  const result = await response.json()
  if (route === 'auth/reset-options' && result.data) {
    // 仅团队实训库允许模拟短信。
    result.data = {
      patientSignupSms: result.data.patientSignupSms === true && !result.data.demoData,
      patientSms: result.data.patientSms === true && result.data.demoData === false,
      demoData: false,
    }
  }
  if (
    route === 'auth/login' &&
    response.ok &&
    !['DOCTOR', 'PATIENT', 'CASHIER', 'PHARMACIST','TECH'].includes(result.data?.user?.role)
  )
    return reject(res, 403, '管理员仅可在主机登录')
  if (response.ok && result.code === 200 && ['auth/login','auth/signup'].includes(route)) {
    const account = route === 'auth/login' ? result.data?.user : result.data
    if (account?.id && /^1[3-9][0-9]{9}$/.test(account.phone) &&
        ['DOCTOR','CASHIER','PHARMACIST','TECH','PATIENT'].includes(account.role)) {
      for (const [key,value] of devices)
        if (value.expires <= Date.now()) devices.delete(key)
      if (proof) devices.delete(proof)
      const key = '__Host-his-device=' + randomBytes(32).toString('hex')
      devices.set(key, {id: account.id, phone: account.phone, expires: Date.now() + 7 * 86400000})
      res.setHeader('Set-Cookie', key + '; Secure; HttpOnly; SameSite=Strict; Path=/; Max-Age=604800')
    }
  }
  res.writeHead(response.status, { 'Content-Type': 'application/json;charset=UTF-8' })
  res.end(JSON.stringify(result))
}

export function gateway({ origin, cidr, invite, upstream }) {
  const devices = new Map()
  const allowed = new BlockList()
  const [address, bits] = cidr.split('/')
  allowed.addSubnet(address, Number(bits))
  const cookie = '__Host-his-team=' + randomBytes(32).toString('hex')
  return async (req, res) => {
    res.setHeader('Cache-Control', 'no-store')
    res.setHeader('Referrer-Policy', 'same-origin')
    res.setHeader('X-Content-Type-Options', 'nosniff')
    const nonce = randomBytes(16).toString('base64')
    res.setHeader(
      'Content-Security-Policy',
      "default-src 'self'; script-src 'self' 'nonce-" +
        nonce +
        "'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; frame-ancestors 'none'; form-action 'self'; base-uri 'none'",
    )
    if (
      !allowed.check(req.socket.remoteAddress) ||
      req.headers.host !== new URL(origin).host ||
      (req.headers.origin && req.headers.origin !== origin) ||
      (!['GET', 'HEAD'].includes(req.method) && req.headers.origin !== origin)
    )
      return reject(res, 403, '请使用团队局域网地址')
    const [path] = req.url.split('?')
    const search = req.url.slice(path.length)
    try {
      if (req.method === 'POST' && path === '/join') {
        const valid = new URLSearchParams(await body(req, 512)).get('invite') === invite
        if (valid) res.setHeader('Set-Cookie', cookie + '; Secure; HttpOnly; SameSite=Strict; Path=/')
        res.writeHead(303, { Location: valid ? '/' : '/?retry' })
        return res.end()
      }
      const joined = req.headers.cookie?.split(/;\s*/).includes(cookie)
      if (path.startsWith('/api/v1/')) {
        if (!joined) return reject(res, 401, '请重新打开邀请链接')
        return await relay(req, res, path.slice(8), search, upstream, devices)
      }
      if (req.method !== 'GET') return reject(res, 405, '不支持此操作')
      const asset = /^\/assets\/[a-zA-Z0-9_-]+\.(js|css|jpg|png|svg|woff2)$/.exec(path)
      if (joined && asset) {
        const file = await readFile(new URL(path.slice(1), dist))
        res.writeHead(200, { 'Content-Type': mime[asset[1]] })
        return res.end(file)
      }
      if (!appPage.test(path)) return reject(res, 404, '页面不存在')
      const page = await readFile(joined ? new URL('index.html', dist) : gate, 'utf8')
      res.writeHead(200, { 'Content-Type': 'text/html;charset=UTF-8' })
      res.end(joined ? page : page.replace('<script>', '<script nonce="' + nonce + '">'))
    } catch (err) {
      if (err.code === 'ENOENT') return reject(res, 404, '文件不存在')
      if (err instanceof SyntaxError || err instanceof RangeError)
        return reject(res, 400, '请求格式有误')
      reject(res, 502, '团队后端暂不可用，请联系组长')
    }
  }
}
