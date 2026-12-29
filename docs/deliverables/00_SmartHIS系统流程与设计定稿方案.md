# SmartHIS 系统流程与设计定稿方案

> 文档编号：`SHIS-DOC-00` · 版本：定稿 v1.2（面向指导教师 5 分钟汇报）
> 数据基准：`docs/schema.sql` v1.2（14 组业务对象共 16 张物理表）、`docs/API_CONTRACT.md` v1.2、`docs/REQUIREMENT_RESEARCH_GUIDE.md`、`docs/verification/`
> Word 排版规范版：[00_SmartHIS系统流程与设计定稿方案.docx](00_SmartHIS系统流程与设计定稿方案.docx)

## 1 项目定位、边界与 5 分钟汇报路线

### 1.1 一句话定位与建设目标

SmartHIS 智慧医院门诊与智能调度平台基于 **Java 21 LTS + Spring Boot 4.2.1 + MyBatis-Plus 3.5.19 + React 19** 构建，聚焦真实早高峰门诊痛点，打造“**门诊全闭环 + 多项检查 DAG 智能调度 + 毫秒级前置合理用药审方 + 双乐观锁并发防超卖与实时运营决策看板**”四大可量化交付成果。

### 1.2 一期交付范围与二期边界裁剪

| 优先级 | 涵盖范围 | 交付原则 |
| :--- | :--- | :--- |
| **P0（闭环必通）** | 5 角色 RBAC、患者建档与过敏标签、排班号源、并发挂号与退号、医生打卡/叫号/病历/处方/检查单、分阶段模拟收费、发药扣库存、历史归档 | 6 天内 100% 端到端闭环打通 |
| **P1（创新与演示）** | 四类审方规则、DAG 智能排程与省时对比、排队模拟联动、ECharts 运营看板与 7 日趋势、一键重置早高峰剧场、JUnit 5 并发压测 | 可复现、可量化、可现场演示 |
| **P2（明确不做）** | 住院病房、后勤物资、远程转诊、物联网硬件、区块链病历、真实医保/支付网关、微服务拆分 | 仅在架构与文档中预留二期扩展口 |

### 1.3 5 分钟向老师汇报路线图

| 时间分配 | 汇报主题 | 展示图表 / 证据 | 一句话核心结论 |
| :--- | :--- | :--- | :--- |
| 0:00–0:45 | 定位与边界 | 表 1.2 一期/二期范围 | 砍掉住院/医保假概念，6 天把门诊闭环与三大亮点做深做透 |
| 0:45–1:45 | 业务闭环与 5 岗位 | 图 2-1 用例图、图 2-2 泳道图 | 严格 5 个业务角色串起 7 跳状态流转，权限边界清晰 |
| 1:45–2:30 | 架构与数据库设计 | 图 3-1 架构图、图 3-2 E-R 图 | Java 21 + Spring Boot 4 模块化单体，16 张物理表含双乐观锁 |
| 2:30–4:00 | 三大创新点与实测 | 图 4-1~4-4（流程图+实测截图） | 4 项检查 157→117 min 省 40 min；过敏 422 阻断不出账单；50 并发抢 1 号零超卖 |
| 4:00–5:00 | 异常兜底与分工 | 第 5 节异常总表、第 6 节分工表 | 关键边界全兜底，主干测试已绿，6 人按白名单补齐最后 6 个业务页 |

## 2 系统业务闭环与 5 大医院岗位职责

### 2.1 总体用例边界与门诊全闭环泳道

系统严格定义 **5 个医院业务角色**（`ADMIN`、`DOCTOR`、`CASHIER`、`PHARMACIST`、`PATIENT`），不增设独立“分导员”角色（检查室排队模拟由授权角色操作）。

![SmartHIS 医院系统总体用例图](diagrams/01_use_case_diagram.png)

门诊闭环按“建档挂号缴费 → 入队接诊审方/排程 → 分阶段收费发药 → 历史归档”运转，阻断处方保留 `AUDIT_BLOCKED` 留痕但不生成待缴账单。

![门诊全闭环业务泳道流程图](diagrams/02_outpatient_swimlane.png)

### 2.2 七跳数据血缘与状态交接链

```text
1. 建档(ADMIN/DOCTOR/CASHIER) -> patient_profile(allergy_tags) -> 医生队列 & 审方引擎
2. 挂号(PATIENT/CASHIER/ADMIN) -> doctor_schedule(乐观锁) + registration(WAITING) + billing(REG/UNPAID)
3. 缴挂号费(PATIENT/CASHIER/ADMIN) -> billing(PAID) -> 解锁对应医生当日待诊队列
4. 接诊(DOCTOR) -> medical_record + prescription(先审方) + exam_order(DAG 路线) + RX/EXAM 待付单
   └─ 分支：处方命中 BLOCK -> HTTP 422 + AUDIT_BLOCKED 留痕 -> 不生成 RX 账单
5. 缴处方/检查费(PATIENT/CASHIER/ADMIN) -> prescription(PAID) / exam_order(SCHEDULED)
6. 发药(PHARMACIST/ADMIN) -> drug(乐观锁扣库存) + prescription(DISPENSED)
   └─ 分支：任一明细不足/版本冲突 -> 整单回滚至 PAID + 保留已付账单 -> HTTP 409
7. 归档查询(DOCTOR/PATIENT/ADMIN) <- 按 patient_id / reg_id 串联历次病历、处方与检查路线
```

### 2.3 五大医院业务岗位职责边界

| 业务岗位 | 核心职责 | 关键安全与权限约束 |
| :--- | :--- | :--- |
| `ADMIN` 系统管理员 | 维护科室空间与队列、排班号源、员工账号、运营看板与早高峰重置 | 不代医生写病历/开方，不代药师发药 |
| `CASHIER` 挂号收费员 | 检索/建档、代办挂号与退号、分阶段收挂号/处方/检查费与日结对账 | 不可读档案详情、改档案或读历史；证件脱敏；禁止手改余号 |
| `DOCTOR` 接诊医生 | 打卡、看队列与余号、叫号、写病历、开处方与检查单、完诊 | 未打卡不可叫号；未付挂号不入队；`allergyTags: null` 高亮「未采集」 |
| `PHARMACIST` 发药药师 | 核对 `PAID` 处方与审方结果、乐观锁发药扣库存、低库存预警与补货 | `AUDIT_BLOCKED` 绝不进队列；不得扣半张处方 |
| `PATIENT` 患者 | 注册绑定本人档案、维护过敏标签、挂号/退号、模拟缴费、查路线与历史 | 仅限本人数据；`patientId` 缺失时停止挂号，不用账号 `id` 顶替 |

> 说明：以上为系统内的 5 个医院业务岗位，与第 6 节的 6 人研发分工严格解耦。

### 2.4 角色 × 全功能权限矩阵（对齐 API_CONTRACT v1.2）

图例：**● 主责（可写）｜◐ 参与/受限写｜○ 只读｜— 无权限**

| 功能域 \ 角色 | `ADMIN` | `DOCTOR` | `CASHIER` | `PHARMACIST` | `PATIENT` |
| :--- | :---: | :---: | :---: | :---: | :---: |
| 登录 / 查看本人信息 | ● | ● | ● | ● | ● |
| 用户列表 / 新增员工账号 | ● | — | — | — | — |
| 患者档案检索与建档 | ● | ● | ● | — | — |
| 患者档案详情 / 修改 / 历史 | ● | ● | — | — | ◐ 仅本人 |
| 生命体征 | ● | ● 读写 | — | — | ○ 仅本人 |
| 分诊建议及病历草稿 | ● | ● | — | — | — |
| 确认分诊优先级 | — | ● | — | — | — |
| 科室 / 排班 / 号源配置 | ● | — | — | — | — |
| 查询科室与排班余号 | ○ | ○ | ○ | ○ | ○ |
| 挂号 / 退号 | ● | — | ● | — | ◐ 仅本人 |
| 我的挂号单 | — | — | — | — | ○ 仅本人 |
| 医生打卡 / 接诊队列 / 叫号 / 病历 | ○ 仅病历 | ● | — | — | ○ 历史病历 |
| 前置审方预检 `/audit/prescription` | ● | ● | — | ● | — |
| 开具处方（422 阻断）/ 开具检查单 | — | ● | — | — | — |
| 查看已保存检查路线 | ○ | ○ | ○ | ○ | ○ 仅本人 |
| 待缴查询 / 模拟缴费 / 缴费记录 | ● | — | ● | — | ◐ 仅本人 |
| 药品目录 / 补货 / 确认发药 | ● | ○ 目录 | — | ● | — |
| 模拟检查室排队 `simulate-queue` | ● | ● | ● | — | — |
| 运营看板 `overview` / `congestion` | ● | ● | — | — | — |
| 7 日营收 `daily-revenue` / 早高峰重置 | ● | — | — | — | — |

## 3 系统架构、数据库与前端交互设计

### 3.1 五层模块化单体架构

后端采用 **Java 21 LTS + Spring Boot 4.2.1 + Spring Security 7 + MyBatis-Plus 3.5.19 + SpringDoc OpenAPI 3.3.1**，前端采用 **React 19 + TypeScript 5 + Vite 6 + Tailwind CSS v4 + ECharts 5**，数据库同时支持 **MySQL 8.4/8.0** 与 **H2 MySQL 兼容模式**。

![SmartHIS 系统总体分层架构图](diagrams/05_system_architecture.png)

### 3.2 数据库设计（14 组业务对象共 16 张物理表）

`docs/schema.sql` 按 14 组业务对象组织（处方与检查申请各拆分主从两张表），共 16 张物理表。`doctor_schedule` 与 `drug` 均含 `version` 乐观锁字段，金额使用 `BigDecimal`，身份证号强制脱敏。

![SmartHIS 核心数据库 E-R 实体关系图](diagrams/06_er_diagram.png)

### 3.3 统一接口与前端错误拦截规范

| HTTP / 业务码 | `error.action` | 前端行为 |
| :--- | :--- | :--- |
| `401` | `login` | 当前有效令牌失效时清会话并发出 `his:expired`；迟到旧响应不得清除新令牌 |
| `403` | `forbidden` | 提示无权限、停止操作，保留登录态 |
| `409` | `refresh` | 刷新最新号源/队列/账单/库存供操作者核对，**禁止自动重放写请求** |
| `422` | `audit` | 逐条展示 `error.auditHits`（`reason`/`suggestion`/`drugs`），禁止支付或发药 |

## 4 三大核心创新点原理与实测证据

### 4.1 创新一：多项检查 DAG 智能调度引擎

构建医学前置依赖有向无环图，先执行 Kahn 拓扑环检测，再在搜索预算（50,000 步）内综合步行耗时、队列等待与最小前置间隔剪枝求解最优路线。默认 4 项检查从 **157 分钟降至 117 分钟（节省 40 分钟）**；将 CT 排队从 10 调至 25 时自动交换 CT 与 B 超顺序。

![多项检查 DAG 智能调度引擎流程图](diagrams/03_dag_scheduling_flow.png)

![四项检查 DAG 智能排程对比实测截图](../verification/o3/route.png)

### 4.2 创新二：毫秒级前置合理用药审方引擎

策略链动态加载 `drug_audit_rule`，依次校验 `ALLERGY`（阻断）、`INTERACTION`（阻断）、`DUPLICATE`（预警）、`OVERDOSE`（预警）。明确区分：独立预检 `POST /api/v1/audit/prescription` 返回 `200` 且**不落库、不累计拦截**；正式开方 `POST /api/v1/doctor/prescriptions` 命中 `BLOCK` 返回 **`422`、保留 `AUDIT_BLOCKED` 留痕、不生成账单、不进入药房队列**。

![前置合理用药审方规则引擎流程图](diagrams/04_prescription_audit_flow.png)

![医生页面前置审方阻断提示实测截图](../verification/o3/blocked.png)

### 4.3 创新三：双乐观锁并发防超卖与运营决策看板

- 号源与库存均使用数据库原生条件更新 `WHERE ... AND remain_quota > 0 AND version = #{version}` / `stock_qty >= #{qty} AND version = #{version}`；
- **并发实测（H2 与 MySQL 8.4.10 双通过）**：50 并发抢 1 号仅成功 1 次；20 并发扣 3 盒库存仅成功 3 次；20 并发发同单仅成功 1 次；多明细库存不足整单回滚至 `PAID` 并保留已付账单；
- **看板口径**：`revenue` 排除 `REFUNDED` 与 `todayTotal` 对账；`blocked` 一处方只计一次；拥堵 60/30 分钟分级；样本不足不出预测值。

## 5 全系统异常兜底与边界规则总表

| 异常场景 | 触发条件 | 落库状态 / 必须记录 | 状态码 | 前端行为 |
| :--- | :--- | :--- | :---: | :--- |
| 号源抢完 / 版本冲突 | `remain_quota<=0` 或 `version` 变更 | `doctor_schedule` 不变 | `409` | 刷新余号，禁止自动重放 |
| 未付退号 | `WAITING` 且账单 `UNPAID` | `CANCELLED`、回补号源、旧账单作废 | `200` | 旧账单移出待缴不可支付 |
| 已付退号 / 重复退号 | `WAITING` 且 `PAID` 或二次点击 | 仅首次回补、账单 `REFUNDED` | `200/409` | 不得二次回补号源 |
| 过敏红牌 / 配伍禁忌 | 正式开方命中 `BLOCK` | 保留 `AUDIT_BLOCKED`，无账单 | `422` | 逐条展示 `auditHits` |
| 重复用药 / 超量预警 | 命中 `WARN` | `audit_status=WARN`，生成 `RX` 单 | `200` | 展示警告，无需重提 |
| 过敏标签缺失 | `allergy_tags` 未采集 | 队列返回 `allergyTags: null` | `200` | 前端高亮「未采集」提醒补录 |
| 发药库存不足 | `stock_qty < qty` 或 `version` 冲突 | 整张回滚至 `PAID`，账单保留 | `409` | 刷新库存提示补货/退费 |
| 队列模拟 vs 试算 | `queueOverrides` 或 `simulate-queue` | 试算不写库；模拟不改写历史路线 | `200` | 旧单按 `SavedStep[]` 展示 |
| Token 失效 / 越权 | JWT 过期或角色越界 | 依 `sys_user.role/enabled` | `401/403` | `401` 清会话；`403` 留登录 |
| 档案未绑定 | `auth/me.patientId == null` | `patient_profile.user_id` 缺失 | `200` | 停止挂号，不用账号 `id` 顶替 |

## 6 6 人研发团队分工、白名单与冲刺验收

### 6.1 本分支验证与历史基线

- **H2 与隔离 MySQL 8.4.10 自动化回归**，两库各`50 项通过`（0 失败 / 0 错误 / 0 跳过）；
- **旧库增量迁移**在独立 MySQL 实例通过，迁移后共 16 张表，旧挂号记录保留 15.00 元挂号费，默认分诊级别为常规。
- **前端生产构建**：TypeScript 检查与 Vite 6 构建通过（2,307 个模块）；
- **原主干历史结果，单患者网页闭环**：全部通过，实收 `15.00 + 22.80 + 483.00 = 520.80 元` 与看板一致（医生端勾选序 `124→117 min` 省 `7 min`，调度演示序 `157→117 min` 省 `40 min`），阿奇霉素库存 `80→79` 盒；
- **文档交付状态**：八大实训交付文档（`01`–`08`）+ `00` 定稿方案 + `配套01`–`08` 已全部完成。

### 6.2 6 人研发团队分工与白名单

| 成员 | 专用分支 | 核心待完成与自检重点 | 允许修改路径白名单 |
| :--- | :--- | :--- | :--- |
| **李青原**（组长） | `feat/lqy-core-engine` | 契约维护、PR 审查、6 页面合入后 MySQL 回归与答辩总控 | `AGENTS.md`、`README.md`、`docs/*`、`common/`、`audit/`、`scheduling/`、`test/`、`api/`、`layouts/` |
| **付罗清** | `feat/fuluoqing-auth-patient` | 患者档案与历史页；核验 `patientId` 绑定、过敏标签改后重查、证件脱敏 | `module/auth/**`、`module/patient/**`、`pages/login/**`、`pages/patient/**` |
| **熊爽** | `feat/xiongshuang-resource-reg` | 科室排班与并发挂号页；核验退号幂等、旧账单作废与 `409` 刷新 | `module/resource/**`、`module/registration/**`、`pages/registration/**` |
| **熊梽巍** | `feat/xiongzhiwei-doctor-station` | 医生工作站页；核验打卡门禁、未付不入队、`null` 标签高亮、422 留痕 | `module/doctor/**`、`pages/doctor/**` |
| **龚宇瀚** | `feat/gongyuhan-billing-pharmacy` | 收费/药房/调度滑块页；核验整方回滚保账单、试算 vs 模拟队列 | `module/billing/**`、`module/pharmacy/**`、`pages/billing/**`、`pages/pharmacy/**`、`pages/scheduling/**` |
| **张扬** | `feat/zhangyang-analytics-demo` | 运营看板/预测/早高峰重置与 3 分钟彩排；核验排除 `REFUNDED` 与 7 日补零 | `module/analytics/**`、`pages/analytics/**` |

## 7 临床工作台 v1.2

### 7.1 从候诊到完诊

门诊服务队列显示已缴挂号费的候诊患者、医生当前接诊和当天完诊记录。平均等待按筛选诊室内候诊患者从签到到现在的分钟数计算。医生可以先查看候诊患者全景，核对风险、查看分诊建议并确认优先级，再叫号进入接诊。

![医生服务队列](../verification/o3/queue.png)

### 7.2 患者全景与草稿

打开患者全景，左侧按病历、体征、医嘱和时间轴组织信息。顶部常驻患者身份、过敏标签和最新测量值。点右侧图标打开医嘱篮、病历、体征、审方或智能助手。最小化保留本页草稿，关闭或离页会丢弃未保存内容。医生从费用页核对业务金额，患者和管理员可查结算账单。

![患者全景与停靠病历](../verification/o3/chart.png)

### 7.3 数据与安全边界

新增 patient_vital 表。patient_id 必填，reg_id 可空。挂号字段 triage_priority 默认 NORMAL，医生确认后可改为 PRIORITY 或 URGENT。辅助接口不写病历或处方，体征提示仅供教学。分诊与病历助手默认离线，可选模型只接收固定症状词。医生需要自行核对原始主诉、测量值和过敏史，填写诊断并复核草稿。

### 7.4 验收口径

本轮隔离 H2 中有四笔已缴挂号费，共 60.00 元。加上赵测试的处方费 22.80 元、检查费 483.00 元，看板与收费窗口均为 565.80 元。单名患者在空库完整演示为 520.80 元。两种演示口径相差三笔挂号费。详见[本轮验收](../verification/o3/README.md)。

![管理员运营指挥台](../verification/o3/analytics.png)
