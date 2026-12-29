# 五角色功能审查与回归记录

2026-12-29 在 `feat/o3-clinical-redesign` 工作区完成。用 Edge 运行前端生产构建，连接本机独立的 H2 演示库和全新 H2 团队库，全部使用虚构资料。未连接或更新云端环境，未对独立 MySQL、真实短信、真实支付或公网访问做验收。

## 页面覆盖与截图

五个角色共 24 个主菜单入口，均实际点击并操作。另对患者、医生、管理员分别打开全景的 8 个栏目，核对概览、生命体征、过敏与风险、电子病历、处方与医嘱、检查与导诊路线、收费账单和就诊时间轴。五个角色均验证刷新、切换应用、390 × 844 导航和退出。共保留 46 张截图。

| 角色 | 主菜单数 | 页面与附加截图 |
| --- | ---: | --- |
| 患者 | 4 | [挂号与排班](screens/PATIENT-registration.png) · [我的档案](screens/PATIENT-patients.png) · [检查调度](screens/PATIENT-scheduling.png) · [收费结算](screens/PATIENT-billing.png) · [时间轴](screens/PATIENT-timeline.png) · [窄屏调度](screens/PATIENT-mobile.png) |
| 医生 | 5 | [服务队列](screens/DOCTOR-queue.png) · [患者名录](screens/DOCTOR-patients.png) · [检查调度](screens/DOCTOR-scheduling.png) · [处方审方](screens/DOCTOR-audit.png) · [运营指挥台](screens/DOCTOR-analytics.png) · [时间轴](screens/DOCTOR-timeline.png) · [窄屏调度](screens/DOCTOR-mobile.png) |
| 收费员 | 4 | [挂号与排班](screens/CASHIER-registration.png) · [患者名录](screens/CASHIER-patients.png) · [检查调度](screens/CASHIER-scheduling.png) · [收费结算](screens/CASHIER-billing.png) · [窄屏调度](screens/CASHIER-mobile.png) |
| 药师 | 3 | [检查调度](screens/PHARMACIST-scheduling.png) · [处方审方](screens/PHARMACIST-audit.png) · [西药房发药](screens/PHARMACIST-pharmacy.png) · [窄屏调度](screens/PHARMACIST-mobile.png) |
| 管理员 | 8 | [挂号与排班](screens/ADMIN-registration.png) · [患者名录](screens/ADMIN-patients.png) · [检查调度](screens/ADMIN-scheduling.png) · [处方审方](screens/ADMIN-audit.png) · [收费结算](screens/ADMIN-billing.png) · [西药房发药](screens/ADMIN-pharmacy.png) · [运营指挥台](screens/ADMIN-analytics.png) · [系统管理](screens/ADMIN-admin.png) · [时间轴](screens/ADMIN-timeline.png) · [窄屏调度](screens/ADMIN-mobile.png) |

## 实际发现与修复

| 触发操作 | 修复与回归结果 |
| --- | --- |
| 切换到心内科时查询失败，原科室仍显示可挂号 | 新请求立即移除旧号源，只接受最后一次查询。模拟迟到响应、500、清空日期和重置筛选均通过 |
| 收费员为甲代挂，进入退号确认后选乙 | 仅显示当前患者的回执，换人后清除确认和成功提示。重新检索前取消选中，选回甲后可以退号 |
| 管理员切换排班科室或医生位于第二页 | 清除原医生，按科室校验可用医生，遍历账号分页。模拟第 101 个账号和实际新注册医生均可选 |
| 团队空库显示固定患者和药品编号的演示场景 | 独立审方和医生预检仅在演示配置开启时显示场景。团队库无数据时提示建档和入库，有数据后手动预检通过 |
| 快速建档取消后再次点击无反应，局域网刷新建档路径返回 404 | 三种有权限的角色均验证取消后重开与刷新。局域网网关放行建档页面路径，未邀请访客仍进入邀请页，管理路径仍受限 |

## 端到端结果

- 在独立空库中使用五个浏览器会话。管理员以外的四个角色自行注册，管理员审核员工、排班并另行驳回一个测试申请。患者[挂号](team/booked.png)并自助缴费，医生打卡接诊、写病历、开方并完诊，收费员收款。药师建药入库 10 盒，补货 2 盒，[确认发药](team/dispensed.png)后余 11 盒。患者看到[归档病历](team/archive.png)。另核对了[空库提示](team/empty.png)与[手动审方](team/manual.png)。
- 演示库验证[登录](workflow/login.png)、[患者短信注册](workflow/patient.png)、[员工审批](workflow/approval.png)、管理员重置码、患者模拟短信找回、旧密码和旧令牌失效，以及[手机挂号页](workflow/departments-mobile.png)。
- 门诊脚本通过 API 准备候诊记录，随后在浏览器操作[患者全景](workflow/chart.png)、[移动端病历](workflow/mobile-drawer.png)、体征、辅助草稿、[过敏拦截](workflow/blocked.png)、检查开单、[路线对比](workflow/route.png)、缴费和[发药](workflow/pharmacy.png)。正式处方触发的 422 是预期阻断。三种有审方权限的角色均核对过敏、配伍、重复、超量和放行五种结果。
- 患者访问他人全景、收费员和药师直达全景均被拒绝。医生看板不请求营收明细。模拟图表文件加载失败、断网、403、500 和新旧会话 401 均按预期恢复或退出。仅在隔离演示库写入检验科队列 9 人并恢复早高峰，回查为 6 人。

## 复测方式

后端 JUnit 66 项通过，失败、错误、跳过均为 0。前端类型检查与生产构建通过。Node 测试 8 项通过。五组浏览器脚本全部通过。

```powershell
cd backend
.\mvnw.cmd test
cd ../frontend
npm run build
cd ..
node --test docs/verification/congestion.test.mjs tools/team-lan/gateway.test.mjs
```

浏览器脚本依赖 Python Playwright 和 Edge。使用仅监听 127.0.0.1 的 Vite preview，通过 `HIS_BACKEND` 指向对应实例。以下顺序会产生测试记录，首组从全新 `test` 内存库开始，端口 15783。最后一组使用端口 15793，指向单独空目录启动的 `team` 测试实例，给脚本设置 `AUDIT_TEST_PASSWORD` 为该实例的临时初始管理员密码。不要连接队友共用库。

```powershell
python docs/verification/o3/replay.py --fresh-h2
python docs/verification/accounts/replay.py --test-h2
python docs/verification/registration_replay.py --test-h2
python docs/verification/production_smoke.py --port 15783 --screenshots .tools.local/five-role/screens
python docs/verification/team_replay.py --fresh-team
```

排班脚本对错误响应、请求顺序和第二页医生使用浏览器网络模拟。其余代挂、退号及队列写入均调用本机后端。团队联测使用实际注册、审批和业务接口。窄屏核对使用浏览器视口，未使用实体手机。
