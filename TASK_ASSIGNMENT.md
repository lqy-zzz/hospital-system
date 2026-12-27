# 专属任务卡 · 张扬（`feat/zhangyang-analytics-demo`）

- **负责模块**：运营决策可视化看板（ECharts）+ 科室拥堵预测 + **一键重置“早高峰答辩剧场”** + 端到端演示验收
- **专用分支**：`feat/zhangyang-analytics-demo`（**严禁直接往 `main` 提交！**）
- **开工命令**：
  ```bash
  git checkout feat/zhangyang-analytics-demo
  git pull origin main
  ```

---

## 1. 范围说明（先读这一段）
感谢你在讨论中提出了很多有远见的想法（审方、看板、物联网、区块链、医保等）。因为本次实训只有 **6 天**，组长已做精准收口：**一期坚决砍掉住院/后勤/转诊/物联网/区块链/医保，只留最有含金量的两个落地模块**：① **运营决策看板与拥堵预测**（由你主导打磨到全场最惊艳！）；② 前置审方已交由组长做成真规则引擎。你的大方向愿景会在答辩 PPT 的“二期扩展架构图”中完整体现。

## 2. 你需要完成的功能与接口（详见 `docs/API_CONTRACT.md`）
- **后端 API**：
  - `GET /api/v1/analytics/overview`（今日挂号量、今日实收、审方阻断/预警次数、智能调度累计/平均省时分钟数、低库存药品预警数）
  - `GET /api/v1/analytics/dept-congestion`（各科室实时排队人数、平均耗时、负荷率与拥堵等级 `LOW / MEDIUM / HIGH`，以及简单移动平均/峰谷系数拥堵预测）
  - `GET /api/v1/analytics/daily-revenue`（近 7 日按 `REG / RX / EXAM` 分类的营收趋势数据）
  - `POST /api/v1/demo/reset-rush-hour`（管理员权限：一键恢复早高峰演示场景——CT 室排 18 人、B 超 12 人、心电图 1 人、赵测试青霉素过敏、3 号排班余 1 号、布洛芬仅剩 3 盒）
- **前端页面**：
  - `frontend/src/pages/analytics/`（运营决策大屏，洁净浅色临床风）：
    - 顶部 5 张 KPI 指标卡（含“平均省时 XX 分钟”“成功拦截危险处方 X 次”高亮卡）；
    - ECharts 图表 1：各科室实时拥堵与未来 2 小时预测柱状/热力图；
    - ECharts 图表 2：近 7 日门诊/处方/检查营收堆叠趋势图；
    - 右上角安全按钮：`一键重置早高峰演示场景`（带二次确认弹窗）。
- **额外核心交付（加分极大）**：在 `frontend/src/pages/analytics/` 或 PR 附带 **3 分钟答辩演示剧本** + **二期扩展口说明（住院/物联网/医保预留接口设计）**，并负责 Day 5 端到端走查。

## 3. 严格边界（防炸仓红线）
- **✅ 只允许修改以下路径**：
  - `backend/src/main/java/com/smarthis/module/analytics/**`
  - `frontend/src/pages/analytics/**`
- **❌ 严禁修改**：`docs/schema.sql`、`AGENTS.md`、`backend/pom.xml`、`frontend/package.json`、`common/` 以及其他队友模块目录。

## 4. 直接复制喂给任意 AI（豆包/DeepSeek/ChatGPT/Cursor/Codex）的提示词
```text
你正在协助我完成 Java 医院系统（SmartHIS）的【运营决策看板与早高峰演示控制台】模块。
请先阅读仓库根目录的 AGENTS.md、docs/schema.sql、docs/seed_demo.sql 和 docs/API_CONTRACT.md 第 6 节。
严格约束：
1. 技术栈为 Java 21 + Spring Boot 4 + MyBatis-Plus 3.5.18+（spring-boot4-starter）+ React 19 + TypeScript + Tailwind v4 + ECharts。
2. 只允许创建/修改 backend/src/main/java/com/smarthis/module/analytics/** 和 frontend/src/pages/analytics/**，严禁修改其他文件或自造表字段。
3. 请采用洁净浅色临床风设计（#F8FAFC 背景、纯白卡片、#0284C7 医疗蓝、橙/红拥堵警示），不要使用花哨暗黑霓虹风。
4. 禁止硬编码假静态数字：overview、dept-congestion、daily-revenue 必须真实查询数据库聚合（若历史日期数据少，可在 reset-rush-hour 里合理生成近 7 日脱敏演示账单）。
5. 完成后提醒我运行 .\mvnw.cmd test 和 npm run build 自检。
```

## 5. 验收标准与 6 天节点
- **Day 2 晚（12-28 22:00）**：3 个统计聚合接口 + `reset-rush-hour` 接口跑通，发截图。
- **Day 3 晚（12-29 22:00）**：ECharts 运营看板页面完成，群里发大屏截图并提 PR。
- **Day 5–6（12-31~01-02）**：输出 3 分钟端到端答辩走查清单，确认从挂号到看板数据实时变化无死角。
