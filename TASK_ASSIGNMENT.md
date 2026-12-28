# 专属任务卡 · 付罗清（`feat/fuluoqing-auth-patient`）

- **负责模块**　五角色登录、注册与权限控制、患者档案及历史归档
- **专用分支**　`feat/fuluoqing-auth-patient`
- **版本**　v2.2 · 2026 年 12 月 28 日核查。主干 `7b02d9c`，本分支 `8fd4f6c`，接口契约 v1.1。
- **开工命令**　先确认工作区干净，再同步自己的远端分支。
  ```bash
  git fetch origin
  git switch feat/fuluoqing-auth-patient
  git merge --ff-only origin/feat/fuluoqing-auth-patient
  ```

---

> **必读定稿文档（开工前核对）**：`docs/deliverables/00_SmartHIS系统流程与设计定稿方案.docx`（5 分钟全局定稿）、`docs/API_CONTRACT.md`（v1.1 含第 7 节跨模块联调约定）、`docs/REQUIREMENT_RESEARCH_GUIDE.md`（5 角色闭环与异常兜底手册）。

## 1 已完成事项与接口
- **主干共享**　`POST /api/v1/auth/register` 同步建档。五角色演示登录 `POST /api/v1/auth/login` 返回 JWT。`session.user.patientId` 与 `GET /api/v1/auth/me` 的 `patientId` 已统一，可为空。
- `GET /api/v1/admin/users` 和 `POST /api/v1/admin/users` 已支持管理员分页查询和新增员工。
- `GET /api/v1/patients` 与 `POST /api/v1/patients` 支持检索和建档。`GET /api/v1/patients/{id}` 与 `PUT /api/v1/patients/{id}` 支持详情和更新。
- `GET /api/v1/patients/{id}/history` 已聚合挂号、病历、处方和检查。本人分支的患者页面仍为占位。
- **涉及数据表**　`sys_user`、`patient_profile`（只读引用 `registration`、`medical_record`、`prescription`、`exam_order` 查历史）。

## 2 待开发任务
- **P0 身份与建档**　接通本人档案、工作人员检索患者与建档，换账号后清除旧数据。核对检索响应和列表只展示必要字段，证件脱敏。未绑定档案时提示核对，通知挂号页停止办理。
- **P0 编辑与归档**　复用 `put<T>` 编辑档案和过敏红标。按 `regId` 归组病历、处方和检查时间轴，区分阻断、已发药、已排程。收费员仅能检索、建档。
- 按现有契约保留查询、新增和修改，不增加删除接口。若需在网页展示自助注册或员工管理，先与组长确定入口。

## 3 联调依赖
- **李青原、熊爽**　复用公共 `User` 与 `patientId`。交付本人档案及代挂检索结果。用赵测试核对账号 6 绑定档案 1，向熊爽交接档案 1。
- **熊梽巍、龚宇瀚**　更新 `allergyTags` 后通知医生重新查队列、核对当前患者并重审。结算发药后，按同一挂号核对历史状态。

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
先完整阅读 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 1 节、第 7 节和本卡。
只改本卡列出的路径，沿用既有技术栈和 Result<T>，不重建已实现接口。
复用现有 patientId 与 put<T>，接通本人档案、检索建档、编辑和历史。验证换账号、解绑、越权及改标签后重审，不新增删除接口。
执行本卡两条验证命令，失败时定位修复并重跑，不得跳过测试。
```

## 6 验收标准与 6 天节点
- 新患者注册即建档。首次登录、刷新、退出后换账号都显示正确档案。未登录返回 `401`，患者读取他人历史返回 `403`。
- 更新演示患者的过敏标签后，详情红标和正式审方结果同步变化。用赵测试核对同一次就诊的挂号、病历、处方和检查，区分已发药与被阻断记录。
- **Day 1（12 月 27 日）**　核对现有接口、模块归属和交接人。
- **Day 2（12 月 28 日 22:00 前）**　交付本人档案、检索和建档初版 PR，配合挂号与付款入队。
- **Day 3（12 月 29 日 22:00 前）**　完成编辑、过敏红标和历史时间轴，提交权限与归档截图。
- **Day 4–6（12 月 30 日至 1 月 2 日）**　30 日在独立 MySQL 演示库做五角色网页联调和两轮核账。31 日冻结功能、清理 P0/P1。1 月 1–2 日三分钟彩排与交付。
- **彩排分工**　演示患者身份切换和历史归档，按同一挂号核对完诊、处方和检查状态。
- **提交前验证**　分别从仓库根目录执行 `cd backend && .\mvnw.cmd test` 和 `cd frontend && npm run build`。失败须修复重跑，不得跳过测试。两项均通过后，在 PR 中附上结果及成功与异常场景的脱敏截图。
- **合并规则**　只通过 PR 合入 `main`。业务提交与任务卡分开。若分支差异含专属卡，由组长从最新主干单独集成业务改动，保留本人分支两份卡。

## 7 接口 v1.1 与异常兜底自检点（v2.2 修订）

- **档案绑定**　首次登录和刷新后都只用 `patientId`。未绑定时不以账号 `id` 顶替，核验旧会话不能读取解绑前的档案。
- **权限与历史**　收费员读详情、改档案、读历史均返回 `403`。患者可维护本人标签。核验 `AUDIT_BLOCKED` 不可支付，`DISPENSED` 与 `SCHEDULED` 分别对应发药和检查排程。
- **会话与脱敏**　证件号全程脱敏。当前令牌失效触发 `his:expired`。旧令牌迟到的 401 不影响新会话，403 保持登录并提示无权限。
