# 专属任务卡 · 李青原（`feat/lqy-core-engine`）

- **角色**：组长 / 首席架构师 / 代码审查与联调总控
- **分支**：`feat/lqy-core-engine`
- **拉取命令**：`git checkout feat/lqy-core-engine`

---

## 1. 核心职责
1. **契约与骨架维护**：维护 `AGENTS.md`、`docs/schema.sql`、`docs/API_CONTRACT.md`、后端 `common/` 及 Maven Wrapper，确保所有人一键 `./mvnw test` 和 `npm run build` 跑通。
2. **创新点 ① · 多项检查 DAG 智能调度引擎** (`module/scheduling`)：
   - 基于 `exam_item`、`exam_dependency`、`department` 实现拓扑排序 + 环检测 + 动态最短增量代价调度；
   - 输出 `naiveOrder` vs `optimizedOrder` 及 `savedMinutes` 省时对比与逐步推荐原因。
3. **创新点 ② · 前置合理用药审方规则引擎** (`module/audit`)：
   - 支持 `ALLERGY`（过敏红牌阻断）、`INTERACTION`（配伍禁忌红牌阻断）、`DUPLICATE`（重复用药预警）、`OVERDOSE`（超量预警），返回毫秒级审方耗时与结构化规则明细。
4. **TDD 与 PR 审查**：编写审方、DAG 调度、50 并发抢号/20 并发扣库存 JUnit 5 测试；每日 Review 队友 PR 并亲手解决至少 1 次真实 Git 分支冲突。

## 2. 允许修改文件清单
- `AGENTS.md`, `README.md`, `docs/*`
- `backend/pom.xml`, `backend/mvnw*`, `backend/.mvn/**`
- `backend/src/main/java/com/smarthis/common/**`
- `backend/src/main/java/com/smarthis/module/audit/**`
- `backend/src/main/java/com/smarthis/module/scheduling/**`
- `backend/src/test/**`
- `frontend/package.json`, `frontend/src/api/**`, `frontend/src/layouts/**`

## 3. 6 天关键节点
- **Day 1（12-27）**：用 `docs/CODEX_MASTER_PROMPT.md` 跑出前后端空骨架 + 核心引擎 + JUnit 绿灯并合并至 `main`；邀请 5 位队友进仓。
- **Day 2–3（12-28~29）**：每晚 22:00 审查并合并 5 位队友 PR，及时疏通跨模块接口卡点。
- **Day 4（12-30）**：跑通端到端并发压测与答辩剧场流程。
- **Day 5–6（12-31~01-02）**：冻结功能、修 P0/P1 Bug、彩排 3 分钟现场演示。
