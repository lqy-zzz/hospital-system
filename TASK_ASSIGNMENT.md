# 专属任务卡 · 付罗清（`feat/fuluoqing-auth-patient`）

- **负责模块**：5 角色登录注册权限控制 + 患者档案与历次就诊记录归档
- **专用分支**：`feat/fuluoqing-auth-patient`（**严禁直接往 `main` 提交！**）
- **开工命令**：
  ```bash
  git checkout feat/fuluoqing-auth-patient
  git pull origin main
  ```

---

## 1. 你需要完成的功能与接口（详见 `docs/API_CONTRACT.md`）
- **后端 API**：
  - `POST /api/v1/auth/login`（登录返回 JWT + 角色信息）
  - `POST /api/v1/auth/register`（患者自助注册，同步建档）
  - `GET /api/v1/auth/me`（当前用户信息）
  - `GET /api/v1/admin/users`、`POST /api/v1/admin/users`（管理员查看/新增医护账号）
  - `GET /api/v1/patients`、`POST /api/v1/patients`、`GET /api/v1/patients/{id}`、`PUT /api/v1/patients/{id}`（含关键字段 `allergyTags` 过敏标签，供审方引擎拦截！）
  - `GET /api/v1/patients/{id}/history`（聚合历次挂号、病历、处方与检查单）
- **前端页面**：
  - `frontend/src/pages/login/`（登录页：洁净浅色临床风，**附带 5 角色一键填充演示账号按钮**，密码 `123456`）
  - `frontend/src/pages/patient/`（患者档案列表/新增编辑/过敏标签红标醒目显示/历史就诊时间轴）
- **涉及数据表**：`sys_user`、`patient_profile`（只读引用 `registration`、`medical_record`、`prescription`、`exam_order` 查历史）。

## 2. 严格边界（防炸仓红线）
- **✅ 只允许修改以下路径**：
  - `backend/src/main/java/com/smarthis/module/auth/**`
  - `backend/src/main/java/com/smarthis/module/patient/**`
  - `frontend/src/pages/login/**`
  - `frontend/src/pages/patient/**`
- **❌ 严禁修改**：`docs/schema.sql`、`AGENTS.md`、`backend/pom.xml`、`frontend/package.json`、`common/` 以及其他队友的模块目录（如需调整请联系组长李青原）。

## 3. 直接复制喂给任意 AI（豆包/DeepSeek/ChatGPT/Cursor/Codex）的提示词
```text
你正在协助我完成 Java 医院系统（SmartHIS）的【认证鉴权与患者档案】模块。
请先阅读仓库根目录的 AGENTS.md、docs/schema.sql 和 docs/API_CONTRACT.md 第 1 节。
严格约束：
1. 技术栈为 Java 21 + Spring Boot 4 + MyBatis-Plus 3.5.18+（spring-boot4-starter）+ React 19 + TypeScript + Tailwind v4。
2. 只允许创建/修改 backend/src/main/java/com/smarthis/module/auth/**、module/patient/** 和 frontend/src/pages/login/**、pages/patient/**，严禁修改其他文件或自造表字段。
3. 所有接口统一返回 Result<T>，密码必须用 BCrypt，JWT 过期与越权必须返回 401/403。
4. 患者档案编辑必须支持 allergyTags（逗号分隔过敏标签，如“青霉素,磺胺类”），前端用红色徽章高亮展示。
5. 完成后给出可直接验证的 curl/Postman 示例，并提醒我运行 .\mvnw.cmd test 和 npm run build 自检。
```

## 4. 验收标准与 6 天节点
- **Day 2 晚（12-28 22:00）**：5 角色登录 + 患者增删改查后端接口跑通，群里发 Swagger/接口截图。
- **Day 3 晚（12-29 22:00）**：登录页（一键填充 5 角色）+ 患者档案与历史就诊页面跑通，发界面截图并提交 PR 到 `main`。
- **Day 5（12-31）**：配合全链路联调，确认给 `1 号患者（青霉素过敏）` 查看历史档案无报错。
