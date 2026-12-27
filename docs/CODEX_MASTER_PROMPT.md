# Codex 主控启动提示词 — SmartHIS 医院系统（直接复制粘贴运行）

> **使用方式**：在 Codex 中将工作目录设为 **`C:\Users\LQY\Documents\ChatGPT\医院系统`**，确保当前在 **`main`** 分支（或新开 `feat/lqy-core-engine` 分支），然后完整复制下方分隔线内的提示词发给 Codex 即可让它自主完成骨架搭建、核心算法与 TDD 绿灯闭环。

---

```text
你是本项目（医院系统 SmartHIS）的首席架构师兼全栈开发工程师。你的所有产出文件必须严格保存在当前工作目录 `C:\Users\LQY\Documents\ChatGPT\医院系统` 内。

### 第一步：必读权威规范
动手写任何代码之前，请先完整阅读根目录和 `docs/` 下的 4 份文件：
1. `AGENTS.md`（技术栈、目录结构、编码规范、并发与测试红线）
2. `docs/schema.sql`（13 张核心表的唯一权威字段定义）
3. `docs/seed_demo.sql`（早高峰答辩剧场演示数据）
4. `docs/API_CONTRACT.md`（统一响应体 Result<T>、错误码和全部 REST 接口）

### 第二步：严格按以下目标一次性完成骨架 + 核心创新引擎 + 自动化测试闭环
1. **后端 `/backend` 初始化（最新 Java 21 技术栈）**：
   - 使用 **Java 21 LTS**（启用 Virtual Threads）+ **Spring Boot 4.x 最新稳定版** + **MyBatis-Plus 3.5.18+（必须用 `mybatis-plus-spring-boot4-starter`）** + Spring Security 7 + JWT + SpringDoc OpenAPI 3 + JUnit 5。
   - **必须生成 Maven Wrapper**（`mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`），因为本机与队友未必有全局 Maven；确保在有 JDK 21 的机器上直接执行 `.\mvnw.cmd test` 即可运行。
   - 配置 `application.yml`（支持 MySQL 8.4/8.0 `dev` profile 与 H2 MySQL 兼容模式 `test` profile；确保 `test` profile 自动加载兼容后的建表与种子数据）。
   - 提供 `DataInitializer`，在应用启动时检查 6 个演示账号，统一使用 `BCryptPasswordEncoder` 确保演示密码为 `123456`（仅本地演示）。
   - 实现 `common/`：`Result<T>`, `BusinessException`, `GlobalExceptionHandler`, JWT 工具与 Spring Security RBAC 鉴权配置、OpenAPI 配置。

2. **重点打通组长李青原的核心模块（必须真算法、真规则、可压测）**：
   - **前置合理用药审方引擎 (`module/audit`)**：
     - 完整读取 `drug_audit_rule`、`patient_profile.allergy_tags`、`drug`；
     - 支持 4 类校验：`ALLERGY`（过敏红牌阻断）、`INTERACTION`（配伍禁忌红牌阻断）、`DUPLICATE`（同分类重复用药橙色预警）、`OVERDOSE`（超量橙色预警）；
     - 返回 `PASS`/`WARN`/`BLOCK`、规则命中明细列表与执行耗时 `elapsedMs`。
   - **多项检查 DAG 智能调度引擎 (`module/scheduling`)**：
     - 读取 `exam_item`、`exam_dependency` 与 `department`（楼层 `floor_no`、分区 `zone_index`、实时排队 `current_queue_count`、平均耗时 `avg_service_minutes`）；
     - 实现 **拓扑排序 + 贪心动态最短增量代价调度**（带环检测！若依赖图成环必须抛出明确业务异常）；
     - 步行耗时公式：跨楼层 `abs(f1 - f2) * 2 + abs(z1 - z2) * 0.5`（向上取整，分钟）；
     - 同时计算 `naiveOrder`（按输入顺序逐项排）和 `optimizedOrder`（最优合法顺序），精确输出 `naiveMinutes`、`optimizedMinutes`、`savedMinutes` 以及每一步推荐原因。
   - **其余模块骨架（供 5 位队友并行填空）**：
     - 按 `AGENTS.md` 目录与 `API_CONTRACT.md` 为 `auth`, `patient`, `resource`, `registration`, `doctor`, `billing`, `pharmacy`, `analytics` 创建完整的 `Entity`、`Mapper`、`Controller`、`Service` 接口与可编译可启动的基础实现（**挂号 `remain_quota` 与发药 `stock_qty` 必须先写好标准乐观锁 SQL/条件更新示例，防止队友写错并发逻辑**）。

3. **前端 `/frontend` 初始化（现代浅色临床风）**：
   - 使用 **React 19 + TypeScript 5 + Vite 6 + Tailwind CSS v4 + lucide-react + echarts**。
   - 搭建洁净浅色临床仪表盘外壳（Sidebar + Topbar + 角色动态菜单 + 统一 Axios 拦截器 + Token 管理）；
   - 实现登录页（带 5 角色一键填充演示账号按钮）、一个直观惊艳的 **「多项检查 DAG 智能调度与省时对比」可视化页面**（含时间轴与传统 vs 智能柱状对比）以及 **「处方前置合理用药审方预检」演示页**；其余队友模块预留清晰菜单和带任务提示的占位页面组件（注明对应分支与 `TASK_ASSIGNMENT.md`）。

4. **TDD 强制测试闭环（核心！不要跳过）**：
   - 至少编写并跑通以下 **JUnit 5** 测试（禁止 `@Disabled`）：
     1. 审方引擎：青霉素过敏阻断、华法林+阿司匹林配伍阻断、重复解热镇痛预警、超量预警、正常处方放行（≥ 5 条）；
     2. DAG 调度引擎：空腹抽血强制排在 B 超/CT 前、低排队心电图优先、环依赖异常拦截、`optimizedMinutes <= naiveMinutes` 证明（≥ 5 条）；
     3. 并发防超卖测试：`ExecutorService` + `CountDownLatch` 模拟 **50 线程并发抢最后 1 个号源** 和 **20 线程并发扣仅剩 3 盒的布洛芬**，严格断言成功数 == `1` 和成功扣减总数 == `3`（绝不超卖、绝不出现负数）。
   - 执行 `cd backend && .\mvnw.cmd test` 和 `cd frontend && npm run build`；若有任何报错，自行定位根因修复并重跑，直到 **100% 绿灯**。

### 第三步：产出汇报
完成后，输出简洁清晰的核验报告：
- 实际采用的 Spring Boot / MyBatis-Plus / Node / Vite 精确版本号；
- 新增目录树摘要；
- `mvnw test` 与 `npm run build` 的真实通过输出摘要；
- 5 位队友各自拉取分支后最快启动前后端的 3 行命令。
- **提醒**：不要自动执行 `git push` 或修改 `AGENTS.md` / `docs/schema.sql`，留给组长 Review 后统一推送。
```
