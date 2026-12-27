# SmartHIS 门诊骨架与核心引擎验收记录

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
