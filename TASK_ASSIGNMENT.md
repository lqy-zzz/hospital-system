# 专属任务卡 · 龚宇瀚（`feat/gongyuhan-billing-pharmacy`）

- **负责模块**　收费结算、药房发药与库存管理、智能调度页面和队列联动
- **专用分支**　`feat/gongyuhan-billing-pharmacy`
- **版本**　v2.2 · 2026 年 12 月 28 日核查。主干 `7b02d9c`，本分支 `b583e88`，接口契约 v1.1。
- **开工命令**　先确认工作区干净，再同步自己的远端分支。
  ```bash
  git fetch origin
  git switch feat/gongyuhan-billing-pharmacy
  git merge --ff-only origin/feat/gongyuhan-billing-pharmacy
  ```

---

> **必读定稿文档（开工前核对）**：`docs/deliverables/00_SmartHIS系统流程与设计定稿方案.docx`（5 分钟全局定稿）、`docs/API_CONTRACT.md`（v1.1 含第 7 节跨模块联调约定）、`docs/REQUIREMENT_RESEARCH_GUIDE.md`（5 角色闭环与异常兜底手册）。

## 1 已完成事项与接口
- **主干共享**　`GET /api/v1/billing/pending` 查待缴。`POST /api/v1/billing/{billId}/pay` 在事务中同步业务单。`GET /api/v1/billing/records` 返回缴费记录与今日实收。
- `GET /api/v1/pharmacy/drugs` 与 `POST /api/v1/pharmacy/drugs` 支持库存预警、药品新增和补货。`GET /api/v1/pharmacy/prescriptions/pending` 已返回待发明细。
- `POST /api/v1/pharmacy/prescriptions/{rxId}/dispense` 按 `version` 扣库存，整方失败回滚。并发扣库存和同单发药已有测试。
- 调度已有数字输入、手动试算、ECharts 对比和路线。`POST /api/v1/scheduling/simulate-queue` 已可写库。
- **本分支进度**　仅新增开工记录。收费和药房仍为占位，滑块、自动重算与确认写入待开发。
- **涉及数据表**　`billing_record`、`drug`、`prescription`、`prescription_item`、`exam_order`、`exam_schedule_plan`、`department.current_queue_count`。

## 2 待开发任务
- **第一批 · P0 收费**　先按 `regId` 匹配待缴记录，以 `billId` 模拟支付挂号费，刷新并核对入队。再接 RX、EXAM 及收款记录。患者只看本人，收费员和管理员可核对实收。
- **第二批 · P0 药房**　按 `rxId` 复核已付处方及明细，防止重复发药。冲突时刷新，禁止自动重试。补上药品新增、补货及安全库存提示。
- **第三批 · P1 调度**　滑块自动试算，只接受最新响应。授权用户确认后写入，重查目录与看板。三批独立提交业务改动，先交收费。

## 3 联调依赖
- **熊爽、熊梽巍、付罗清**　按挂号核对 1 号排班 15 元支付前后入队情况。接收处方和检查单 ID，核对支付、发药和患者历史。退号后旧单不可支付。
- **李青原、张扬**　调度后端由组长维护。与张扬核对正式队列、实收及低库存。试算不写库，不计累计省时。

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
先完整阅读 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 4 节、第 7 节和本卡。
只改本卡列出的路径，沿用既有技术栈和 Result<T>，不重建已实现接口。
先收挂号费并核对入队，再接 RX、EXAM、发药及补货，最后做滑块。保留版本锁与整方回滚，复测重复操作、试算和授权写入。
执行本卡两条验证命令，失败时定位修复并重跑，不得跳过测试。
```

## 6 验收标准与 6 天节点
- 重复支付、发药返回 `409`。20 人抢 3 盒仅成功 3 次，20 人并发发同一张处方仅成功 1 次。库存等于或低于安全线即预警，补货后刷新。
- 按胸部 CT、腹部 B 超、空腹采血、心电图输入，固定采血 6 人、B 超 12 人、心电图 1 人。CT 排 18 人时耗时由 157 降至 117 分钟。将 CT 从 10 人调至 25 人，验证 CT 与 B 超顺序互换，预览不写库。
- **Day 1（12 月 27 日）**　核对现有接口、模块归属和交接人。
- **Day 2（12 月 28 日 22:00 前）**　先提交挂号费支付 PR，附付款前后同一挂号的队列对照。
- **Day 3（12 月 29 日 22:00 前）**　交付二次收费、药房与滑块，附库存回滚和调度对比证据。
- **Day 4–6（12 月 30 日至 1 月 2 日）**　30 日在独立 MySQL 演示库做五角色网页联调和两轮核账。31 日冻结功能、清理 P0/P1。1 月 1–2 日三分钟彩排与交付。
- **彩排分工**　分两次展示挂号费与处方、检查费结算，再发药并拖动 CT 滑块展示重排。
- **提交前验证**　分别从仓库根目录执行 `cd backend && .\mvnw.cmd test` 和 `cd frontend && npm run build`。失败须修复重跑，不得跳过测试。两项均通过后，在 PR 中附上结果及成功与异常场景的脱敏截图。
- **合并规则**　只通过 PR 合入 `main`。业务提交与任务卡分开。若分支差异含专属卡，由组长从最新主干单独集成业务改动，保留本人分支两份卡。

## 7 接口 v1.1 与异常兜底自检点（v2.2 修订）

- **整方回滚**　`POST /api/v1/pharmacy/prescriptions/{rxId}/dispense` 遇到任一药品库存不足或版本冲突返回 `409`，全部库存及版本不变，处方和已付账单保持 `PAID`。`AUDIT_BLOCKED` 不进入待发药队列。
- **试算与写入**　`POST /api/v1/scheduling/optimize` 传入 `examCodes` 与 `queueOverrides` 预览。仅 `ADMIN/DOCTOR/CASHIER` 明确确认后调用 `/scheduling/simulate-queue`。历史 `SavedStep[]` 不变。
- **对账**　付款后挂号入队、处方 `PAID`、检查 `SCHEDULED`。发药后为 `DISPENSED`。标准演示实收增加 15.00 + 22.80 + 483.00 = 520.80 元，`todayTotal` 与看板一致，排除退款。
