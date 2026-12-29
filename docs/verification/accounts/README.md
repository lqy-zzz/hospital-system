# SmartHIS v1.3 账号与登录验收

本轮在 `feat/o3-clinical-redesign` 上验证。新账号使用演示手机号和密码。手机号用于注册和模拟短信找回。未校验号码归属，未接入真实短信或微信。原有账号沿用用户名。预置管理员仅限封闭的本机实训环境。

## 团队库

[团队登录页](team-login.png)只提供账号登录、注册和密码找回。[挂号与排班](team-departments.png)初始有 2 个门诊、6 个服务区域，排队人数均为 0。手动核对管理员登录、开放注册和空排班。临时文件库测试会核对首次初始化仅有管理员和基础配置，重开后保留新增账号及队列变化。团队库不使用下列自动化脚本。

## 独立演示库浏览器验收

| 流程 | 结果 |
| --- | --- |
| [桌面登录](login.png)与[手机登录](mobile.png) | Edge 加载生产包内的本地照片。桌面左图右表单，手机顶部横幅，无整页横向滚动。初始密码为空。 |
| [患者注册](patient.png) · [手机端](patient-mobile.png) | 错码提交被拒绝，正确验证码注册成功。新账号创建独立档案并使用手机号和密码登录。 |
| [门诊筛选](departments.png) · [手机端](departments-mobile.png) | 两个门诊可筛选医生排班，检查室、药房和收费窗口展示队列。 |
| [医生注册](doctor.png)与[管理员审核](approval.png) | 医生、收费员、药师逐一提交申请。待审核时登录被拒绝，管理员核实后分别分配呼吸与全科门诊、综合收费窗口、门诊西药房，三人均成功登录。 |
| [患者自助找回](sms.png) · [手机端](sms-mobile.png) | 在 390 像素宽的浏览器内获取并输入模拟验证码。倒计时期间不能重复发送，改密后旧会话失效，旧密码被拒绝，新密码登录成功。 |
| [管理员重置码](reset.png) | 管理员为新患者生成一次性重置码。重置后旧页面刷新回到登录页，原密码失效，新密码登录成功。截图不含有效重置码。 |

按照 [五角色浏览器联调](../o3/README.md#本机复现) 启动独立的 test 后端和前端，使用全新 H2 实训库。安装 Playwright 并使用本机 Edge。在仓库根目录执行 `python docs/verification/accounts/replay.py --test-h2`。脚本会写入虚构账号，截图保存至 `.tools.local/access-replay`。重复前重启 test 后端。另已回归原有五角色门诊流程，唯一的非成功状态是预期的处方阻断 422。

## 构建与升级

上一版 56 项测试已通过 H2 和独立 MySQL 8.4.10。当前 H2 套件共 66 项，覆盖团队库初始化与重开、患者注册验证码、自助找回、账号和环境限制、错误次数、验证码过期和重发、旧会话失效。前端用 Vite 6.4.6 生产构建。

```text
backend> .\mvnw.cmd test
[INFO] Tests run: 66, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS

frontend> npm run build
npm notice run tsc --noEmit && vite build
✓ 2310 modules transformed.
dist/assets/campus-ZLbPlcwb.jpg     239.69 kB
✓ built in 5.08s
```

在隔离 MySQL 8.4.10 导入 5ab9956 的结构和种子数据后，执行 [v1.3 增量迁移](../../migrations/v1.3.sql)。原有 16 张表、6 个启用账号和模拟挂号保留。仅为 sys_user 增加待审核状态、凭据版本、重置码摘要及有效期。升级步骤见[本地联调指南](../../QUICKSTART.md)。

## 照片署名

[深圳大学总医院2022.jpg](https://commons.wikimedia.org/wiki/File:深圳大学总医院2022.jpg) 由 Iswzo 摄于 2022 年 7 月 31 日，来自维基共享资源，按 [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) 许可使用。仓库保留 1280 像素宽的[照片文件](../../../frontend/src/pages/login/campus.jpg)。页面通过 CSS 适配画幅，照片及其适配版本沿用该许可。仅作实训场景配图，与院方无合作或背书关系。
