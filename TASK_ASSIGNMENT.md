# 专属任务卡 · 张扬（`feat/zhangyang-analytics-demo`）

- **负责模块**　运营决策看板、拥堵预测、早高峰演示重置与全流程走查
- **专用分支**　`feat/zhangyang-analytics-demo`
- **版本**　v2.1 · 基于 `main` 最新定稿方案与 `API_CONTRACT.md` v1.1，已完成事项为团队共享成果。
- **开工命令**　先确认工作区干净，再同步自己的远端分支。
  ```bash
  git fetch origin
  git switch feat/zhangyang-analytics-demo
  git merge --ff-only origin/feat/zhangyang-analytics-demo
  ```

---

> **必读定稿文档（开工前核对）**：`docs/deliverables/00_SmartHIS系统流程与设计定稿方案.docx`（5 分钟全局定稿）、`docs/API_CONTRACT.md`（v1.1 含第 7 节跨模块联调约定）、`docs/REQUIREMENT_RESEARCH_GUIDE.md`（5 角色闭环与异常兜底手册）。

## 1 范围说明
- 一期聚焦门诊运营、演示数据及全流程验收。审方与调度核心由李青原维护，张扬只读取已约定的数据。

## 2 已完成事项与接口
- `GET /api/v1/analytics/overview` 已聚合当日挂号量、实收、正式审方阻断数、平均省时和低库存数。`GET /api/v1/analytics/dept-congestion` 按当前排队时长计算负荷和等级。
- `GET /api/v1/analytics/daily-revenue` 已按日期和业务类型汇总近七日实收。当前负荷分级尚不能反映未来两小时的走势。
- `POST /api/v1/demo/reset-rush-hour` 仅限管理员，恢复科室队列、3 号排班余量和布洛芬库存。保留业务记录，不恢复过敏标签或排班日期。

## 3 待开发任务
- 完成五张指标卡、科室拥堵热力图、分时排队趋势和七日分项营收图。按日期和 `REG / RX / EXAM` 补零，医生不请求管理员专属营收趋势。补充正式预警数与累计省时。
- 基于真实数据展示未来两小时预测，注明时间窗、方法和假设。样本不足时明确提示，不把当前负荷标为预测。新增字段或数据来源先交组长评审。
- 重置前二次确认并说明保留项，完成后刷新看板。准备三分钟走查脚本、脱敏截图与备播视频。二期扩展仅写说明，不实现住院、硬件或真实医保功能。

## 4 联调依赖
- **龚宇瀚、熊梽巍、李青原**　以正式处方核对阻断和预警，独立预检不计入。确认检查统计是否包含待付单，核对实收、低库存及写入后的队列。
- **付罗清、熊爽**　彩排前确认演示过敏标签和当日排班。需恢复演示标签时由付罗清与组长确定限演示环境的方案，不覆盖真实档案。

## 5 允许修改范围
- **仅允许修改下列路径**
  - `backend/src/main/java/com/smarthis/module/analytics/**`
  - `frontend/src/pages/analytics/**`
- **禁止越界**　不得修改其他模块、`common/`、共享 API、`AGENTS.md`、`docs/schema.sql`、`docs/API_CONTRACT.md`、`backend/pom.xml` 或 `frontend/package.json`。公共变更与跨模块测试交李青原。

## 6 AI 开发提示词
```text
协助张扬在 feat/zhangyang-analytics-demo 完成 SmartHIS 增量开发。
先完整阅读 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 6 节与本卡。
只改本卡列出的路径，沿用既有技术栈和 Result<T>，不重建已实现接口。
接入真实聚合接口，完成看板、分时趋势、预测与管理员重置。禁止硬编码指标，区分正式处方与预检，核验连续两轮演示的增量。
执行本卡两条验证命令，失败时定位修复并重跑，不得跳过测试。
```

## 7 验收标准与 6 天节点
- 新增一笔实收和一次正式阻断，指标按差额变化。独立预检不增加阻断数。医生看不到管理员收入趋势和重置按钮，非管理员调用重置返回 `403`。
- 连续重置两次后 CT、B 超、心电图分别排 18、12、1 人，3 号排班余 1 号，布洛芬余 3 盒，历史账单保留。连续走查两轮，逐笔比对增量并记录耗时。
- **Day 1（12 月 27 日）**　确认现有代码、接口字段和交接人。
- **Day 2（12 月 28 日 22:00 前）**　交付五项指标与实时拥堵，确认统计口径和角色权限。
- **Day 3（12 月 29 日 22:00 前）**　交付趋势、预测、重置与三分钟走查初稿，附前后差额。
- **Day 4–6（12 月 30 日至 1 月 2 日）**　30 日在独立 MySQL 演示库联调，31 日冻结功能、修复阻断问题，1 月 1–2 日完成三分钟彩排与交付。
- **彩排分工**　主持三分钟走查，记录每轮开始值、期末值和差额，整理备播材料。
- **提交前验证**　分别从仓库根目录执行 `cd backend && .\mvnw.cmd test` 和 `cd frontend && npm run build`。两项均通过后，在 PR 中附上结果及成功与异常场景的脱敏截图。
- **合并规则**　仅通过 PR 合入 `main`。业务提交与任务卡分开。若 PR 包含专属卡差异，交组长单独集成业务提交，保留本分支两份卡。

## 8 接口 v1.1 与异常兜底自检点（v2.1 增补）

- **营收与统计口径**：`revenue` 按 `paid_at` 统计当日 `PAID` 实收并严格排除 `REFUNDED`，与收费窗口 `todayTotal` 一致；`registrations` 含当日未取消待缴挂号；`blocked` 按正式处方计一次（独立预检不计入）。
- **权限隔离与预测诚实性**：`DOCTOR` 角色严禁请求管理员专属 `GET /api/v1/analytics/daily-revenue`；7 日营收图按 `REG/RX/EXAM` 缺项补零；样本不足时明确提示「—」，绝不把当前负荷冒充未来两小时预测。
- **早高峰重置与彩排剧本**：管理员执行 `POST /api/v1/demo/reset-rush-hour` 前二次确认并明确保留业务记录（不重设过敏标签与排班日期）；结合 `DEMO_PLAYBOOK.md` 完善 3 分钟答辩彩排剧本与备播录屏。
