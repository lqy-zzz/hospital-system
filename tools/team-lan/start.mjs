import { createServer } from 'node:https'
import { networkInterfaces } from 'node:os'
import { randomBytes, X509Certificate } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { access, mkdir, readFile, writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { gateway } from './gateway.mjs'

// 仅选定一张内网网卡。不会绑定通配地址、转发开发服务器或监听数据库端口。
const device = process.argv[2] || 'WLAN'
const nic = networkInterfaces()[device]?.find(
  (n) =>
    n.family === 'IPv4' &&
    !n.internal &&
    /^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(n.address),
)
if (!nic?.cidr) throw new Error('找不到局域网 IPv4 地址，请检查网络连接和网卡名称')
const port = 17443
const origin = 'https://' + nic.address + ':' + port
const upstream = 'http://127.0.0.1:18785'
const options = await fetch(upstream + '/api/v1/auth/reset-options', { redirect: 'error' }).then((r) =>
  r.json(),
)
if (options.data?.demoData !== false || !options.data?.patientSignupSms) {
  throw new Error('请先启动 18785 端口的 team 后端并检查注册短信配置')
}
await access(new URL('../../frontend/dist/index.html', import.meta.url))
const dir = new URL('../../.tools.local/lan/', import.meta.url)
await mkdir(dir, { recursive: true, mode: 0o700 })
const certFile = new URL(nic.address + '.p12', dir)
const secretFile = new URL(nic.address + '.keypass', dir)
let passphrase
try {
  passphrase = await readFile(secretFile, 'utf8')
} catch (err) {
  if (err.code !== 'ENOENT') throw err
  passphrase = randomBytes(30).toString('hex')
  await writeFile(secretFile, passphrase, { mode: 0o600, flag: 'wx' })
}
function keytool(...args) {
  return execFileSync(
    'keytool',
    [
      ...args,
      '-alias',
      'smarthis',
      '-keystore',
      fileURLToPath(certFile),
      '-storetype',
      'PKCS12',
      '-storepass:env',
      'HIS_KEYPASS',
    ],
    {
      windowsHide: true,
      env: { ...process.env, HIS_KEYPASS: passphrase },
    },
  )
}
try {
  await access(certFile)
} catch (err) {
  if (err.code !== 'ENOENT') throw err
  keytool(
    '-genkeypair',
    '-keyalg',
    'EC',
    '-groupname',
    'secp256r1',
    '-validity',
    '180',
    '-dname',
    'CN=SmartHIS LAN',
    '-ext',
    'SAN=IP:' + nic.address,
    '-ext',
    'EKU=serverAuth',
  )
}
const cert = new X509Certificate(keytool('-exportcert'))
if (Date.parse(cert.validTo) <= Date.now() || !cert.checkIP(nic.address))
  throw new Error('需要更新局域网证书')
const invite = randomBytes(16).toString('base64url')
const server = createServer(
  {
    pfx: await readFile(certFile),
    passphrase,
    minVersion: 'TLSv1.2',
    requestTimeout: 20000,
    headersTimeout: 10000,
  },
  gateway({ origin, cidr: nic.cidr, invite, upstream }),
)
server.listen(port, nic.address, async () => {
  const file = new URL('邀请队友.txt', dir)
  await writeFile(
    file,
    [
      'SmartHIS · 同一局域网团队实训',
      '请只在组内分享此邀请。用浏览器直接打开下方完整链接。',
      origin + '/#join=' + invite,
      '',
      '如果链接被截断，可打开 ' + origin + '/ 并输入团队邀请码 ' + invite,
      '这是主机自签名证书，请向组长核对证书 SHA-256 指纹，指纹不符请停止访问。',
      cert.fingerprint256,
      '请使用虚构手机号、姓名和独立的实训密码。员工申请由组长审核。',
    ].join('\r\n'),
    { mode: 0o600 },
  )
  console.log(
    'SmartHIS LAN',
    origin,
    '\n邀请文件',
    fileURLToPath(file),
    '\n证书 SHA-256',
    cert.fingerprint256,
  )
})
