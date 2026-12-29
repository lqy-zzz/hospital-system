$ErrorActionPreference = 'Stop'
$folder = Join-Path $env:LOCALAPPDATA 'SmartHIS\beijing'
$address = (Get-Content -Raw -LiteralPath (Join-Path $folder 'server-ip')).Trim()
if ($address -notmatch '^(\d{1,3}\.){3}\d{1,3}$') { throw 'Invalid server IP' }
$known = (Join-Path $folder 'known_hosts').Replace('\', '/')
$options = @(
  '-F', 'none', '-o', 'BatchMode=yes', '-o', 'IdentitiesOnly=yes',
  '-o', 'ConnectTimeout=10', '-o', 'StrictHostKeyChecking=yes',
  '-o', 'HostKeyAlgorithms=ssh-ed25519', '-o', ('UserKnownHostsFile="' + $known + '"'),
  '-o', 'GlobalKnownHostsFile=none', '-i', (Join-Path $HOME '.ssh\smarthis_beijing')
)
Add-Type -AssemblyName PresentationFramework
if ([System.Windows.MessageBox]::Show('即将显示管理员密码，请先关闭屏幕共享。继续吗？', 'SmartHIS', 'YesNo') -ne 'Yes') { return }
try {
  $secret = ssh.exe @options "root@$address" 'cat /var/lib/smarthis/data/admin-password'
  if ($LASTEXITCODE -ne 0 -or $secret -notmatch '^[A-Za-z0-9_-]{8,72}$') { throw 'Failed to read the admin password' }
  [void][System.Windows.MessageBox]::Show("账号 admin`n当前密码 $secret`n仅限本机管理，请勿转发。", 'SmartHIS')
} finally {
  Clear-Variable -Name secret -ErrorAction SilentlyContinue
}
