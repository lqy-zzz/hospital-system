# 医院系统 · SmartHIS 智慧医院门诊与智能调度平台

> **6 日实训团队协同仓库（`2026-12-27` ~ `2027-01-02`）**  
> 定位：**门诊全闭环业务 + 多项检查 DAG 智能调度 + 前置合理用药审方 + 并发防超卖 + 运营决策看板**。

---

## SmartHIS v3.0.1

[正式版下载](https://github.com/lqy-zzz/hospital-system/releases/tag/v3.0.1) · [账号管理](docs/QUICKSTART.md#删除账号) · [v3.0.0 六人分支整合与验收记录](docs/verification/v3.0.0.md)

本版沿用临床工作台 v1.3 的界面与数据库迁移编号。团队环境请使用虚构资料，模拟验证码会在页面显示。

云主机实训可参考[云端团队部署和打包说明](tools/cloud/README.md)。启动包不含本地团队账号、密钥或业务数据。

医生从门诊服务队列进入患者全景，在同一页核对过敏史、录入体征、撰写病历、预检并提交处方、申请检查。分诊和病历助手默认使用本地规则，仅用于虚构病例实训。医生确认后才更新优先级或保存病历。

- [局域网共用团队库](docs/QUICKSTART.md#局域网共用团队库) · [团队自行注册与持久化启动](docs/QUICKSTART.md#团队自行注册) · [团队登录页](docs/verification/accounts/team-login.png) · [门诊和服务队列](docs/verification/accounts/team-departments.png)
- [六角色门诊联调与升级说明](docs/verification/OUTPATIENT.md)
- [启动与五角色演示](docs/QUICKSTART.md) · [新增接口](docs/API_CONTRACT.md#8-患者全景与临床工作区) · [验收结果与截图](docs/verification/o3/README.md)
- [账号注册、员工审核与找回密码](docs/verification/accounts/README.md) · [登录页实景](docs/verification/accounts/login.png)
- 已有开发库请先备份。v1.1 依次运行 [v1.2](docs/migrations/v1.2.sql) 和 [v1.3](docs/migrations/v1.3.sql) 增量迁移。v1.2 仅需执行 v1.3。完整建表脚本会删除重建同名表，只用于空白演示库。
- [门诊服务队列](docs/verification/o3/queue.png) · [患者全景](docs/verification/o3/chart.png) · [门诊楼导诊](docs/verification/o3/route.png) · [运营指挥台](docs/verification/o3/analytics.png)

## 1 最新技术栈

| 层级 | 技术选型 |
| :--- | :--- |
| **后端** | **Java 21 LTS**（Virtual Threads + Record DTO）+ **Spring Boot 4.2.1**（Spring Framework 7 / Jakarta EE 11）+ **MyBatis-Plus 3.5.19**（`mybatis-plus-spring-boot4-starter`） |
| **安全与文档** | Spring Security 7 + JWT（5 角色 RBAC）+ SpringDoc OpenAPI 3（Swagger UI） |
| **数据库与测试** | MySQL 8.4 / 8.0（生产与演示）+ H2（MySQL 兼容模式，零配置 `mvnw test`）+ JUnit 5 |
| **前端** | **React 19 + TypeScript 5 + Vite 6 + Tailwind CSS v4 + Lucide Icons + ECharts 5** |
| **构建工具** | Maven Wrapper（`./mvnw` / `mvnw.cmd`，队友无需全局安装 Maven） |

---

## 2 6 天冲刺里程碑

| 日期 | 阶段目标 | 核心产出 |
| :--- | :--- | :--- |
| **Day 1（12-27）** | 契约与骨架冻结 | `AGENTS.md`、`schema.sql`、`API_CONTRACT.md`、6 分支上线；Codex 生成可启动前后端空骨架并推到 `main` |
| **Day 2–3（12-28 ~ 29）** | 并行模块开发 | 5 位队友各自在个人分支完成核心 API + 页面，**每晚 22:00 前发运行截图 + 提 PR** |
| **Day 4（12-30）** | 核心创新与并发闭环 | 跑通多项检查 DAG 智能调度（省时对比）、前置合理用药拦截、50 并发抢号/扣库存测试 |
| **Day 5（12-31）** | 全链路联调 & 冻功能 | 串联“挂号 → 接诊/审方拦截 → 智能检查排程 → 收费 → 发药扣库存 → 看板”，修复 P0/P1 Bug |
| **Day 6（01-01 ~ 02）** | 答辩彩排与交付 | 一键重置“早高峰演示数据”、3 分钟剧场演示彩排、录制演示备播视频与文档收尾 |

---

## 3 团队分工与专用分支

| 成员 | 角色 | 分支名称 | 核心负责模块 |
| :--- | :--- | :--- | :--- |
| **李青原** | 组长 / 架构与核心引擎 | `feat/lqy-core-engine` | 骨架与契约维护、多项检查 DAG 智能调度引擎、前置合理用药审方引擎、Code Review 与联调 |
| **付罗清** | 后端 / 全栈 | `feat/fuluoqing-auth-patient` | RBAC 5 角色登录鉴权、患者档案管理与历次就诊/处方查询 |
| **熊爽** | 后端 / 全栈 | `feat/xiongshuang-resource-reg` | 科室/医生排班/号源池管理、高并发乐观锁挂号与取号 |
| **熊梽巍** | 后端 / 全栈 | `feat/xiongzhiwei-doctor-station` | 医生打卡与余号状态、接诊队列、电子病历、开具电子处方与检查申请单（接入审方与调度） |
| **龚宇瀚** | 后端 / 全栈 | `feat/gongyuhan-billing-pharmacy` | 收费结算、药房发药乐观锁扣库存、检查排队模拟与智能就诊路线前端可视化 |
| **张扬** | 前端 / 数据与演示 | `feat/zhangyang-analytics-demo` | 运营决策看板（拥堵热力/排队预测/每日账单 ECharts）、答辩演示数据重置与端到端验收 |

> 📌 **每位队友切到自己的分支后，根目录都有一份专属的 `TASK_ASSIGNMENT.md`**，里面写清了只允许修改的文件范围、相关数据表、接口契约以及**可直接复制喂给任何 AI（豆包 / DeepSeek / ChatGPT / Cursor / Codex）的任务提示词**。

---

## 4 协作铁律（5 条防炸仓规则）

1. **严禁直接往 `main` 提交代码**：所有人必须只在自己的 `feat/*` 分支工作，通过 Pull Request（PR）合并。
2. **严禁跨模块改他人文件**：只改自己 `TASK_ASSIGNMENT.md` 允许清单里的文件；如需改公共文件（`schema.sql` / `Result.java` / `pom.xml` / `App.tsx` 路由），在群里 @组长 统一改完再同步。
3. **每日同步**：每天开始写代码前先 `git pull origin main`（或让 AI 检查是否落后于 `main`）。
4. **截图交差**：每次提 PR 必须附上**本地启动不报错 + 页面/接口真实调用成功截图**。
5. **不硬贴假概念**：一期聚焦打透**门诊闭环 + DAG 智能调度 + 前置审方 + 运营看板**，住院、后勤、物联网、区块链、医保对接均不纳入一期开发，仅在文档中留作二期扩展口。

---

## 5 组长邀请 5 位队友共享仓库步骤

1. 打开 GitHub 仓库 → 点击上方 **`Settings`** → 左侧 **`Collaborators`**；
2. 点击绿色按钮 **`Add people`** → 依次输入 5 位队友的 GitHub 用户名或注册邮箱发送邀请；
3. 队友打开邮箱/GitHub 通知点击 **Accept invitation** 后，执行：
   ```bash
   git clone https://github.com/lqy-zzz/hospital-system.git
   cd hospital-system
   git checkout feat/<自己的分支名>
   ```
   然后打开根目录的 `TASK_ASSIGNMENT.md`，按步骤直接开工！

---

## 6 核心文档索引

- **系统流程与设计定稿方案（5 分钟汇报版）**：[Word 规范版](./docs/deliverables/00_SmartHIS系统流程与设计定稿方案.docx) · [在线阅读版](./docs/deliverables/00_SmartHIS系统流程与设计定稿方案.md)
- **部署运维手册 & 答辩材料**：[07_部署运维手册.docx](./docs/deliverables/07_部署运维手册.docx) · [08_答辩材料_演讲稿与3分钟演示剧本.docx](./docs/deliverables/08_答辩材料_演讲稿与3分钟演示剧本.docx)
- 需求调研与角色建模实操手册（已修正对齐 v1.1）：[docs/REQUIREMENT_RESEARCH_GUIDE.md](./docs/REQUIREMENT_RESEARCH_GUIDE.md)
- [本地启动指南](./docs/QUICKSTART.md) · [门诊骨架与全 9 页验收记录](./docs/verification/README.md) · [联调回归记录](./docs/verification/INTEGRATION.md)
- 工程总宪法与 Codex 规则：[AGENTS.md](./AGENTS.md)
- 数据库建表 SQL：[docs/schema.sql](./docs/schema.sql)
- 早高峰演示种子数据：[docs/seed_demo.sql](./docs/seed_demo.sql)
- 统一接口契约 v1.2：[docs/API_CONTRACT.md](./docs/API_CONTRACT.md)
- Codex 主控启动提示词：[docs/CODEX_MASTER_PROMPT.md](./docs/CODEX_MASTER_PROMPT.md) · **OpenMRS O3 中文临床重构指令**：[docs/CODEX_O3_REDESIGN_PROMPT.md](./docs/CODEX_O3_REDESIGN_PROMPT.md)
- 八大实训文档交付体系（含规范 Word 版与高清工程图）：[docs/deliverables/README.md](./docs/deliverables/README.md)
