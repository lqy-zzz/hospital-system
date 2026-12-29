# SmartHIS 门诊骨架与核心引擎验收记录

[五角色全系统功能审查、回归步骤与 46 张截图](functional/README.md)

[云端团队访问与截图](cloud/README.md) · [v1.3 登录、注册、审核和找回密码](accounts/README.md) · [v1.2 验收与实测截图](o3/README.md)。下文为历史基线。

[PR #1](https://github.com/lqy-zzz/hospital-system/pull/1) 合并提交为 `21c2dc5`。合并前验证的 `86c61bd` 与合并提交的文件树一致。复测环境使用 Java 21、Node.js 24 和 H2 的 MySQL 兼容模式。独立 MySQL 实例和队友待完成的业务页面未纳入本轮验收。

## 1 后端自动化测试

从仓库根目录打开 PowerShell 7，执行 `cd backend && .\mvnw.cmd test`。本轮 28 项全部通过，失败、错误和跳过均为 0。

| 测试入口 | 通过数 | 主要断言 |
| --- | ---: | --- |
| [SchedulingTest](../../backend/src/test/java/com/smarthis/module/scheduling/SchedulingTest.java) | 9 | 检查依赖、环检测、最小间隔、队列覆盖、路线耗时 |
| [AuditTest](../../backend/src/test/java/com/smarthis/module/audit/AuditTest.java) | 7 | 过敏、配伍、重复、超量、拆行汇总、阻断优先及正常放行 |
| [ConcurrencyTest](../../backend/src/test/java/com/smarthis/ConcurrencyTest.java) | 3 | 50 线程抢最后 1 个号仅成功 1 次，20 线程扣 3 盒库存仅成功 3 次，20 线程发放同一处方仅成功 1 次 |
| [StockWriterTest](../../backend/src/test/java/com/smarthis/module/pharmacy/StockWriterTest.java) | 1 | 库存充足但版本冲突时返回 409 |
| [WorkflowTest](../../backend/src/test/java/com/smarthis/WorkflowTest.java) | 8 | 角色和本人权限、停用状态、退号、收费、接诊、处方阻断、检查申请、发药回滚与归档 |

## 2 前端构建与演示复现

在另一个位于仓库根目录的 PowerShell 7 终端执行 `cd frontend && npm ci && npm run build`。TypeScript 类型检查和 Vite 生产构建均通过，共转换 2297 个模块。

按照[启动指南](../QUICKSTART.md)运行服务，使用[种子数据](../seed_demo.sql)复现以下场景。截图中的端口为本地验收端口，实际访问地址以启动日志为准。

| 场景 | 操作及预期结果 | 实测截图 |
| --- | --- | --- |
| 服务健康 | 在 Swagger UI 执行 `GET /api/v1/health`，预期 HTTP 200，`data` 为 `UP` | [健康检查](api.png) |
| 智能检查调度 | 管理员登录并重置演示，四项检查输入顺序预计 157 分钟，推荐路线预计 117 分钟，节省 40 分钟 | [路线对比](scheduling.png) |
| 前置审方 | 在处方审方页选择“配伍禁忌”并预检，预期显示阻断和规则原因。正式开方被阻断时返回 422 | [配伍拦截](audit.png) |

## 3 全 9 页业务合体纯网页端到端验收（PR #7 ~ PR #11）

2026 年 12 月 28 日，基于集成分支 `integration/lqy-v22-pr7-10`（含付罗清、熊爽、熊梽巍、龚宇瀚、张扬全部 5 个模块前端页面）完成验证：

- **后端自动化测试**：`cd backend && .\mvnw.cmd test` **37 项全部通过**（`ConcurrencyTest` 3、`ConsultationTest` 2、`AuditTest` 7、`StockWriterTest` 1、`SchedulingTest` 9、`WorkflowTest` 15；0 失败 / 0 错误 / 0 跳过）。
- **前端生产构建**：`cd frontend && npm run build` 通过（TypeScript 检查零错误，转换 **2,299** 个模块）。
- **纯网页 5 角色全闭环实测（全新 H2 内存库 `http://localhost:5173`）**：
  1. `patient1` 挂号大厅挂张明远 1 号排班（排队号 `#19`）并模拟现金缴挂号费 `¥15.00`；
  2. `dr_zhang` 医生工作站确认在岗、见 `赵测试` 红色「过敏：青霉素」徽章、叫号并保存病历（上呼吸道感染）；开具阿莫西林胶囊触发 **HTTP 422 红色阻断弹窗**（保留 `AUDIT_BLOCKED` 且无账单）；
  3. 改开阿奇霉素片 1 盒放行（RX 账单 `¥22.80`），提交默认 4 项检查（EXAM 账单 `¥483.00`，按表单顺序 `124→117 min` 省 `7 min`；调度演示页序为 `157→117 min` 省 `40 min`），完诊（完诊 `1`）；
  4. `cashier1` 缴清 RX 与 EXAM 账单（今日实收 `¥520.80`）；`pharm1` 确认发药，阿奇霉素库存 `80→79` 盒，布洛芬 `3` 盒标红「低库存」；
  5. `patient1` 患者档案历史归档完整显示已诊毕挂号、病历、阻断处方、已发处方与已排程检查单；`admin` 运营看板实时显示 `1` 人次、`¥520.80`、`1` 次拦截、`7.0` 分钟平均省时、`1` 种低库存，7 日分类营收堆叠柱与拥堵图正常渲染。

![医生工作站 422 红色审方阻断弹窗实测](e2e-doctor-block.png)

![全 9 页闭环后管理员运营看板实测](e2e-dashboard-live.png)
