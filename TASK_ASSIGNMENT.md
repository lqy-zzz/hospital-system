# 专属任务卡 · 熊爽（`feat/xiongshuang-resource-reg`）

- **负责模块**　科室资源、医生排班、并发挂号、取号与退号
- **专用分支**　`feat/xiongshuang-resource-reg`
- **版本**　v2.1 · 基于 `main` 最新定稿方案与 `API_CONTRACT.md` v1.1，已完成事项为团队共享成果。
- **开工命令**　先确认工作区干净，再同步自己的远端分支。
  ```bash
  git fetch origin
  git switch feat/xiongshuang-resource-reg
  git merge --ff-only origin/feat/xiongshuang-resource-reg
  ```

---

> **必读定稿文档（开工前核对）**：`docs/deliverables/00_SmartHIS系统流程与设计定稿方案.docx`（5 分钟全局定稿）、`docs/API_CONTRACT.md`（v1.1 含第 7 节跨模块联调约定）、`docs/REQUIREMENT_RESEARCH_GUIDE.md`（5 角色闭环与异常兜底手册）。

## 1 已完成事项与接口
- `GET /api/v1/departments` 与 `POST /api/v1/departments` 已支持科室查询和维护。`GET /api/v1/schedules` 与 `POST /api/v1/schedules` 支持按日期、科室查询和创建排班。
- `POST /api/v1/registrations` 在事务内按 `version` 扣减余号，生成队列号和一笔 `REG` 待缴账单。50 人抢最后一个号的测试已通过。
- `POST /api/v1/registrations/{id}/cancel` 回补号源并处理已付退款。`GET /api/v1/registrations/my` 已支持患者本人查询。
- **涉及数据表**　`department`、`doctor_schedule`、`registration`、`billing_record`（插入挂号账单）。

## 2 待开发任务
- 完成挂号大厅的科室卡片、日期筛选、医生余号进度和管理员新增排班。余号不足或版本冲突时提示 `409` 并刷新排班，保留事务与乐观锁。
- 完成挂号回执、队列号、待缴提示、我的挂号和退号。仅患者调用 `/registrations/my`。收费员和管理员代挂时明确选择患者档案。

## 3 联调依赖
- **付罗清、李青原**　接收登录和刷新后的 `patientId`。代挂用档案检索结果，不使用账号 ID。
- **龚宇瀚、熊梽巍**　挂号后先在收费窗口核对账单。支付挂号费后，当日对应医生才能在待诊队列看到该单，未支付时不可叫号。

## 4 允许修改范围
- **仅允许修改下列路径**
  - `backend/src/main/java/com/smarthis/module/resource/**`
  - `backend/src/main/java/com/smarthis/module/registration/**`
  - `frontend/src/pages/registration/**`
- **禁止越界**　不得修改其他模块、`common/`、共享 API、`AGENTS.md`、`docs/schema.sql`、`docs/API_CONTRACT.md`、`backend/pom.xml` 或 `frontend/package.json`。公共变更与跨模块测试交李青原。

## 5 AI 开发提示词
```text
协助熊爽在 feat/xiongshuang-resource-reg 完成 SmartHIS 增量开发。
先完整阅读 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 2 节与本卡。
只改本卡列出的路径，沿用既有技术栈和 Result<T>，不重建已实现接口。
接通挂号大厅和退号流程，复用现有事务与 version 条件更新。验证付费前后医生队列差异、最后一个号及重复退号。
执行本卡两条验证命令，失败时定位修复并重跑，不得跳过测试。
```

## 6 验收标准与 6 天节点
- 用 1 号排班挂号，核对仅扣 1 个号且仅生成一笔 `UNPAID` 挂号费。支付前医生不可见，支付后 `dr_zhang` 可见。3 号排班属于 `dr_li`，并发抢最后 1 号只成功 1 次。
- 未付退号后旧单退出待缴清单，再支付返回 `409`。已付待诊退号后账单为 `REFUNDED`，重复退号不再回补。患者退他人挂号返回 `403`。
- **Day 1（12 月 27 日）**　确认现有代码、接口字段和交接人。
- **Day 2（12 月 28 日 22:00 前）**　接通档案选择、挂号回执和待缴提示，联调付款后入队。
- **Day 3（12 月 29 日 22:00 前）**　交付排班管理、我的挂号和退号，附抢号冲突与退款证据。
- **Day 4–6（12 月 30 日至 1 月 2 日）**　30 日在独立 MySQL 演示库联调，31 日冻结功能、修复阻断问题，1 月 1–2 日完成三分钟彩排与交付。
- **彩排分工**　用 1 号排班演示挂号并交接收费窗口，另用 3 号排班验证余号不足。
- **提交前验证**　分别从仓库根目录执行 `cd backend && .\mvnw.cmd test` 和 `cd frontend && npm run build`。两项均通过后，在 PR 中附上结果及成功与异常场景的脱敏截图。
- **合并规则**　仅通过 PR 合入 `main`。业务提交与任务卡分开。若 PR 包含专属卡差异，交组长单独集成业务提交，保留本分支两份卡。

## 7 接口 v1.1 与异常兜底自检点（v2.1 增补）

- **退号幂等与旧账单作废**：未付退号后原 `REG/UNPAID` 账单立即移出待缴列表且不可支付；已付退号后账单置 `REFUNDED`；连续重复退号绝不二次回补号源。
- **`409` 并发冲突处理**：`POST /api/v1/registrations` 返回 `409`（余号为 0 或乐观锁版本冲突）时，前端自动刷新排班余号供用户重选，严禁自动重放写请求。
- **患者挂号前置校验**：确保患者端仅使用 `auth/me.patientId` 挂号，且挂号后同步引导至待缴费页面（未付挂号不会进入医生队列）。
