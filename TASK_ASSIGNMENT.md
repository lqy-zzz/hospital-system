# 专属任务卡 · 熊梽巍（`feat/xiongzhiwei-doctor-station`）

- **负责模块**：医生打卡与余号状态、待诊队列叫号、电子病历、开具电子处方（联动审方引擎）与检查申请单（联动 DAG 智能调度）
- **专用分支**：`feat/xiongzhiwei-doctor-station`（**严禁直接往 `main` 提交！**）
- **开工命令**：
  ```bash
  git checkout feat/xiongzhiwei-doctor-station
  git pull origin main
  ```

---

## 1. 你需要完成的功能与接口（详见 `docs/API_CONTRACT.md`）
- **后端 API**：
  - `POST /api/v1/doctor/duty-status`（医生 `ON_DUTY / PAUSED / OFF_DUTY` 打卡）
  - `GET /api/v1/doctor/summary`（今日已接诊、待诊人数、当前排班剩余号源）
  - `GET /api/v1/doctor/queue`（我的待接诊队列，显式带上患者 `allergyTags` 红标）
  - `POST /api/v1/doctor/registrations/{regId}/call`（叫号 -> `IN_CONSULT`）
  - `POST /api/v1/doctor/records`（保存/更新电子病历）
  - `POST /api/v1/doctor/prescriptions`（**开处方前必须调用组长的 `audit` 前置审方服务！命中 `BLOCK` 阻断返回 `422` 及明细；放行或仅 `WARN` 时保存处方并生成 `UNPAID` 的 `RX` 账单**）
  - `POST /api/v1/doctor/exam-orders`（**开多项检查单时必须调用 `scheduling` DAG 调度服务，存入最优路线 `exam_schedule_plan` 及 `naiveMinutes/optimizedMinutes/savedMinutes`，并生成 `EXAM` 账单**）
  - `POST /api/v1/doctor/registrations/{regId}/finish`（完成接诊 -> `COMPLETED`）
- **前端页面**：
  - `frontend/src/pages/doctor/`（医生工作站：顶部打卡开关与余号徽章、左侧待诊队列、中间病历表单、右侧「开处方（带红色审方拦截弹窗！）」与「开多项检查（即刻预览省时路线）」Tab）。
- **涉及数据表**：`sys_user.on_duty_status`、`registration`、`medical_record`、`prescription`、`prescription_item`、`exam_order`、`exam_schedule_plan`、`billing_record`。

## 2. 严格边界（防炸仓红线）
- **✅ 只允许修改以下路径**：
  - `backend/src/main/java/com/smarthis/module/doctor/**`
  - `frontend/src/pages/doctor/**`
- **❌ 严禁修改**：`module/audit/` 与 `module/scheduling/` 核心算法（直接注入 Service 调用即可）、`docs/schema.sql`、`AGENTS.md`、`pom.xml`、`package.json`、`common/`。

## 3. 直接复制喂给任意 AI（豆包/DeepSeek/ChatGPT/Cursor/Codex）的提示词
```text
你正在协助我完成 Java 医院系统（SmartHIS）的【医生工作站】模块。
请先阅读仓库根目录的 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 3 节，以及 module/audit 和 module/scheduling 的对外 Service 接口。
严格约束：
1. 技术栈为 Java 21 + Spring Boot 4 + MyBatis-Plus 3.5.18+（spring-boot4-starter）+ React 19 + TypeScript + Tailwind v4。
2. 只允许创建/修改 backend/src/main/java/com/smarthis/module/doctor/** 和 frontend/src/pages/doctor/**，严禁改动其他模块目录或 schema.sql。
3. 开具电子处方必须先调用前置审方 Service；若返回 BLOCK（如青霉素过敏、华法林+阿司匹林），必须阻断提交并返回 HTTP/Result code=422 及规则原因明细，前端弹出醒目红色拦截弹窗展示调整建议！
4. 开具多项检查单必须调用 DAG 智能调度 Service，将排程结果写入 exam_order 与 exam_schedule_plan，并自动生成 UNPAID 账单。
5. 完成后提醒我运行 .\mvnw.cmd test 和 npm run build 自检。
```

## 4. 验收标准与 6 天节点
- **Day 2 晚（12-28 22:00）**：医生打卡、叫号、写病历后端接口跑通，发截图。
- **Day 3 晚（12-29 22:00）**：开处方触发青霉素过敏红牌 `422` 弹窗 + 开 4 项检查生成智能路线单跑通，发截图并提 PR。
- **Day 5（12-31）**：答辩主链路联调（给赵测试开阿莫西林被阻断 → 换阿奇霉素通过 → 同开 4 项检查算出省时路线）。
