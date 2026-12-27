# 专属任务卡 · 付罗清（`feat/fuluoqing-auth-patient`）

- **负责模块**　五角色登录、注册与权限控制、患者档案及历史归档
- **专用分支**　`feat/fuluoqing-auth-patient`
- **版本**　v2.1 · 基于 `main` 最新定稿方案与 `API_CONTRACT.md` v1.1，已完成事项为团队共享成果。
- **开工命令**　先确认工作区干净，再同步自己的远端分支。
  ```bash
  git fetch origin
  git switch feat/fuluoqing-auth-patient
  git merge --ff-only origin/feat/fuluoqing-auth-patient
  ```

---

> **必读定稿文档（开工前核对）**：`docs/deliverables/00_SmartHIS系统流程与设计定稿方案.docx`（5 分钟全局定稿）、`docs/API_CONTRACT.md`（v1.1 含第 7 节跨模块联调约定）、`docs/REQUIREMENT_RESEARCH_GUIDE.md`（5 角色闭环与异常兜底手册）。

## 1 已完成事项与接口
- `POST /api/v1/auth/login` 返回 JWT、用户和档案 ID。`POST /api/v1/auth/register` 同步建档，`GET /api/v1/auth/me` 可恢复账号信息。登录页已有五角色演示账号填充。
- `GET /api/v1/admin/users` 和 `POST /api/v1/admin/users` 已支持管理员分页查询和新增员工。
- `GET /api/v1/patients` 与 `POST /api/v1/patients` 支持检索和建档。`GET /api/v1/patients/{id}` 与 `PUT /api/v1/patients/{id}` 支持详情和更新。
- `GET /api/v1/patients/{id}/history` 已聚合挂号、病历、处方和检查记录。
- **涉及数据表**　`sys_user`、`patient_profile`（只读引用 `registration`、`medical_record`、`prescription`、`exam_order` 查历史）。

## 2 待开发任务
- 登录页目前只传递 `session.user`，`/auth/me` 也缺档案 ID。保留原用户字段，补可空 `patientId` 并在登录和刷新后交付页面。禁止用账号 ID 代替档案 ID。
- 完成患者检索、新增、编辑、过敏红标和历史时间轴。患者只看本人，收费员仅按授权检索和建档。按挂号关联病历、处方、检查，标明阻断处方不可支付。
- 按现有契约保留查询、新增和修改，不增加删除接口。若需在网页展示自助注册或员工管理，先与组长确定入口。

## 3 联调依赖
- **李青原**　约定 `/auth/me` 响应、前端用户类型和 `put<T>` 封装。由组长维护公共 API，保留 BCrypt 与现有鉴权。
- **熊爽、熊梽巍、龚宇瀚**　向挂号页提供正确的档案 ID。医生核对 `allergyTags`，收费和发药后共同核对历史状态。

## 4 允许修改范围
- **仅允许修改下列路径**
  - `backend/src/main/java/com/smarthis/module/auth/**`
  - `backend/src/main/java/com/smarthis/module/patient/**`
  - `frontend/src/pages/login/**`
  - `frontend/src/pages/patient/**`
- **禁止越界**　不得修改其他模块、`common/`、共享 API、`AGENTS.md`、`docs/schema.sql`、`docs/API_CONTRACT.md`、`backend/pom.xml` 或 `frontend/package.json`。公共变更与跨模块测试交李青原。

## 5 AI 开发提示词
```text
协助付罗清在 feat/fuluoqing-auth-patient 完成 SmartHIS 增量开发。
先完整阅读 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 1 节与本卡。
只改本卡列出的路径，沿用既有技术栈和 Result<T>，不重建已实现接口。
修复登录和刷新时的档案身份传递，接通患者档案与历史页面。验证换账号、越权和过敏标签更新，不新增删除接口。
执行本卡两条验证命令，失败时定位修复并重跑，不得跳过测试。
```

## 6 验收标准与 6 天节点
- 新患者注册即建档。首次登录、刷新、退出后换账号都显示正确档案。未登录返回 `401`，患者读取他人历史返回 `403`。
- 更新演示患者的过敏标签后，详情红标和正式审方结果同步变化。用赵测试核对同一次就诊的挂号、病历、处方和检查，区分已发药与被阻断记录。
- **Day 1（12 月 27 日）**　确认现有代码、接口字段和交接人。
- **Day 2（12 月 28 日 22:00 前）**　交付档案身份传递与本人查询，配合挂号和挂号费支付。
- **Day 3（12 月 29 日 22:00 前）**　完成编辑、过敏红标和历史时间轴，提交权限与归档截图。
- **Day 4–6（12 月 30 日至 1 月 2 日）**　30 日在独立 MySQL 演示库联调，31 日冻结功能、修复阻断问题，1 月 1–2 日完成三分钟彩排与交付。
- **彩排分工**　演示患者身份切换和历史归档，按同一挂号核对完诊、处方和检查状态。
- **提交前验证**　分别从仓库根目录执行 `cd backend && .\mvnw.cmd test` 和 `cd frontend && npm run build`。两项均通过后，在 PR 中附上结果及成功与异常场景的脱敏截图。
- **合并规则**　仅通过 PR 合入 `main`。业务提交与任务卡分开。若 PR 包含专属卡差异，交组长单独集成业务提交，保留本分支两份卡。

## 7 接口 v1.1 与异常兜底自检点（v2.1 增补）

- **`patientId` 强绑定**：核对登录与 `GET /api/v1/auth/me` 返回的 `patientId`；患者账号未绑定档案时前端停止挂号并提示核对，严禁用账号 `id` 顶替。
- **过敏标签与权限边界**：收费员（`CASHIER`）仅可检索与建档，不可读详情/改档案/读历史；患者（`PATIENT`）可读写本人档案与过敏标签，保存后须重新查询队列并重新审方。
- **敏感信息与 401/403**：证件号全程脱敏展示；`401` 仅当前有效令牌失效时清会话并发出 `his:expired`，`403` 提示无权限并保留登录态。
