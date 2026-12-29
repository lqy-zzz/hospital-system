# AGENTS.md — 医院系统 SmartHIS 多 Agent 与多人协同工程宪法

> **强制规则**：Codex 及任何参与本仓库的 AI 编程助手在执行任何代码生成、重构、测试或提交前，**必须完整阅读并严格遵守本文件**。

---

## 1 项目边界与核心目标（6 天冲刺，绝不蔓延）

- **本地工作目录**：`C:\Users\LQY\Documents\ChatGPT\医院系统`
- **GitHub 远端仓库**：`https://github.com/lqy-zzz/hospital-system.git`
- **一期核心交付（必须 100% 跑通可演示）**：
  1. **门诊全闭环**：5 角色 RBAC 登录 → 患者建档 → 科室排班与挂号取号 → 医生工作站接诊/写病历/开处方与检查单 → 收费结算 → 药房发药自动扣库存 → 历史档案归档。
  2. **核心创新 ① · 多项检查 DAG 智能调度引擎**：综合医学前置约束（如空腹抽血优先、无创优先、检查间隔）、各检查室实时排队人数 × 平均耗时、楼层步行耗时，计算最优就诊顺序，并对比“传统盲目顺序耗时 vs 智能调度耗时”。
  3. **核心创新 ② · 前置合理用药审方规则引擎**：开方提交瞬间完成毫秒级校验（过敏史红牌阻断、配伍禁忌拦截、重复用药预警、超剂量提示），返回结构化阻断/警告原因。
  4. **工程硬底盘**：号源池与药房库存 **数据库事务 + 乐观锁（`version` 字段）防超卖**；关键引擎与并发逻辑必须通过 JUnit 5 自动化测试。
  5. **运营决策看板**：基于 ECharts 展示科室拥堵热力、分时段排队趋势与每日账单汇总 + **一键重置“早高峰答辩剧场数据”**。
- **一期严禁实现（禁止 AI 擅自加戏）**：住院病房、后勤物资、远程转诊、物联网硬件对接、区块链病历、真实医保/支付网关对接、微服务拆分（统一采用**模块化单体 Monorepo**）。

---

## 2 锁定技术栈（2026 最新稳定 Java 栈）

### 2.1 后端 (`/backend`)
- **JDK**：**Java 21 LTS**（开启 Virtual Threads：`spring.threads.virtual.enabled=true`；DTO 统一优先使用 Java `record`）
- **核心框架**：**Spring Boot 4.x**（稳定版，基于 Spring Framework 7 / Jakarta EE 11；如本地仓库拉取受阻，须在汇报中明确说明版本选择理由，不得静默降级为 Spring Boot 2.x）
- **ORM**：**MyBatis-Plus 3.5.18+**，**必须**使用 Spring Boot 4 专用启动器：`com.baomidou:mybatis-plus-spring-boot4-starter`（严禁混用 `mybatis-plus-boot-starter` 或 `mybatis-plus-spring-boot3-starter`）
- **安全鉴权**：Spring Security 7 + Stateless JWT（密码使用 BCrypt 加密）
- **数据库**：MySQL 8.4 / 8.0（主配置 `dev` profile）；**H2 内存库（MySQL 兼容模式，`test` profile）** 用于零外部依赖直接运行 `./mvnw test`
- **API 文档**：SpringDoc OpenAPI 3（Swagger UI，路径 `/swagger-ui.html`）
- **测试**：JUnit 5 + Spring Boot Test + Mockito（核心并发测试使用 `ExecutorService` + `CountDownLatch`）
- **构建**：必须包含 **Maven Wrapper**（`mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`），确保队友无全局 Maven 也可直接构建运行

### 2.2 前端 (`/frontend`)
- **核心**：**React 19 + TypeScript 5 + Vite 6 + Tailwind CSS v4**
- **图标与图表**：`lucide-react` + `echarts`（或 `echarts-for-react`）
- **临床工作台 v1.2** 采用简体中文，顶栏 48px 深青 #005D5D，左导航 256px，右工作区 420px 与工具栏 48px。背景 #F4F4F4，白色卡片、#E0E0E0 细边框和 0–2px 圆角。操作蓝 #0F62FE、阻断红 #DA1E28、预警橙 #FF832B、成功绿 #198038。金额、号数、时长使用等宽数字，窄屏导航折叠、工具栏移至底部。
- **临床数据边界** 体征由管理员或医生录入，本人可读。收费员不可查详情和历史。分诊与病历草稿仅供实训，医生确认后再写入。外部模型默认关闭，禁止发送患者自由文本、过敏史、身份与体征。切换患者或挂号时清理草稿，正式处方始终触发后端审方。

---

## 3 Monorepo 目录结构与 6 人严格归属矩阵

```text
医院系统/
├── AGENTS.md                        # 本文件（仅组长李青原可修改）
├── README.md
├── docs/
│   ├── schema.sql                   # 唯一权威数据库结构（仅组长修改）
│   ├── seed_demo.sql                # 早高峰答辩种子数据
│   ├── API_CONTRACT.md              # 唯一权威接口契约（仅组长修改）
│   └── CODEX_MASTER_PROMPT.md       # Codex 总控启动提示词
├── backend/
│   └── src/main/java/com/smarthis/
│       ├── common/                  # [李青原] Result<T>, BusinessException, GlobalExceptionHandler, Security/JWT/OpenAPI 配置
│       ├── module/
│       │   ├── auth/                # [付罗清] 登录、RBAC 权限、用户管理
│       │   ├── patient/             # [付罗清] 患者档案、过敏标签、历史就诊
│       │   ├── resource/            # [熊爽]   科室、医生排班、号源池
│       │   ├── registration/        # [熊爽]   并发挂号、取号、退号
│       │   ├── clinical/            # [李青原] 体征、分诊辅助、病历草稿与全景查询
│       │   ├── doctor/              # [熊梽巍] 医生打卡、余号、接诊队列、电子病历、开处方与检查单
│       │   ├── billing/             # [龚宇瀚] 收费结算、缴费记录
│       │   ├── pharmacy/            # [龚宇瀚] 药品字典、乐观锁发药扣库存
│       │   ├── scheduling/          # [李青原核心引擎 / 龚宇瀚排队模拟联动] DAG 检查依赖图、智能排程引擎
│       │   ├── audit/               # [李青原] 前置合理用药规则引擎（过敏/配伍/重复/超量）
│       │   └── analytics/           # [张扬]   运营看板聚合、拥堵预测、每日账单、演示数据重置
└── frontend/
    └── src/
        ├── api/                     # 统一 axios 封装与各模块类型定义
        ├── layouts/                 # 统一侧边栏/顶栏（按 5 角色动态显示菜单）
        ├── pages/
        │   ├── login/               # [付罗清] 登录页（带 5 角色一键体验账号填充）
        │   ├── patient/             # [付罗清] 患者档案与历史就诊
        │   ├── registration/        # [熊爽]   挂号大厅、科室排班与号源池
        │   ├── doctor/              # [熊梽巍] 医生工作站（队列、病历、开方实时审方弹窗）
        │   ├── billing/             # [龚宇瀚] 收费结算窗口
        │   ├── pharmacy/            # [龚宇瀚] 药房发药与库存管理
        │   ├── scheduling/          # [龚宇瀚+李青原] 检查智能排程与省时对比路线图
        │   └── analytics/           # [张扬]   运营决策看板与早高峰演示控制台
```

---

## 4 统一编码与接口硬规范

1. **统一响应结构**（严禁各自发明返回格式）：
   ```json
   { "code": 200, "message": "ok", "data": {}, "timestamp": 1798330000000 }
   ```
   - 常见业务错误码：`400` 参数错误、`401` 未登录/Token 失效、`403` 无权限、`404` 资源不存在、`409` 并发冲突（号源/库存不足或版本冲突）、`422` 处方前置审方阻断（`data` 返回阻断明细列表）、`500` 服务端异常。
2. **字段与命名严守 `docs/schema.sql`**：严禁擅自改表名/字段名，严禁发明未定义字段；数据库 snake_case → Java camelCase。
3. **金额与时间**：金额统一使用 `BigDecimal`（禁止 `double`/`float`），时间统一使用 `LocalDateTime` + ISO-8601。
4. **并发与事务**：
   - 所有抢号、退号、扣库存、收费状态流转必须加 `@Transactional(rollbackFor = Exception.class)`；
   - `doctor_schedule` 与 `drug` 表必须使用 `version` 乐观锁更新（`WHERE id = ? AND stock >= ? AND version = ?`），更新影响行数 `== 0` 时抛 `409` 业务异常。
5. **敏感信息底线**：禁止在代码或 Git 提交中写入真实 API Key、真实患者身份证号、生产数据库密码；示例账号密码仅限实训本地演示并在前端清晰注明为演示账号。
6. **最小改动原则**：在某个模块分支工作时，**禁止修改其他成员模块目录、`docs/schema.sql`、`pom.xml`、`package.json`**；确需变更必须在 PR 描述或群内由组长统一处理。

---

## 5 Git 分支与验证命令

### 5.1 分支命名
- 主干：`main`（受保护思想：仅通过 PR 合并，禁止直接 push）
- 6 条功能分支：
  - `feat/lqy-core-engine`（李青原）
  - `feat/fuluoqing-auth-patient`（付罗清）
  - `feat/xiongshuang-resource-reg`（熊爽）
  - `feat/xiongzhiwei-doctor-station`（熊梽巍）
  - `feat/gongyuhan-billing-pharmacy`（龚宇瀚）
  - `feat/zhangyang-analytics-demo`（张扬）

组长授权的跨模块临床工作台集成使用 `feat/o3-clinical-redesign`。保留各成员日常分支归属，主干仍只通过 PR 合并。

### 5.2 强制验证命令（AI 完成任务前必须自行执行并贴出结果）
```bash
# 后端编译与全部单元测试（Windows PowerShell）
cd backend && .\mvnw.cmd test

# 前端类型检查与生产构建
cd frontend && npm run build
```

> **AI 验收红线**：绝不允许声称“代码已写好”却未运行上述命令验证；如果某条命令失败，必须根据真实报错定位根因修复后再重跑，禁止用 `@Disabled` 或注释测试蒙混过关。
