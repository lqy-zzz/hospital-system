# 专属任务卡 · 熊梽巍（`feat/xiongzhiwei-doctor-station`）

- **负责模块**　医生打卡、接诊队列、电子病历、处方审方与检查申请
- **专用分支**　`feat/xiongzhiwei-doctor-station`
- **版本**　v2.1 · 基于 `main` 最新定稿方案与 `API_CONTRACT.md` v1.1，已完成事项为团队共享成果。
- **开工命令**　先确认工作区干净，再同步自己的远端分支。
  ```bash
  git fetch origin
  git switch feat/xiongzhiwei-doctor-station
  git merge --ff-only origin/feat/xiongzhiwei-doctor-station
  ```

---

> **必读定稿文档（开工前核对）**：`docs/deliverables/00_SmartHIS系统流程与设计定稿方案.docx`（5 分钟全局定稿）、`docs/API_CONTRACT.md`（v1.1 含第 7 节跨模块联调约定）、`docs/REQUIREMENT_RESEARCH_GUIDE.md`（5 角色闭环与异常兜底手册）。

## 1 已完成事项与接口
- `POST /api/v1/doctor/duty-status` 支持在岗、暂停、离岗。`GET /api/v1/doctor/summary` 和 `GET /api/v1/doctor/queue` 返回今日汇总与已付挂号费的待诊队列。
- `POST /api/v1/doctor/registrations/{regId}/call` 叫号后进入 `IN_CONSULT`。`POST /api/v1/doctor/records` 保存或更新病历。`POST /api/v1/doctor/registrations/{regId}/finish` 完诊。
- `POST /api/v1/doctor/prescriptions` 已强制审方，阻断记录保留且不计费。`POST /api/v1/doctor/exam-orders` 调用 DAG 引擎，存储检查单、路线明细及耗时，生成待缴账单。
- **涉及数据表**　`sys_user.on_duty_status`、`registration`、`medical_record`、`prescription`、`prescription_item`、`exam_order`、`exam_schedule_plan`、`billing_record`。

## 2 待开发任务
- 现有队列只返回挂号对象。增加医生模块响应对象，批量关联患者姓名和 `allergyTags`。实现打卡、过敏红标、叫号、病历编辑和完诊。余号标注为今日开放排班余号。
- 完成处方与多项检查页签。正式开方遇 `422` 时用 `ApiError.data` 展示红色弹窗、原因和建议。`WARN` 已保存，提示复核，避免再次提交。
- 检查申请返回订单。用 `GET /api/v1/scheduling/exam-orders/{orderId}` 读取已存路线，结合订单显示传统耗时、推荐耗时和节省分钟数。

## 3 联调依赖
- **熊爽、龚宇瀚**　核对挂号费支付前后队列。处方和检查分别生成 `RX` 与 `EXAM` 待付账单，交收费窗口处理。
- **付罗清、李青原**　确认档案过敏标签、队列字段、审方明细和路线结构。只调用公共引擎，接口调整交组长协调。

## 4 允许修改范围
- **仅允许修改下列路径**
  - `backend/src/main/java/com/smarthis/module/doctor/**`
  - `frontend/src/pages/doctor/**`
- **禁止越界**　不得修改其他模块、`common/`、共享 API、`AGENTS.md`、`docs/schema.sql`、`docs/API_CONTRACT.md`、`backend/pom.xml` 或 `frontend/package.json`。公共变更与跨模块测试交李青原。

## 5 AI 开发提示词
```text
协助熊梽巍在 feat/xiongzhiwei-doctor-station 完成 SmartHIS 增量开发。
先完整阅读 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 3 节与本卡。
只改本卡列出的路径，沿用既有技术栈和 Result<T>，不重建已实现接口。
在医生模块补姓名与过敏标签，接通医生工作站。区分审方预检与正式提交，核对阻断无账单、预警不重提和四项检查的已存路线。
执行本卡两条验证命令，失败时定位修复并重跑，不得跳过测试。
```

## 6 验收标准与 6 天节点
- 未付挂号费或医生未在岗时叫号返回 `409`。付费且在岗后可接诊、更新病历和完诊。重复完诊返回 `409`。
- 在实训种子数据中，赵测试的过敏示例触发 `422` 且无处方费。另测放行和预警，分别核对每张处方仅一笔账单。四项检查只生成一张检查单，路线可回查，完诊后档案可见。
- **Day 1（12 月 27 日）**　确认现有代码、接口字段和交接人。
- **Day 2（12 月 28 日 22:00 前）**　完成队列、打卡、叫号与病历，核对付款前后可见性。
- **Day 3（12 月 29 日 22:00 前）**　交付正式审方弹窗、四项路线和完诊，附账单与历史证据。
- **Day 4–6（12 月 30 日至 1 月 2 日）**　30 日在独立 MySQL 演示库联调，31 日冻结功能、修复阻断问题，1 月 1–2 日完成三分钟彩排与交付。
- **彩排分工**　演示赵测试的过敏阻断、换用可通过的演示处方和四项检查，交接收费窗口。
- **提交前验证**　分别从仓库根目录执行 `cd backend && .\mvnw.cmd test` 和 `cd frontend && npm run build`。两项均通过后，在 PR 中附上结果及成功与异常场景的脱敏截图。
- **合并规则**　仅通过 PR 合入 `main`。业务提交与任务卡分开。若 PR 包含专属卡差异，交组长单独集成业务提交，保留本分支两份卡。

## 7 接口 v1.1 与异常兜底自检点（v2.1 增补）

- **打卡与缴费门禁**：医生非 `ON_DUTY` 不可叫号；未缴挂号费的记录不会进入 `GET /api/v1/doctor/queue`（强行叫号返 `409`）。
- **过敏标签 `null` 高亮**：队列接口返回 `allergyTags: null` 时，前端须高亮标注「未采集」，提醒医生当面核对并补录，严禁显示为「无过敏」（后端不因标签为空直接 `422` 阻断）。
- **预检与正式开方口径**：预检 `POST /api/v1/audit/prescription` 返回 `200` 且不落库；正式开方 `POST /api/v1/doctor/prescriptions` 命中 `BLOCK` 返回 `422`、保留 `AUDIT_BLOCKED` 记录、不生成账单，前端逐条展示 `error.auditHits`；`WARN` 直接放行无需二次提交。
