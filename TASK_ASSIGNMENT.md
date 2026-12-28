# 专属任务卡 · 熊梽巍（`feat/xiongzhiwei-doctor-station`）

- **负责模块**　医生打卡、接诊队列、电子病历、处方审方与检查申请
- **专用分支**　`feat/xiongzhiwei-doctor-station`
- **版本**　v2.2 · 2026 年 12 月 28 日核查。主干 `7b02d9c`，本分支 `426f0f6`，接口契约 v1.1。
- **开工命令**　先确认工作区干净，再同步自己的远端分支。
  ```bash
  git fetch origin
  git switch feat/xiongzhiwei-doctor-station
  git merge --ff-only origin/feat/xiongzhiwei-doctor-station
  ```

---

> **必读定稿文档（开工前核对）**：`docs/deliverables/00_SmartHIS系统流程与设计定稿方案.docx`（5 分钟全局定稿）、`docs/API_CONTRACT.md`（v1.1 含第 7 节跨模块联调约定）、`docs/REQUIREMENT_RESEARCH_GUIDE.md`（5 角色闭环与异常兜底手册）。

## 1 已完成事项与接口
- **主干共享**　`POST /api/v1/doctor/duty-status` 管理打卡，`GET /api/v1/doctor/summary` 返回今日汇总。`GET /api/v1/doctor/queue` 已含 `patientName` 和 `allergyTags`。
- `POST /api/v1/doctor/registrations/{regId}/call` 叫号后进入 `IN_CONSULT`。`POST /api/v1/doctor/records` 保存或更新病历。`POST /api/v1/doctor/registrations/{regId}/finish` 完诊。
- `POST /api/v1/doctor/prescriptions` 强制审方，阻断留痕无账单。`POST /api/v1/doctor/exam-orders` 生成检查单、已存路线和账单。
- **本分支初版**　`7acaa74` 已接打卡、队列、叫号、病历、预检、正式开方、检查申请、路线回查和完诊。422 现为页内提示。尚未合入主干。
- **涉及数据表**　`sys_user.on_duty_status`、`registration`、`medical_record`、`prescription`、`prescription_item`、`exam_order`、`exam_schedule_plan`、`billing_record`。

## 2 待开发任务
- **P0 接诊连续性**　进入页面从 `GET /api/v1/auth/me` 恢复打卡状态，标明今日开放排班余号。防止第二次叫号覆盖患者。刷新、切换菜单或打开双窗口后可恢复本人进行中的接诊。
- **P0 患者隔离**　换患者清空勾选、病历草稿和审方结果。药品增删改时清除旧预检及阻断明细。阻止重复开方、开单。开单成功后路线加载失败，只重查路线。
- **P0 标签与 P1 弹窗**　队列和接诊区高亮缺失标签。正式 `422` 用红色弹窗逐条显示 `error.auditHits` 的药品、原因及建议，空明细显示 `error.message`。

## 3 联调依赖
- **熊爽、龚宇瀚**　核对 1 号排班同一 `regId` 付款前后可见性。回传 `rxId`、`orderId` 匹配 RX、EXAM 账单，核对完诊与归档。
- **付罗清、李青原**　补录标签后重查并重新审方。与组长约定本人 `IN_CONSULT` 回查方案。待诊队列仅含 WAITING，不可依赖它恢复接诊。

## 4 允许修改范围
- **仅允许修改下列路径**
  - `backend/src/main/java/com/smarthis/module/doctor/**`
  - `frontend/src/pages/doctor/**`
- **禁止越界**　不得修改其他模块、`common/`、共享 API、`AGENTS.md`、`docs/schema.sql`、`docs/API_CONTRACT.md`、`backend/pom.xml` 或 `frontend/package.json`。公共变更与跨模块测试交李青原。

## 5 AI 开发提示词
```text
协助熊梽巍在 feat/xiongzhiwei-doctor-station 完成 SmartHIS 增量开发。
先完整阅读 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 3 节、第 7 节和本卡。
只改本卡列出的路径，沿用既有技术栈和 Result<T>，不重建已实现接口。
基于现有医生页修复打卡、接诊恢复、防串单和重复提交。复用队列姓名与过敏字段，补未采集高亮和 422 弹窗，验证 WARN 及已存路线。
执行本卡两条验证命令，失败时定位修复并重跑，不得跳过测试。
```

## 6 验收标准与 6 天节点
- 未付款或未在岗叫号返回 `409`。付费在岗后能叫号、更新病历、完诊。连续接诊两人不串检查项，刷新可恢复，重复完诊返回 `409`。
- 在实训种子数据中，赵测试的过敏示例触发 `422` 且无处方费。另测放行和预警，分别核对每张处方仅一笔账单。四项检查只生成一张检查单，路线可回查，完诊后档案可见。
- **Day 1（12 月 27 日）**　核对现有接口、模块归属和交接人。
- **Day 2（12 月 28 日 22:00 前）**　提交工作站修复 PR，附付款入队、打卡和接诊切换证据。
- **Day 3（12 月 29 日 22:00 前）**　复测阻断改方、WARN、重复点击、四项路线和归档。
- **Day 4–6（12 月 30 日至 1 月 2 日）**　30 日在独立 MySQL 演示库做五角色网页联调和两轮核账。31 日冻结功能、清理 P0/P1。1 月 1–2 日三分钟彩排与交付。
- **彩排分工**　演示赵测试的过敏阻断、换用可通过的演示处方和四项检查，交接收费窗口。
- **提交前验证**　分别从仓库根目录执行 `cd backend && .\mvnw.cmd test` 和 `cd frontend && npm run build`。失败须修复重跑，不得跳过测试。两项均通过后，在 PR 中附上结果及成功与异常场景的脱敏截图。
- **合并规则**　只通过 PR 合入 `main`。业务提交与任务卡分开。若分支差异含专属卡，由组长从最新主干单独集成业务改动，保留本人分支两份卡。

## 7 接口 v1.1 与异常兜底自检点（v2.2 修订）

- **叫号冲突**　仅当日已付挂号且医生 `ON_DUTY` 可叫号。409 后重查打卡状态、队列及进行中接诊，不自动重放。验证双窗口不能覆盖同一医生的当前患者。
- **过敏核对**　`allergyTags` 为 null、空串或全空白时高亮「未采集」，提示当面核实与补录。缺失本身不触发阻断，不能显示为无过敏。
- **开单核对**　`POST /api/v1/audit/prescription` 预检 200 不落库。正式 BLOCK 返回 422，保留 `AUDIT_BLOCKED`，不收费、不发药。WARN 一次保存。核对 `GET /api/v1/scheduling/exam-orders/{orderId}` 的已存步骤与订单耗时。
