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
5. 队友在该 HTTPS 站点输入 data/invite 中的邀请码。使用虚构手机号和独立密码。患者注册验证码在页面展示，不能验证真实号码归属。员工申请由管理员审核，忘记密码时由管理员核验并发放重置码。

## 管理员与数据

- 首次启动生成独立管理员密码，保存在工作目录的 data/admin-password 中。仅供管理员使用，不能发送给队友。已有库与管理员密码不匹配时，入口会拒绝启动，不会重置库内密码。
- 管理员用 SSH 连接云主机。示例命令为 `ssh -N -L 127.0.0.1:18788:127.0.0.1:18789 smarthis-cloud`，其中 smarthis-cloud 是已配置的 SSH 主机别名。在组长电脑的 frontend 目录另开 PowerShell，执行下方命令，再用浏览器访问 http://127.0.0.1:15788/ 登录 admin。该入口和本地 15785 实训库互相独立。

```powershell
$env:HIS_BACKEND='http://127.0.0.1:18788'
npm run dev -- --host 127.0.0.1 --port 15788 --strictPort
```

- 数据文件位于 data/team.mv.db，单实例运行。停服后备份完整 data 目录并保护密钥。更新时仅替换程序包，保持工作目录不变。本包不会上传已有本地数据。请避免让团队同时在本地和云端分开录入资料。
- 重新打包前在 backend 运行 Maven Wrapper 的 test 和 package，在 frontend 运行 npm run build。然后在仓库根目录运行 `python tools/cloud/package.py`。归档位于 .tools.local/SmartHIS-cloud.zip。
