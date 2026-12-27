# 专属任务卡 · 龚宇瀚（`feat/gongyuhan-billing-pharmacy`）

- **负责模块**：收费结算 + 药房发药乐观锁扣库存 + 检查排队模拟与**智能就诊路线图前端可视化**（项目 1 号创新王牌！）
- **专用分支**：`feat/gongyuhan-billing-pharmacy`（**严禁直接往 `main` 提交！**）
- **开工命令**：
  ```bash
  git checkout feat/gongyuhan-billing-pharmacy
  git pull origin main
  ```

---

## 1. 你需要完成的功能与接口（详见 `docs/API_CONTRACT.md`）
- **后端 API**：
  - `GET /api/v1/billing/pending`（待缴费清单：挂号/处方/检查）
  - `POST /api/v1/billing/{billId}/pay`（事务结算并联动更新业务单状态：`RX -> PAID` 进入药房队列，`EXAM -> SCHEDULED` 生效路线图）
  - `GET /api/v1/billing/records`（缴费历史与当日实收汇总）
  - `GET /api/v1/pharmacy/drugs`、`POST /api/v1/pharmacy/drugs`（药品目录、安全库存红色预警、补货）
  - `GET /api/v1/pharmacy/prescriptions/pending`（已缴费待发药处方列表）
  - `POST /api/v1/pharmacy/prescriptions/{rxId}/dispense`（**核心硬要求：事务 + `version` 乐观锁自动扣减 `drug.stock_qty`，库存不足返回 `409`！**）
  - `POST /api/v1/scheduling/simulate-queue`（一键调整各检查室实时排队人数，方便答辩现场实时演示“CT 突然排 25 人 → 路线自动重排”！）
- **前端页面**：
  - `frontend/src/pages/billing/`（收费结算窗口）
  - `frontend/src/pages/pharmacy/`（药房发药台 + 库存预警表）
  - `frontend/src/pages/scheduling/`（**答辩高光页**：直观展示“传统顺序耗时 vs DAG 智能调度耗时”柱状对比 + 每步楼层/步行/等待/医学约束原因的时间轴路线图 + 右侧“现场调排队人数实时重算”滑块！）
- **涉及数据表**：`billing_record`、`drug`、`prescription`、`prescription_item`、`exam_order`、`exam_schedule_plan`、`department.current_queue_count`。

## 2. 严格边界（防炸仓红线）
- **✅ 只允许修改以下路径**：
  - `backend/src/main/java/com/smarthis/module/billing/**`
  - `backend/src/main/java/com/smarthis/module/pharmacy/**`
  - `frontend/src/pages/billing/**`
  - `frontend/src/pages/pharmacy/**`
  - `frontend/src/pages/scheduling/**`
- **❌ 严禁修改**：`docs/schema.sql`、`AGENTS.md`、`backend/pom.xml`、`frontend/package.json`、`common/` 以及其他队友模块（如需要给 `scheduling` 后端增加队列模拟方法，请在群里 @组长 协调或仅调现有接口）。

## 3. 直接复制喂给任意 AI（豆包/DeepSeek/ChatGPT/Cursor/Codex）的提示词
```text
你正在协助我完成 Java 医院系统（SmartHIS）的【收费结算 + 药房发药 + 智能就诊路线可视化】模块。
请先阅读仓库根目录的 AGENTS.md、docs/schema.sql 和 docs/API_CONTRACT.md 第 4/5 节。
严格约束：
1. 技术栈为 Java 21 + Spring Boot 4 + MyBatis-Plus 3.5.18+（spring-boot4-starter）+ React 19 + TypeScript + Tailwind v4 + ECharts。
2. 只允许创建/修改 module/billing/**、module/pharmacy/** 以及 frontend/src/pages/billing/**、pages/pharmacy/**、pages/scheduling/**，严禁修改其他文件或自造表字段。
3. 药房发药扣减 drug.stock_qty 必须使用 @Transactional 和乐观锁条件更新（WHERE id=? AND stock_qty >= ? AND version=?），影响行数为 0 抛 409 并发/库存不足异常；低于 safety_stock 前端标橙/红预警。
4. pages/scheduling/ 页面必须做出惊艳的「传统排队耗时 vs 智能 DAG 调度耗时」对比图表、分步楼层路线时间轴（显示步行/等待/原因）以及可拖动调排队人数触发实时重排的演示滑块！
5. 完成后提醒我运行 .\mvnw.cmd test 和 npm run build 自检。
```

## 4. 验收标准与 6 天节点
- **Day 2 晚（12-28 22:00）**：收费与药房发药乐观锁扣库存接口跑通，发截图。
- **Day 3 晚（12-29 22:00）**：收费台 + 药房页 + **智能检查路线对比页** 跑通，群里发“省时对比”动态截图并提 PR。
- **Day 5（12-31）**：答辩彩排中负责现场拖动“CT 队列人数”展示智能重排效果。
