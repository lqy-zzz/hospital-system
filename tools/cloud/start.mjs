import { spawn } from 'node:child_process'
import { createServer } from 'node:http'
import { randomBytes } from 'node:crypto'
import { access, mkdir, readFile, writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { setTimeout as delay } from 'node:timers/promises'
import { gateway } from '../team-lan/gateway.mjs'

const origin = process.env.HIS_ORIGIN
if (!origin || !origin.startsWith('https://') || new URL(origin).origin !== origin) {
  throw new Error('请用 HIS_ORIGIN 设置团队 HTTPS 地址，末尾不加斜线')
}
const jar = fileURLToPath(new URL('../../backend/smarthis.jar', import.meta.url))
await access(jar)
await access(new URL('../../frontend/dist/index.html', import.meta.url))
const loopback = '127.0.0.1'
const upstream = 'http://127.0.0.1:18789'

// 工作目录是持久卷，发布新版本时不得将数据或密钥打入应用包。
process.umask(0o077)
await mkdir('data', { recursive: true, mode: 0o700 })
async function secret(filename, format) {
  try {
    await writeFile(filename, randomBytes(24).toString('base64url'), { flag: 'wx', mode: 0o600 })
  } catch (error) {
    if (error.code !== 'EEXIST') throw error
  }
  const value = (await readFile(filename, 'utf8')).trim()
  if (!format.test(value)) throw new Error('密钥文件无效 ' + filename)
  return value
}

const invite = await secret('data/invite', /^[A-Za-z0-9_-]{32}$/)
const password = await secret('data/admin-password', /^[A-Za-z0-9_-]{8,72}$/)
const api = spawn(
  'java',
  [
    '-Xmx512m',
    '-jar',
    jar,
    '--spring.profiles.active=team',
    '--server.address=' + loopback,
    '--server.port=18789',
    '--springdoc.api-docs.enabled=false',
    '--springdoc.swagger-ui.enabled=false',
  ],
  { stdio: 'inherit', env: { ...process.env, HIS_INITIAL_ADMIN_PASSWORD: password } },
)
const server = createServer(
  { headersTimeout: 10000, requestTimeout: 20000 },
  gateway({
    origin,
    cidr: '127.0.0.1/32',
    invite,
    upstream,
  }),
)
let stopping = false
function stop() {
  stopping = true
  server.close()
  api.kill('SIGTERM')
}
process.once('SIGTERM', stop)
process.once('SIGINT', stop)
api.once('exit', () => {
  if (!stopping) process.exitCode = 1
  server.close()
})
server.on('error', (error) => {
  console.error(error.message)
  process.exitCode = 1
  stop()
})
try {
  // 核对持久卷中的管理员密码。校验失败不开放团队入口，不改写账号。
  let ready = false
  for (let attempt = 0; attempt < 90 && !stopping && api.exitCode === null; attempt++) {
    await delay(1000)
    try {
      const r = await fetch(upstream + '/api/v1/auth/reset-options', {
        signal: AbortSignal.timeout(2000),
      })
      const options = (await r.json()).data
      if (options?.demoData === false && options?.patientSignupSms === true) {
        ready = true
        break
      }
    } catch {
      /* 等待 JVM 和本地数据源启动 */
    }
  }
  if (!ready || stopping) throw new Error('团队后端未就绪')
  const check = await fetch(upstream + '/api/v1/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'admin', password }),
    signal: AbortSignal.timeout(10000),
  })
  if (!check.ok || (await check.json()).data?.user?.role !== 'ADMIN')
    throw new Error('云端管理员校验失败，请核对持久卷')
  if (!stopping) server.listen(18790, loopback, () => console.log('团队入口就绪，仅监听回环地址 18790'))
} catch (error) {
  if (!stopping) {
    console.error(error.message)
    process.exitCode = 1
    stop()
  }
}
