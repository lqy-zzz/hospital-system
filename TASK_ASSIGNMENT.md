# 专属任务卡 · 熊爽（`feat/xiongshuang-resource-reg`）

- **负责模块**　科室资源、医生排班、并发挂号、取号与退号
- **专用分支**　`feat/xiongshuang-resource-reg`
- **版本**　v2.2 · 2026 年 12 月 28 日核查。主干 `7b02d9c`，本分支 `22551bd`，接口契约 v1.1。
- **开工命令**　先确认工作区干净，再同步自己的远端分支。
  ```bash
  git fetch origin
  git switch feat/xiongshuang-resource-reg
  git merge --ff-only origin/feat/xiongshuang-resource-reg
  ```

---

> **必读定稿文档（开工前核对）**：`docs/deliverables/00_SmartHIS系统流程与设计定稿方案.docx`（5 分钟全局定稿）、`docs/API_CONTRACT.md`（v1.1 含第 7 节跨模块联调约定）、`docs/REQUIREMENT_RESEARCH_GUIDE.md`（5 角色闭环与异常兜底手册）。

## 1 已完成事项与接口
- **主干共享**　`GET /api/v1/departments` 和 `POST /api/v1/departments` 支持科室查询与维护。`GET /api/v1/schedules` 和 `POST /api/v1/schedules` 支持按日期、科室查询和新增排班。
- `POST /api/v1/registrations` 在事务内按 `version` 扣减余号，生成队列号和一笔 `REG` 待缴账单。50 人抢最后一个号的测试已通过。
- `POST /api/v1/registrations/{id}/cancel` 已回补号源并处理已付退款。`GET /api/v1/registrations/my` 支持本人查询。本分支挂号大厅仍为占位。
- **涉及数据表**　`department`、`doctor_schedule`、`registration`、`billing_record`（插入挂号账单）。

## 2 待开发任务
- **P0 挂号大厅**　展示科室、日期、医生排班及余号进度。患者本人用已绑定的 `patientId`，收费员或管理员代挂必须先检索选档。
- **P0 回执与退号**　展示队列号、金额和待缴指引。接通“我的挂号”与退号，仅患者调用 `/registrations/my`。操作后重查排班与挂号状态。
- **P1 排班管理**　管理员可新增排班，校验医生与科室匹配。保留事务和 `version` 乐观锁，余号冲突时刷新供重选。

## 3 联调依赖
- **付罗清、李青原**　登录与刷新均已有 `patientId`。赵测试用档案 1，不传账号 6。无绑定时停止挂号并提示核对。
- **龚宇瀚、熊梽巍**　用当日 1 号排班交接 `regId`、`scheduleId`、队列号与 15.00 元金额。龚宇瀚按挂号匹配账单，熊梽巍比对支付前后的同一条队列记录。

## 4 允许修改范围
- **仅允许修改下列路径**
  - `backend/src/main/java/com/smarthis/module/resource/**`
  - `backend/src/main/java/com/smarthis/module/registration/**`
  - `frontend/src/pages/registration/**`
- **禁止越界**　不得修改其他模块、`common/`、共享 API、`AGENTS.md`、`docs/schema.sql`、`docs/API_CONTRACT.md`、`backend/pom.xml` 或 `frontend/package.json`。公共变更与跨模块测试交李青原。

## 5 AI 开发提示词
```text
协助熊爽在 feat/xiongshuang-resource-reg 完成 SmartHIS 增量开发。
先完整阅读 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 2 节、第 7 节和本卡。
只改本卡列出的路径，沿用既有技术栈和 Result<T>，不重建已实现接口。
利用现有患者身份、排班和挂号接口完成本人挂号、代挂、回执、退号和排班管理。保留事务与 version，验证支付入队、重复退号和 409 刷新。
执行本卡两条验证命令，失败时定位修复并重跑，不得跳过测试。
```

## 6 验收标准与 6 天节点
- 1 号排班仅扣 1 号，生成一笔 `REG/UNPAID`。未付不可叫号，付款后仅 `dr_zhang` 可见。3 号排班属 `dr_li`，50 人抢最后 1 号恰好成功 1 次，余号为 0。
- 未付退号后旧单退出待缴清单，再支付返回 `409`。已付待诊退号后账单为 `REFUNDED`，重复退号不再回补。患者退他人挂号返回 `403`。
- **Day 1（12 月 27 日）**　核对现有接口、模块归属和交接人。
- **Day 2（12 月 28 日 22:00 前）**　提交大厅初版 PR，完成选档、挂号回执及付款入队联调。
- **Day 3（12 月 29 日 22:00 前）**　交付排班管理、我的挂号和退号，附抢号冲突与退款证据。
- **Day 4–6（12 月 30 日至 1 月 2 日）**　30 日在独立 MySQL 演示库做五角色网页联调和两轮核账。31 日冻结功能、清理 P0/P1。1 月 1–2 日三分钟彩排与交付。
- **彩排分工**　用 1 号排班演示挂号并交接收费窗口，另用 3 号排班验证余号不足。
- **提交前验证**　分别从仓库根目录执行 `cd backend && .\mvnw.cmd test` 和 `cd frontend && npm run build`。失败须修复重跑，不得跳过测试。两项均通过后，在 PR 中附上结果及成功与异常场景的脱敏截图。
- **合并规则**　只通过 PR 合入 `main`。业务提交与任务卡分开。若分支差异含专属卡，由组长从最新主干单独集成业务改动，保留本人分支两份卡。

## 7 接口 v1.1 与异常兜底自检点（v2.2 修订）

- **退号幂等**　未付退号后旧单从待缴移除，重付返回 `409`。已付待诊退号后核对 `REFUNDED` 及实收扣除。重复退号不二次回补。
- **冲突刷新**　号源为零或版本冲突返回 `409`，重查最新排班，禁止自动重放挂号或退号请求。
- **付费门槛**　回执引导至收费结算，未付不入队。支付后挂号仍为 `WAITING`，由当日对应医生在岗叫号后转为 `IN_CONSULT`。
