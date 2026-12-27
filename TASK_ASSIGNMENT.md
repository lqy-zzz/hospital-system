# 专属任务卡 · 龚宇瀚（`feat/gongyuhan-billing-pharmacy`）

- **负责模块**　收费结算、药房发药与库存管理、智能调度页面和队列联动
- **专用分支**　`feat/gongyuhan-billing-pharmacy`
- **版本**　v2.1 · 基于 `main` 最新定稿方案与 `API_CONTRACT.md` v1.1，已完成事项为团队共享成果。
- **开工命令**　先确认工作区干净，再同步自己的远端分支。
  ```bash
  git fetch origin
  git switch feat/gongyuhan-billing-pharmacy
  git merge --ff-only origin/feat/gongyuhan-billing-pharmacy
  ```

---

> **必读定稿文档（开工前核对）**：`docs/deliverables/00_SmartHIS系统流程与设计定稿方案.docx`（5 分钟全局定稿）、`docs/API_CONTRACT.md`（v1.1 含第 7 节跨模块联调约定）、`docs/REQUIREMENT_RESEARCH_GUIDE.md`（5 角色闭环与异常兜底手册）。

## 1 已完成事项与接口
- `GET /api/v1/billing/pending` 查询待缴。`POST /api/v1/billing/{billId}/pay` 在事务中更新关联业务单。`GET /api/v1/billing/records` 返回缴费历史与今日实收。
- `GET /api/v1/pharmacy/drugs` 与 `POST /api/v1/pharmacy/drugs` 支持库存预警、药品新增和补货。`GET /api/v1/pharmacy/prescriptions/pending` 已返回待发明细。
- `POST /api/v1/pharmacy/prescriptions/{rxId}/dispense` 按 `version` 扣库存，整方失败回滚。并发扣库存和同单发药已有测试。
- 调度页已有 ECharts 柱状对比、分步路线、数字输入和手动重算。`POST /api/v1/scheduling/simulate-queue` 已可写入队列，页面当前只做单次试算。
- **涉及数据表**　`billing_record`、`drug`、`prescription`、`prescription_item`、`exam_order`、`exam_schedule_plan`、`department.current_queue_count`。

## 2 待开发任务
- 先完成挂号费支付，再接处方费、检查费和收款记录。患者仅见本人待缴，收费员及管理员可查实收。完成药房复核、发药、补货及安全库存预警。
- 在调度页增加滑块和自动重算，防止过期响应覆盖新值。拖动仅传 `queueOverrides` 预览，管理员、医生、收费员可明确确认后写入。写入后刷新目录与看板，不改写已保存的检查单。

## 3 联调依赖
- **熊爽、熊梽巍**　支付挂号费后核对医生入队。接收正式处方和检查单，确认支付后处方为 `PAID`、检查为 `SCHEDULED`。
- **李青原、张扬**　组长维护调度后端。与张扬分别核对试算、实际队列、当日实收和低库存变化。

## 4 允许修改范围
- **仅允许修改下列路径**
  - `backend/src/main/java/com/smarthis/module/billing/**`
  - `backend/src/main/java/com/smarthis/module/pharmacy/**`
  - `frontend/src/pages/billing/**`
  - `frontend/src/pages/pharmacy/**`
  - `frontend/src/pages/scheduling/**`
- **禁止越界**　不得修改其他模块、`common/`、共享 API、`AGENTS.md`、`docs/schema.sql`、`docs/API_CONTRACT.md`、`backend/pom.xml` 或 `frontend/package.json`。公共变更与跨模块测试交李青原。

## 5 AI 开发提示词
```text
协助龚宇瀚在 feat/gongyuhan-billing-pharmacy 完成 SmartHIS 增量开发。
先完整阅读 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 4 节与本卡。
只改本卡列出的路径，沿用既有技术栈和 Result<T>，不重建已实现接口。
先完成挂号费支付，再接药房发药与调度滑块。保留乐观锁和整方回滚，区分本次试算与授权写入，验证同单只发一次。
执行本卡两条验证命令，失败时定位修复并重跑，不得跳过测试。
```

## 6 验收标准与 6 天节点
- 重复支付或重复发药返回 `409`。任一药品不足时整方库存与发药状态回滚。20 人抢 3 盒只成功 3 次，同一张已付处方并发发药只成功 1 次。库存不高于安全线即提示。
- 按胸部 CT、腹部 B 超、空腹采血、心电图输入，固定采血 6 人、B 超 12 人、心电图 1 人。CT 排 18 人时耗时由 157 降至 117 分钟。将 CT 从 10 人调至 25 人，验证 CT 与 B 超顺序互换，预览不写库。
- **Day 1（12 月 27 日）**　确认现有代码、接口字段和交接人。
- **Day 2（12 月 28 日 22:00 前）**　交付挂号费支付，配合验证医生入队。
- **Day 3（12 月 29 日 22:00 前）**　交付二次收费、药房与滑块，附库存回滚和调度对比证据。
- **Day 4–6（12 月 30 日至 1 月 2 日）**　30 日在独立 MySQL 演示库联调，31 日冻结功能、修复阻断问题，1 月 1–2 日完成三分钟彩排与交付。
- **彩排分工**　分两次展示挂号费与处方、检查费结算，再发药并拖动 CT 滑块展示重排。
- **提交前验证**　分别从仓库根目录执行 `cd backend && .\mvnw.cmd test` 和 `cd frontend && npm run build`。两项均通过后，在 PR 中附上结果及成功与异常场景的脱敏截图。
- **合并规则**　仅通过 PR 合入 `main`。业务提交与任务卡分开。若 PR 包含专属卡差异，交组长单独集成业务提交，保留本分支两份卡。

## 7 接口 v1.1 与异常兜底自检点（v2.1 增补）

- **整方原子回滚与保账单**：发药 `POST /api/v1/pharmacy/prescriptions/{rxId}/dispense` 若任一明细库存不足或版本冲突，必须整张处方回滚至 `PAID`、先前已扣明细库存完整恢复、保留已付账单并返回 `409`；`AUDIT_BLOCKED` 处方绝不出现在待发药队列。
- **试算 vs 排队模拟区分**：检查调度页滑块默认调用 `POST /api/v1/scheduling/optimize` 传入 `queueOverrides`（仅内存试算不写库）；仅授权角色（`ADMIN/DOCTOR/CASHIER`）显式确认后才调用 `POST /api/v1/scheduling/simulate-queue` 写入数据库，且不改写历史已保存的 `SavedStep[]` 路线。
- **对账与状态流转**：收费完成（模拟支付）后确保挂号入队、处方置 `PAID`、检查置 `SCHEDULED`，与 `billing/records.todayTotal` 精确对账。
