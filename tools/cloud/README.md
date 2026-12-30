# SmartHIS 云端团队实训包

供单台 Linux 云主机上的虚构数据实训。应用包只带程序和静态资源。数据库、管理员密码、邀请密钥留在云主机的持久化工作目录中。请先确认云资源、流量与磁盘费用，未确认时不要创建或续费实例。

## 启动

1. 准备 Java 21、Node.js 22 或 24、普通服务用户和独立持久化目录。将压缩包解压到 /opt/smarthis。以下命令假设 /var/lib/smarthis 由该服务用户独占，权限 700。
2. 为团队准备合法可用的 HTTPS 站点。用实际站点替换下方示例地址，不要在末尾加斜杠。站点未配置前只做回环测试。中国内地公网服务需先确认适用的备案要求。
3. 用服务用户运行以下命令。长期运行可用服务管理器设置相同的启动命令、工作目录和环境变量。

```sh
cd /var/lib/smarthis
HIS_ORIGIN=https://his.example.com node /opt/smarthis/tools/cloud/start.mjs
```

4. 将 HTTPS 站点反向代理到 127.0.0.1:18790，保留浏览器的 Host 和 Origin。仅允许团队访问，保护好邀请链接。请勿对公网开放 18789、18790、数据库端口或开发服务器。应用不会申请域名或证书。
5. 队友在该 HTTPS 站点输入 data/invite 中的邀请码。使用虚构手机号和独立密码。患者注册验证码在页面展示，不能验证真实号码归属。员工申请由管理员审核，患者和已审核的普通员工可在最近 7 天注册或登录该账号的浏览器使用模拟验证码找回。服务重启后重新打开邀请链接并登录，换设备或无法登录时请管理员核验并发放重置码。管理员账号禁止短信找回。请保留 Cookie 转发，不要公开后端端口。

## 管理员与数据

- 首次启动生成独立管理员密码，保存在工作目录的 data/admin-password 中。仅供管理员使用，不能发送给队友。已有库与管理员密码不匹配时，入口会拒绝启动，不会重置库内密码。
- 管理员用 SSH 连接云主机。示例命令为 `ssh -N -L 127.0.0.1:18788:127.0.0.1:18789 smarthis-cloud`，其中 smarthis-cloud 是已配置的 SSH 主机别名。在组长电脑的 frontend 目录另开 PowerShell，执行下方命令，再用浏览器访问 http://127.0.0.1:15788/ 登录 admin。该入口和本地 15785 实训库互相独立。

```powershell
$env:HIS_BACKEND='http://127.0.0.1:18788'
npm run dev -- --host 127.0.0.1 --port 15788 --strictPort
```

- 数据文件位于 data/team.mv.db，单实例运行。停服后备份完整 data 目录并保护密钥。更新时仅替换程序包，保持工作目录不变。本包不会上传已有本地数据。请避免让团队同时在本地和云端分开录入资料。
- 重新打包前在 backend 运行 Maven Wrapper 的 test 和 package，在 frontend 运行 npm run build。然后在仓库根目录运行 `python tools/cloud/package.py`。归档位于 .tools.local/SmartHIS-cloud.zip。

## 备案期间的组内访问

组长电脑运行 `node tools/cloud/wifi.mjs WLAN`。需要 Node.js 22 或 24、Java keytool、Windows OpenSSH、已构建的前端及本机已生成的 Wi-Fi 证书。此工具读取当前 Windows 用户的 `%LOCALAPPDATA%\SmartHIS\beijing\server-ip` 和 `known_hosts`。首次使用前通过阿里云管理控制台核对 SSH 主机公钥，专用登录密钥保存在用户目录下的 `.ssh\smarthis_beijing`。

| 入口 | 用法 |
| --- | --- |
| 队友 | 组长将 `%LOCALAPPDATA%\SmartHIS\beijing\云端邀请.txt` 中的邀请链接和指纹私发给组员。同一 Wi-Fi 下使用浏览器打开。遇到自签名证书提示时先核对指纹，无法核对时停止访问。 |
| 组长 | 在组长电脑打开 http://127.0.0.1:15788/ ，使用 admin 审核员工。需要查看初始密码时，在未共享屏幕的情况下使用 PowerShell 7 运行 `tools/cloud/查看云端管理密码.ps1`。 |
| 数据 | 两个入口共用服务器的同一个持久化数据库。旧端口 15785 和 17443 指向另一套本地数据，请勿混用。 |

临时入口只绑定 WLAN 的私有 IPv4 地址和 17444 端口，限制同一子网并检查邀请码。HTTPS 经 SSH 转发到云端团队网关。管理入口和 SSH 本机端口仅监听回环。组长电脑需保持开机、联网。无线网络的客户端隔离可能阻止其他电脑访问。若地址变动，检查证书和云端 HIS_ORIGIN 后再启动。程序拒绝不匹配的配置。

## 公网启用条件

1. 本人完成[网站 ICP 备案](https://help.aliyun.com/zh/icp-filing/basic-icp-service/getting-started/quick-start-for-icp-filing-for-personal-websites)，如实说明是限制组内访问的课程实训，仅使用虚构资料。按实际用途和主管部门要求核对主体、名称及所需材料。首次备案通过之前保持公网网站关闭。
2. 审核通过后，按批准的域名配置 DNS 和正式 TLS 证书。在网站底部按要求展示真实备案号及查询链接。将 `site.conf.template` 中的 `__DOMAIN__` 替换为实际域名，核对证书路径，将配置放在 Nginx 的 http 上下文，禁用不需要的默认站点。只向团队网关转发请求。
3. 在切换前备份数据，将服务的 HIS_ORIGIN 改为完整 HTTPS 地址，重启 SmartHIS。先检查 `nginx -t` 和本机 HTTPS 回源，再启用对外访问。切换后旧 Wi-Fi 邀请地址停止使用，重新生成正式域名邀请。验证无邀请码时不能访问 API、管理员无法从团队入口登录、员工需要审核、云端数据仍存在。
4. 站点上线后组长通过上文 SSH 隧道单独访问管理端，不对公网开放管理、后端、数据库或开发服务器。备案后的其他手续按主管部门要求办理。
