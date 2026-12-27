# 专属任务卡 · 熊爽（`feat/xiongshuang-resource-reg`）

- **负责模块**：基础资源中心（科室、排班、号源池）+ 并发安全挂号/取号/退号
- **专用分支**：`feat/xiongshuang-resource-reg`（**严禁直接往 `main` 提交！**）
- **开工命令**：
  ```bash
  git checkout feat/xiongshuang-resource-reg
  git pull origin main
  ```

---

## 1. 你需要完成的功能与接口（详见 `docs/API_CONTRACT.md`）
- **后端 API**：
  - `GET /api/v1/departments`、`POST /api/v1/departments`（科室空间属性、楼层与当前排队人数）
  - `GET /api/v1/schedules`、`POST /api/v1/schedules`（按日期/科室查询与创建医生排班号源池）
  - `POST /api/v1/registrations`（**核心硬要求：数据库事务 + `version` 乐观锁扣减 `remain_quota`，号源不足返回 `409`；同时自动生成一条 `UNPAID` 的挂号费 `billing_record`！**）
  - `POST /api/v1/registrations/{id}/cancel`（退号并回滚号源）
  - `GET /api/v1/registrations/my`（患者查看我的挂号单与队列号）
- **前端页面**：
  - `frontend/src/pages/registration/`（挂号大厅：按科室卡片筛选、医生剩余号源进度条、点击挂号反馈、我的挂号单列表与退号按钮；管理员可新增排班）
- **涉及数据表**：`department`、`doctor_schedule`、`registration`、`billing_record`（插入挂号账单）。

## 2. 严格边界（防炸仓红线）
- **✅ 只允许修改以下路径**：
  - `backend/src/main/java/com/smarthis/module/resource/**`
  - `backend/src/main/java/com/smarthis/module/registration/**`
  - `frontend/src/pages/registration/**`
- **❌ 严禁修改**：`docs/schema.sql`、`AGENTS.md`、`backend/pom.xml`、`frontend/package.json`、`common/` 以及其他队友的模块目录。

## 3. 直接复制喂给任意 AI（豆包/DeepSeek/ChatGPT/Cursor/Codex）的提示词
```text
你正在协助我完成 Java 医院系统（SmartHIS）的【资源中心与并发挂号】模块。
请先阅读仓库根目录的 AGENTS.md、docs/schema.sql 和 docs/API_CONTRACT.md 第 2 节。
严格约束：
1. 技术栈为 Java 21 + Spring Boot 4 + MyBatis-Plus 3.5.18+（spring-boot4-starter）+ React 19 + TypeScript + Tailwind v4。
2. 只允许创建/修改 backend/src/main/java/com/smarthis/module/resource/**、module/registration/** 和 frontend/src/pages/registration/**，严禁修改其他文件或自造表字段。
3. 挂号扣减 doctor_schedule.remain_quota 必须使用 @Transactional 和乐观锁条件更新（WHERE id=? AND remain_quota > 0 AND version=?），更新影响行数为 0 时抛出 BusinessException(409, "号源已抢光或并发冲突")，同时自动写入一条 biz_type='REG' 的 UNPAID billing_record。
4. 金额统一用 BigDecimal，返回统一用 Result<T>。
5. 请同时说明如何验证 3 号排班（仅剩 1 个号）在并发抢号下绝不超卖，并提醒我运行 .\mvnw.cmd test 和 npm run build 自检。
```

## 4. 验收标准与 6 天节点
- **Day 2 晚（12-28 22:00）**：科室/排班查询与并发挂号接口跑通，群里发接口截图（含余号为 0 返回 `409` 的拦截截图）。
- **Day 3 晚（12-29 22:00）**：挂号大厅页面与退号流程跑通，发截图并提 PR 到 `main`。
- **Day 5（12-31）**：配合全链路联调，确保挂号后在熊梽巍的医生队列和龚宇瀚的收费窗口都能立刻看到对应记录。
