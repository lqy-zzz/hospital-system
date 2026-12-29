// 组长电脑上的临时入口。只代理云端团队网关，管理员使用单独的回环地址。
import { spawn, execFileSync } from 'node:child_process'
import { X509Certificate } from 'node:crypto'
import { readFile, writeFile } from 'node:fs/promises'
import { request } from 'node:http'
import { createServer } from 'node:https'
import { BlockList, isIPv4 } from 'node:net'
import { homedir, networkInterfaces } from 'node:os'
import { join } from 'node:path'
import { setTimeout as sleep } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'

const dir = join(process.env.LOCALAPPDATA, 'SmartHIS', 'beijing')
const ip = (await readFile(join(dir, 'server-ip'), 'utf8')).trim()
if (!isIPv4(ip)) throw Error('云主机地址无效')
const ssh = [
  '-F',
  'none',
  '-o',
  'BatchMode=yes',
  '-o',
  'IdentitiesOnly=yes',
  '-o',
  'ConnectTimeout=10',
  '-o',
  'ServerAliveInterval=25',
  '-o',
  'ServerAliveCountMax=3',
  '-o',
  'StrictHostKeyChecking=yes',
  '-o',
  'HostKeyAlgorithms=ssh-ed25519',
  '-o',
  'UserKnownHostsFile="' + join(dir, 'known_hosts').replaceAll('\\', '/') + '"',
  '-o',
  'GlobalKnownHostsFile=none',
  '-i',
  join(homedir(), '.ssh', 'smarthis_beijing'),
]
const host = 'root@' + ip
const nic = networkInterfaces()[process.argv[2] || 'WLAN']?.find(
  (n) =>
    n.family === 'IPv4' &&
    !n.internal &&
    /^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(n.address),
)
if (!nic?.cidr) throw Error('请连接团队 Wi-Fi')
const allowed = new BlockList()
allowed.addSubnet(nic.address, Number(nic.cidr.split('/')[1]))
const authority = nic.address + ':17444'
const origin = 'https://' + authority
const base = new URL('../../.tools.local/lan/' + nic.address, import.meta.url)
const pfx = await readFile(new URL(base.href + '.p12'))
const passphrase = await readFile(new URL(base.href + '.keypass'), 'utf8')
const cert = new X509Certificate(
  execFileSync(
    'keytool',
    [
      '-exportcert',
      '-alias',
      'smarthis',
      '-keystore',
      fileURLToPath(base) + '.p12',
      '-storetype',
      'PKCS12',
      '-storepass:env',
      'HIS_KEYPASS',
    ],
    { windowsHide: true, env: { ...process.env, HIS_KEYPASS: passphrase } },
  ),
)
if (!cert.checkIP(nic.address) || Date.parse(cert.validTo) <= Date.now())
  throw Error('局域网证书不可用')

const loop = '127.0.0.1'
const tunnel = spawn(
  'ssh',
  [
    ...ssh,
    '-o',
    'ExitOnForwardFailure=yes',
    '-N',
    '-L',
    '127.0.0.1:18788:127.0.0.1:18789',
    '-L',
    '127.0.0.1:18791:127.0.0.1:18790',
    host,
  ],
  { windowsHide: true, stdio: 'ignore' },
)
process.on('exit', () => tunnel.kill())
for (const signal of ['SIGINT', 'SIGTERM']) process.on(signal, () => process.exit(0))
tunnel.on('exit', () => {
  console.error('SSH 已断开，请重新启动')
  process.exit(1)
})

const team = createServer(
  { pfx, passphrase, minVersion: 'TLSv1.2', requestTimeout: 20000 },
  (req, res) => {
    if (
      !allowed.check(req.socket.remoteAddress) ||
      req.headers.host !== authority ||
      (req.headers.origin && req.headers.origin !== origin) ||
      !req.url.startsWith('/') ||
      !['GET', 'POST', 'PUT', 'DELETE'].includes(req.method)
    ) {
      res.writeHead(403).end()
      return
    }
    const headers = { host: authority }
    for (const name of ['origin', 'cookie', 'authorization', 'content-type', 'content-length']) {
      if (req.headers[name]) headers[name] = req.headers[name]
    }
    const upstream = request(
      { host: loop, port: 18791, path: req.url, method: req.method, headers },
      (reply) => {
        res.writeHead(reply.statusCode, reply.headers)
        reply.on('error', () => res.destroy())
        reply.pipe(res)
      },
    )
    upstream.setTimeout(20000, () => upstream.destroy())
    upstream.on('error', () => (res.headersSent ? res.destroy() : res.writeHead(502).end()))
    req.on('aborted', () => upstream.destroy())
    req.pipe(upstream)
  },
)

for (let i = 0; i < 20; i++) {
  const r = await fetch('http://127.0.0.1:18788/api/v1/auth/reset-options', {
    signal: AbortSignal.timeout(2500),
  }).catch(() => null)
  if (r?.ok && (await r.json()).data?.demoData === false) break
  if (i === 19) throw Error('无法连接云端实训库')
  await sleep(700)
}
const gate = await new Promise((resolve, reject) => {
  request({ host: loop, port: 18791, headers: { host: authority }, timeout: 6000 }, (r) => {
    r.resume()
    resolve(r.statusCode)
  })
    .on('error', reject)
    .on('timeout', () => reject(Error('团队网关超时')))
    .end()
})
if (gate !== 200) throw Error('团队入口地址与云端 HIS_ORIGIN 不匹配')
const invite = execFileSync('ssh', [...ssh, host, 'cat /var/lib/smarthis/data/invite'], {
  windowsHide: true,
  encoding: 'utf8',
  timeout: 16000,
}).trim()
if (!/^[\w-]{32}$/.test(invite)) throw Error('云端邀请码无效')
const frontend = fileURLToPath(new URL('../../frontend/', import.meta.url))
const { preview } = await import('../../frontend/node_modules/vite/dist/node/index.js')
await preview({
  root: frontend,
  configFile: false,
  preview: {
    host: loop,
    port: 15788,
    strictPort: true,
    cors: false,
    proxy: { '/api': 'http://127.0.0.1:18788' },
  },
})
team.listen(17444, nic.address, async () => {
  await writeFile(
    join(dir, '云端邀请.txt'),
    [
      'SmartHIS 云端实训 · 仅限组内分享，同一 Wi-Fi 使用。',
      origin + '/#join=' + invite,
      '如链接被截断，请打开 ' + origin + '/ 并输入邀请码 ' + invite,
      '这是临时自签名证书。请核对 SHA-256 指纹，不能核对或不一致时停止访问。',
      cert.fingerprint256,
      '只使用虚构手机号、虚构资料和独立的实训密码。员工注册后需要管理员审核。',
    ].join('\r\n'),
    { mode: 0o600 },
  )
  console.log('团队入口已就绪', origin, '本机管理入口 http://127.0.0.1:15788/')
})
