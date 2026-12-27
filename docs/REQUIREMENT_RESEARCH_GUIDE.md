# SmartHIS 需求调研与角色建模实操手册

> 覆盖四步：**① 模拟窗口访谈 → ② 调研岗位干活 → ③ 需求分类与功能矩阵 → ④ 询问 AI 模拟对象**
> 数据基准：`docs/schema.sql` v1.0（13 组业务对象共 15 张物理表）、`docs/API_CONTRACT.md` v1.1、`docs/seed_demo.sql`（早高峰答辩种子数据）
> 修订说明：已修正权限矩阵中 `PATIENT` 受限写标识、解耦业务角色 `ADMIN` 与研发分工、统一严格 5 个业务角色口径，并明确 `allergyTags: null` 为前端高亮「未采集」提醒（不直接触发后端 422 阻断）。
> 定位：本文件是**调研方法与示例手册**，不修改权威契约；所有示例字段名、接口路径、错误码均与仓库现行契约一致。

---

## 1 四步之间的逻辑关系

| 步骤 | 输入 | 核心动作 | 产出物 | 对应文档章节 |
| :--- | :--- | :--- | :--- | :--- |
| ① 模拟窗口访谈 | 角色清单、窗口业务常识、种子数据 | 一人扮窗口人员、一人扮患者/医生，按剧本一问一答 + 异常追问 | 访谈记录表、原始需求条目、Open Issues | SRS「需求获取」 |
| ② 调研岗位干活 | 访谈结论、早高峰时间盒 | 按时间轴跟班观察「动作→输入→产出→落库」 | 岗位工作流、交接点、频次/耗时指标 | SRS「业务流程」「用户类」 |
| ③ 需求分类与功能矩阵 | ①②的全部条目 | 去重、分层、排优先级，映射角色×功能×表×接口 | 需求分类表、功能矩阵、角色职责、REQ 追踪表 | SRS「功能需求/非功能需求」、用例图 |
| ④ 询问 AI 模拟对象 | 角色 Persona + 契约文档 + 种子数据 | 让 AI 扮演虚拟受访者，输出「每天做什么/遇到什么异常/系统如何记录」，再交叉质询 | 异常清单、边界条件、字段级记录规范 | SRS「异常用例」「验收标准」 |

**收敛原则**：四条路径得到的所有信息最终统一编号为 `REQ-xxx`，并落到「来源 → 用例 → 数据表字段 → API → 验收标准」一条追踪链上，避免访谈里的一句话变成无法验证的口号。

---

## 2 模拟窗口访谈

### 2.1 适用场景与目的

真实医院难以进场、6 天冲刺无法安排正式跟班时，用**角色扮演式窗口访谈**低成本还原业务现场。它解决三个问题：

1. **拿说法**：搞清楚每个窗口「收什么单、做什么判断、交出什么结果」；
2. **挖异常**：正常流程人人会说，价值全在「排不上号、过敏没说清、钱收错了、药不够了」怎么处理；
3. **定边界**：识别哪些是一期必须落库的、哪些只是口头提醒（如住院、医保、真实支付一律不做）。

### 2.2 访谈对象与窗口剧本清单

| 窗口/场景 | 扮演角色（系统角色） | 访谈重点 | 必问探针（取自种子数据） |
| :--- | :--- | :--- | :--- |
| 建档 / 分诊台 | 分诊员/管理员（`ADMIN`） | 首次建档、过敏标签采集、证件脱敏、号源配置 | 「患者说不清有没有过敏史，系统怎么标？」 |
| 挂号收费窗口 | 收费员（`CASHIER`） | 选科室→选排班→扣号源→收挂号费→退号 | 「3 号排班只剩 1 个号，两个人同时点挂号谁拿到？」 |
| 医生诊室 | 医生（`DOCTOR`） | 打卡、叫号、病历、开方审方、开检查单 | 「赵测试青霉素过敏却开了阿莫西林，系统拦不拦？」 |
| 综合收费窗口 | 收费员（`CASHIER`） | 分阶段结算（挂号/处方/检查）、退款、日结 | 「处方被红牌阻断后，会不会误生成缴费单？」 |
| 检查室排程联动 | 系统内无独立分导角色，由 `ADMIN`/`DOCTOR`/`CASHIER` 操作队列模拟 | 空腹优先、排队人数变化、路线重排 | 「CT 排队从 10 人涨到 25 人，顺序还一样吗？」 |
| 药房发药窗口 | 药师（`PHARMACIST`） | 核方、发药扣库存、低库存补货 | 「布洛芬只剩 3 盒，一张处方要 2 盒，两张同时发怎么办？」 |
| 患者视角 | 患者（`PATIENT`） | 挂号、缴费、看路线、取药、查历史 | 「我改了过敏标签后，医生那边旧处方还能用吗？」 |

### 2.3 访谈准备：提纲、记录表、时间盒

**时间盒**：每窗口 15–20 分钟（开场 2 min + 主流程 6 min + 异常追问 8 min + 复述确认 3 min），2 人一组（1 访问员、1 记录员），可轮换扮演。

**访谈提纲（四段式）**

1. **开场定调**：「我们只做门诊，不做住院和医保；请按昨天早高峰真实发生的事讲，不要讲理想流程。」
2. **主流程追问**：「从第一位病人到窗口到最后离开，你点了哪几步？每一步屏幕上必须有哪几个字段？」
3. **异常深挖（三问法）**：
   - 做过几次？「早高峰一小时大概重复多少次？」
   - 做错会怎样？「如果漏填/点错/重复点，后面谁会发现、怎么补救？」
   - 系统不记会怎样？「这件事如果不落库，日结、追责或下次就诊会出什么问题？」
4. **复述确认**：把整理出的「正常流 + 异常流 + 需落库字段」念回给受访者确认，标注「已确认 / 待确认」。

**访谈记录表模板**

| 编号 | 窗口/角色 | 触发条件 | 操作步骤 | 系统必须记录（表.字段） | 异常与处理 | 对应接口 | 优先级 | 状态 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| INT-01 | 挂号收费 | 患者选排班挂号 | 查余号→扣号→生成挂号单与待缴单 | `doctor_schedule.remain_quota/version`、`registration.reg_no/queue_number`、`billing_record(biz_type=REG,status=UNPAID)` | 余号 0 或版本冲突 → 409 刷新，不自动重放 | `POST /api/v1/registrations` | P0 | 已确认 |

### 2.4 访谈脚本示例（可直接照着演）

**脚本 A · 挂号收费窗口（收费员王慧 × 患者赵测试）**

> **访问员**：王慧老师，早上 8 点第一位病人到窗口，您第一件事做什么？
> **收费员**：先问有没有就诊卡。没有就建档，姓名、性别、手机号，**尤其要问过敏史**，写进过敏标签；有卡就按姓名或卡号检索档案。
> **追问**：如果患者说「我不记得有没有过敏」呢？
> **收费员**：不能当成「无过敏」！得留空并在备注里写「未采集」，医生开方时看到标签为空要重新核对；不能让系统默认安全。
> **追问**：选好心内科李清岚医生上午的号，但只剩 1 个号，同时另一个窗口也在挂，怎么办？
> **收费员**：系统得帮我拦住，不能两个人都成功。谁先扣到余号谁拿，另一个提示「号源已变更，请刷新」。我这边绝不手动改余号。
> **追问**：挂完号患者说「不看了」，还没缴费呢？
> **收费员**：退号，把号源加回去，那条未缴账单作废不能再付；**只能退一次**，重复点不能把号加两回。

**脚本 B · 医生诊室（张明远医生 × 访问员）**

> **访问员**：张医生，上班第一件事？
> **医生**：打卡 `ON_DUTY`，看今日完诊数、已付待诊数和自己排班的余号。没打卡不能叫号。
> **追问**：叫号后患者说青霉素过敏，但您想开阿莫西林？
> **医生**：开方提交那一瞬间系统必须红牌拦下来，返回 422，告诉我命中哪条规则、为什么、建议换什么药（如阿奇霉素），并且**不能生成缴费单**；这张阻断记录要留痕用于统计拦截次数。
> **追问**：如果患者档案里过敏标签是空的呢？
> **医生**：队列里要能看出 `allergyTags: null` 高亮为「未采集」，等于「未确认」而不是「无过敏」（后端不直接 422 阻断），我得当面再问一遍并补录后重新审方。
> **追问**：一次开了空腹抽血、腹部 B 超、胸部 CT、心电图，先做哪个？
> **医生**：不能按我开单的随意顺序。系统要按医学前置约束（空腹抽血在最前）、各检查室实时排队人数 × 平均耗时、楼层步行时间算一条最省时的路线，并告诉我比传统顺序省了多少分钟、每一步为什么这么排。

**脚本 C · 药房发药窗口（药师陈安 × 访问员）**

> **访问员**：陈老师，患者拿着已缴费处方来取药，您核什么？
> **药师**：先扫处方看状态是不是 `PAID`，核患者、药品、数量和审方结果，确认发药后系统按明细逐项扣库存。
> **追问**：布洛芬安全库存 15，现在只剩 3 盒，前面两张处方各要 2 盒同时发？
> **药师**：只能成功一单，另一单提示库存不足 409 并整张回滚——**不能出现扣了一盒药、另一盒没扣的半张处方**；已收的钱先留着，等补货或退费处理。
> **追问**：发完药之后系统还要记什么？
> **药师**：记发药人 `dispensed_by` 和发药时间 `dispensed_at`，处方状态改 `DISPENSED`，患者历史档案里要能查到这次处方和发药记录。

### 2.5 访谈记录 → 需求条目转换

| 访谈原话 | 转换后的需求 | REQ-ID | 验收点 |
| :--- | :--- | :--- | :--- |
| 「不能两个人都拿到最后一个号」 | 挂号必须对 `doctor_schedule` 做 `version` 乐观锁 + 事务 | REQ-REG-02 | 50 并发抢 1 个号，成功数 = 1，余号 = 0，无超卖 |
| 「过敏不能当无过敏」 | 过敏标签缺失时队列返回 `allergyTags: null`，前端高亮标注「未采集」提醒医生当面核对并补录（不展示为「无过敏」，后端不因标签为空直接 422 拦截） | REQ-DOC-04 | 标签为空的患者在医生队列显示「未采集」，医生补录后重新审方 |
| 「红牌后不能出缴费单」 | 正式开方重新审方；`BLOCK` 返回 422 + `AUDIT_BLOCKED`，不生成账单 | REQ-AUD-01 | `POST /doctor/prescriptions` 422 且 `billing_record` 无新增 |
| 「不能扣半张处方」 | 发药按明细事务扣减，任一失败整体回滚至 `PAID` | REQ-PHA-02 | 库存不足时 `stock_qty`/`version` 与发药前一致 |

### 2.6 防坑清单

- ❌ 别问「您希望系统加什么功能」→ 会诱导受访者编需求；✅ 问「昨天最后一个病人你是怎么处理的」。
- ❌ 别把「想要」当「必须」→ 用频次 + 风险（是否导致医疗安全/账目错误）定 P0/P1。
- ❌ 别只录正常流 → 至少为每个窗口录 3 条异常流。
- ❌ 别在访谈里承诺一期范围外功能（住院、真实医保、物联网、区块链）→ 统一记入「二期 backlog」。

---

## 3 调研岗位干活（跟班观察法）

### 3.1 七列观察法

跟班时按固定七列记录，不凭记忆补写：**时间 | 动作 | 输入（看到/拿到的东西）| 产出（交出什么）| 落库表.字段 | 耗时/频次 | 异常与补救**。

### 3.2 五角色早高峰一日工作流（08:00–12:00 时间轴）

| 时段 | `ADMIN` 管理员/分诊 | `CASHIER` 收费窗口 | `DOCTOR` 医生 | `PHARMACIST` 药师 | `PATIENT` 患者 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 08:00 开诊前 | 维护科室与排班/号源，创建员工账号，一键重置早高峰演示数据 | 打开待缴列表、核对昨日日结 | 打卡 `ON_DUTY`，看今日完诊/待诊/余号 | 盘点库存，关注 `stock_qty <= safety_stock` 的药品（如布洛芬） | 登录/注册，核对本人档案与过敏标签 |
| 08:00–09:00 高峰 | 盯 `dept-congestion` 拥堵看板，必要时模拟调整检查室排队人数 | 高频建档、挂号扣号、收挂号费；退号与回滚 | 叫号→问诊→写病历→开方（审方）→开检查单（DAG 路线）→完诊 | 收已付处方队列，核方发药扣库存 | 挂号→缴费→按智能路线做检查 |
| 09:00–11:00 | 处理过敏标签更正、账号停用、排班补号 | 收处方费、检查费；退号/退款；对账 | 连续接诊；遇 `422` 调整处方；遇 `409` 刷新队列 | 发药；低库存补货；库存不足拦截并回滚 | 依次检查（空腹采血→B 超/CT/心电图）→缴费→取药 |
| 11:00–12:00 收尾 | 查 `overview` 与 `daily-revenue`，核对拦截数与平均省时 | 打印/核对当日收费汇总，与看板 `revenue` 对账 | 完诊归档，确认无遗留 `IN_CONSULT` 挂号 | 复点库存、处理未发药积压 | 在「历史就诊」查看病历、处方与检查单归档 |

### 3.3 岗位干活清单与系统映射

#### 3.3.1 `ADMIN` 管理员 / 分诊台
| 高频动作 | 频次 | 必须记录 | 对应接口 | 主要异常 |
| :--- | :--- | :--- | :--- | :--- |
| 创建/维护科室排队与空间属性 | 低 | `department.floor_no/zone_index/avg_service_minutes/current_queue_count` | `POST /api/v1/departments` | 排队人数限制 0–10000 |
| 创建医生排班与号源 | 每日 | `doctor_schedule(doctor_id,dept_id,work_date,time_slot,total_quota,reg_fee,version)` | `POST /api/v1/schedules` | 同医生同日同时段重复排班（唯一键冲突） |
| 新增医护/收费/药房账号 | 低 | `sys_user(username,password_hash,role,dept_id,enabled)` | `POST /api/v1/admin/users` | 账号重复、弱密码 |
| 模拟调整检查室排队（答辩剧场） | 演示时 | 仅改 `department.current_queue_count`，**不改写历史路线** | `POST /api/v1/scheduling/simulate-queue` | 非启用检查室不可改 |
| 重置早高峰数据 | 演示时 | 只恢复种子队列、3 号排班余量、布洛芬库存；**保留业务记录，不重设过敏标签/排班日期** | `POST /api/v1/demo/reset-rush-hour` | 连续演示需按前后增量核账 |
| 查看运营看板 | 每日 | 实时聚合，非新增表 | `GET /api/v1/analytics/overview`、`/dept-congestion`、`/daily-revenue` | 预测样本不足时不出预测值 |

#### 3.3.2 `CASHIER` 挂号 / 收费窗口
| 高频动作 | 频次 | 必须记录 | 对应接口 | 主要异常 |
| :--- | :--- | :--- | :--- | :--- |
| 检索/新建患者档案（含过敏标签） | 高 | `patient_profile(patient_no,name,gender,phone,id_card_masked,allergy_tags,emergency_note)` | `GET/POST /api/v1/patients` | 权限边界：可检索与建档，**不可读详情、不可改档案、不可读历史**；证件号必须脱敏 |
| 并发挂号 | 极高 | `doctor_schedule.remain_quota/version`、`registration(reg_no,queue_number,status=WAITING)`、`billing_record(REG/UNPAID)` | `POST /api/v1/registrations` | 余号 0 或乐观锁冲突 → 409，刷新后重选 |
| 收挂号费 | 高 | `billing_record(status=PAID,pay_method,paid_at,cashier_id)` | `POST /api/v1/billing/{billId}/pay` | 未支付挂号医生看不到待诊；旧账单不可支付 |
| 收处方费 / 检查费 | 高 | `prescription.status=PAID`、`exam_order.status=SCHEDULED` | 同上 | 被 `422` 阻断的处方无账单，不可支付 |
| 退号（未付/已付） | 中 | `registration.status=CANCELLED`、号源回补、`billing_record.status=REFUNDED` | `POST /api/v1/registrations/{id}/cancel` | 仅待诊可退；重复退号不得二次回补号源 |

#### 3.3.3 `DOCTOR` 医生工作站
| 高频动作 | 频次 | 必须记录 | 对应接口 | 主要异常 |
| :--- | :--- | :--- | :--- | :--- |
| 上下班/暂停接诊打卡 | 每日 | `sys_user.on_duty_status`（`ON_DUTY/PAUSED/OFF_DUTY`） | `POST /api/v1/doctor/duty-status` | 非 `ON_DUTY` 不可叫号 |
| 查看待诊队列与余号 | 高频 | 队列返回 `patientName`、`allergyTags`（缺失为 `null`，不等于「无过敏」）；不含电话/证件 | `GET /api/v1/doctor/queue`、`/summary` | 未缴挂号费不进入队列 |
| 叫号 | 每人次 | `registration.status=IN_CONSULT`、`consult_start` | `POST /api/v1/doctor/registrations/{regId}/call` | 重复叫号、非本人排班 |
| 写电子病历 | 每人次 | `medical_record(chief_complaint,present_illness,diagnosis,advice)` | `POST /api/v1/doctor/records` | `reg_id` 唯一，重复提交为更新 |
| 开处方（前置审方） | 高频 | `prescription(audit_status,audit_summary,status)`、`prescription_item`、`billing_record(RX)` | `POST /api/v1/doctor/prescriptions` | `BLOCK` → HTTP 422 + `AUDIT_BLOCKED`，不生成账单；`WARN` 放行，无需二次提交 |
| 开多项检查单（DAG 调度） | 中 | `exam_order(naive_minutes,optimized_minutes,saved_minutes)`、`exam_schedule_plan(step_order,queue_ahead,walk_minutes,wait_minutes,reason)`、`billing_record(EXAM)` | `POST /api/v1/doctor/exam-orders` | 使用当前数据库队列；已保存路线按 `stepOrder` 返回，不重新计算 |
| 完诊 | 每人次 | `registration.status=COMPLETED`、`consult_end` | `POST /api/v1/doctor/registrations/{regId}/finish` | 仍有未处理处方/检查时提示确认 |

#### 3.3.4 `PHARMACIST` 药房发药窗口
| 高频动作 | 频次 | 必须记录 | 对应接口 | 主要异常 |
| :--- | :--- | :--- | :--- | :--- |
| 查看药品与库存预警 | 每日多次 | `drug(stock_qty,safety_stock,version)`；`stock_qty <= safety_stock` 标低库存 | `GET /api/v1/pharmacy/drugs` | 停用药品不参与发药 |
| 补货 / 新增药品 | 中 | `drug(stock_qty,version+1,price,max_single_dose)` | `POST /api/v1/pharmacy/drugs` | 修改同记录需带最新版本号 |
| 待发药队列核方 | 高 | 只含 `PAID` 处方；核 `audit_status` 与患者过敏标签 | `GET /api/v1/pharmacy/prescriptions/pending` | `AUDIT_BLOCKED` 处方绝不出现在队列 |
| 确认发药扣库存 | 极高 | `drug.stock_qty/version`、`prescription.status=DISPENSED/dispensed_by/dispensed_at` | `POST /api/v1/pharmacy/prescriptions/{rxId}/dispense` | 任一明细库存不足 → 整张回滚至 `PAID`，所有明细库存恢复，已付账单保留，返 409 |

#### 3.3.5 `PATIENT` 患者
| 高频动作 | 频次 | 必须记录 | 对应接口 | 主要异常 |
| :--- | :--- | :--- | :--- | :--- |
| 自助注册/登录 | 首次 | `sys_user(role=PATIENT)` 与 `patient_profile.user_id` 绑定 | `POST /api/v1/auth/register`、`/auth/login` | 未绑定档案时提示核对，**绝不能用账号 ID 代替 `patientId`** |
| 维护本人档案与过敏标签 | 按需 | `patient_profile.allergy_tags`（中英文逗号分隔，空串清空） | `GET/PUT /api/v1/patients/{id}` | 保存后须重新查询队列并重新审方，不能沿用旧结果 |
| 挂号、查看我的挂号 | 高 | `registration`、`billing_record` | `POST /api/v1/registrations`、`GET /api/v1/registrations/my` | 只能操作本人档案 |
| 缴费 | 高 | `billing_record(pay_method=MOCK_*)` | `POST /api/v1/billing/{billId}/pay` | 仅模拟支付，无真实网关 |
| 查看检查路线、取药 | 中 | 只读 `exam_schedule_plan`（按 `stepOrder`）、处方状态 | `GET /api/v1/scheduling/exam-orders/{orderId}` | 只看本人订单 |
| 查看历史就诊归档 | 按需 | 只读 `medical_record`、`prescription`、`exam_order` | `GET /api/v1/patients/{id}/history` | 无权限看他人历史 |

### 3.4 岗位交接点与数据血缘

```
建档(CASHIER/ADMIN) ──> patient_profile ──> 医生队列(allergyTags) ──> 审方引擎
挂号(CASHIER/PATIENT) ─> doctor_schedule(乐观锁) + registration(WAITING) + billing(REG/UNPAID)
缴费(CASHIER/PATIENT) ─> billing(PAID) ──> 解锁医生待诊队列
接诊(DOCTOR) ─────────> medical_record + prescription(先审方) + exam_order(DAG 路线) + 两张待付账单
缴费(CASHIER/PATIENT) ─> prescription(PAID) / exam_order(SCHEDULED)
发药(PHARMACIST) ─────> drug(乐观锁扣减) + prescription(DISPENSED)
归档查询(DOCTOR/PATIENT/ADMIN) <── 以上全部按 patient_id / reg_id 串联
```

**关键交接规则**：每一跳都以「上游状态流转 + 下游可见性」定义，例如「挂号生成未付单 → 支付后医生才看得到待诊」「处方 `BLOCK` → 不生成账单 → 药房无待发药」，这些正是接口契约和前端错误处理的依据。

### 3.5 从观察到需求

| 观察事实 | 转成的需求类型 | 示例 |
| :--- | :--- | :--- |
| 收费窗口早高峰 1 小时约 40 人次挂号 | 非功能·性能 | 50 并发抢号测试无超卖、无死锁，响应可接受 |
| 医生每次开方都要核对过敏 | 功能·规则 | 提交瞬间毫秒级前置审方，命中 `BLOCK` 返回 422 |
| 患者跨楼层做 4 项检查常往返 | 功能·创新 | DAG 调度输出 `naiveOrder` vs `optimizedOrder` 与 `savedMinutes` |
| 日结需与看板金额一致 | 数据口径 | `revenue` 按 `paid_at` 当日实收且状态 `PAID`，排除 `REFUNDED` |

---

## 4 需求分类、功能矩阵与角色职责

### 4.1 需求分类（四维度）

**维度一：按性质**

| 类别 | 内容 | 例子 |
| :--- | :--- | :--- |
| 业务需求 | 组织目标与业务规则 | 门诊全闭环可 3 分钟现场演示；过敏史红牌零放行；号源/库存零超卖 |
| 功能需求 | 具体可测的操作 | 建档、排班、并发挂号、叫号、病历、开方、智能排程、收费、发药、看板、演示重置 |
| 非功能需求 | 质量属性 | 审方毫秒级；事务 + `version` 乐观锁；JWT 无状态 + BCrypt + 证件脱敏；统一 `{code,message,data,timestamp}`；H2 test profile 零外部依赖 `mvnw test` |
| 设计约束 | 不可协商的边界 | Java 21 + Spring Boot 4 + MyBatis-Plus Spring Boot 4 starter；React 19 + TS5 + Vite6 + Tailwind v4；模块化单体；洁净浅色临床风 |

**维度二：按优先级（一期 6 天）**

- **P0（闭环必通）**：登录 RBAC、患者建档与过敏标签、排班号源、并发挂号与退号、收费结算、医生打卡/队列/病历/开方/开检查单、发药扣库存、历史归档。
- **P1（创新与演示）**：前置审方四类规则、DAG 智能调度与省时对比、排队模拟联动、运营看板三图、一键重置早高峰数据、JUnit 并发测试。
- **P2（明确不做，写进二期 backlog）**：住院病房、后勤物资、远程转诊、物联网硬件、区块链病历、真实医保/支付网关、微服务拆分。

**维度三：按来源**：窗口访谈 / 岗位跟班 / 医疗安全与隐私合规 / 创新点与答辩诉求。
**维度四：按对象**：角色权限需求 / 数据字段需求 / 接口契约需求 / 界面交互需求（如 401 清会话、403 止操作、409 刷新、422 逐条展示 `auditHits`）。

### 4.2 角色 × 功能矩阵

图例：**● 主责（可执行写操作）｜◐ 参与/受限写｜○ 只读｜— 无权限**

| 功能域 \ 角色 | `ADMIN` | `DOCTOR` | `CASHIER` | `PHARMACIST` | `PATIENT` |
| :--- | :---: | :---: | :---: | :---: | :---: |
| 登录 / 查看本人信息 | ● | ● | ● | ● | ● |
| 用户列表 / 新增员工账号 | ● | — | — | — | — |
| 患者档案检索与建档 | ● | ● | ● | — | — |
| 患者档案详情 / 修改 / 历史 | ● | ● | — | — | ◐ 仅本人 |
| 科室 / 排班 / 号源配置 | ● | — | — | — | — |
| 查询科室与排班余号 | ○ | ○ | ○ | ○ | ○ |
| 挂号 / 退号 | ● | — | ● | — | ◐ 仅本人 |
| 我的挂号单 | — | — | — | — | ○ |
| 医生打卡 / 接诊队列 / 叫号 | — | ● | — | — | — |
| 电子病历 | ○ | ● | — | — | ○ 历史 |
| 前置审方预检 `/audit/prescription` | ● | ● | — | ● | — |
| 开具处方（强制审方、422 阻断） | — | ● | — | — | — |
| 开具检查单 / DAG 智能排程 | — | ● | — | — | — |
| 查看已保存检查路线 | ○ | ○ | ○ | ○ | ○ 仅本人 |
| 待缴查询 / 缴费 / 缴费记录 | ● | — | ● | — | ◐ 仅本人 |
| 药品目录 / 补货 | ● | ○ | — | ● | — |
| 待发药队列 / 确认发药扣库存 | ● | — | — | ● | — |
| 模拟检查室排队人数 | ● | ● | ● | — | — |
| 运营看板 overview / congestion | ● | ● | — | — | — |
| 7 日账单趋势 daily-revenue | ● | — | — | — | — |
| 一键重置早高峰演示数据 | ● | — | — | — | — |

> 权限以 `docs/API_CONTRACT.md` 各接口「权限」列为准；表中「○」表示接口允许查看，前端仍按角色显示菜单。

### 4.3 每个职位角色干什么

#### 4.3.1 `ADMIN` 系统管理员 / 分诊总控
- **定位**：资源与秩序的配置者、演示剧场的总导演。
- **职责**：① 维护科室空间属性与实时排队人数；② 创建医生排班与号源池；③ 创建/启停员工账号；④ 监控拥堵与营收看板、核对口径；⑤ 一键重置早高峰演示数据。
- **能写**：`sys_user`、`department`、`doctor_schedule`、演示队列与库存重置。
- **不能做**：不代医生写病历/开处方，不代药师发药。

#### 4.3.2 `CASHIER` 挂号收费员
- **定位**：门诊资金与号源的入口闸门。
- **职责**：① 检索/新建患者档案并采集过敏标签（可建档、**不可改详情与读历史**）；② 并发挂号与退号回滚；③ 分阶段收挂号费、处方费、检查费（模拟支付）；④ 退号退款；⑤ 当日收费汇总与看板 `revenue` 对账。
- **关键约束**：证件脱敏、不能手动改 `remain_quota`、重复退号不二次回补、旧账单不可支付。

#### 4.3.3 `DOCTOR` 接诊医生
- **定位**：临床决策与处方/检查单的责任主体。
- **职责**：① 上下班打卡 `ON_DUTY`；② 查看余号与已付待诊队列（识别过敏标签缺失）；③ 叫号、写病历；④ 开处方并接受毫秒级前置审方（`BLOCK` 必须改方，`WARN` 确认后放行）；⑤ 开多项检查单并采用 DAG 推荐路线；⑥ 完诊归档。
- **关键约束**：未打卡不可叫号；未缴费挂号不可接诊；队列不含电话/证件；过敏标签为空 ≠ 无过敏。

#### 4.3.4 `PHARMACIST` 发药药师
- **定位**：用药安全的最后一道防线与库存守门人。
- **职责**：① 核对待发药 `PAID` 处方（患者、药品、审方结果、过敏标签）；② 确认发药并按明细乐观锁扣库存；③ 低库存预警与补货；④ 库存不足时整单回滚、保留已付账单，等待补货或退费。
- **关键约束**：已 `AUDIT_BLOCKED` 处方不得支付/发药；不得出现半张处方扣减。

#### 4.3.5 `PATIENT` 患者
- **定位**：服务对象的自助参与者。
- **职责**：① 注册登录、绑定本人档案；② 维护本人过敏标签与基本信息；③ 选科室/排班挂号与退号；④ 缴费；⑤ 按智能路线依次完成检查；⑥ 查看本人历史就诊、病历、处方与检查单。
- **关键约束**：只能读写本人档案与订单；`patientId` 缺失时停止挂号，不得用账号 `id` 顶替。

> 说明：以上为系统内的 5 个医院业务岗位；6 人研发团队的具体分支与分工见仓库 [README.md](../README.md) 及各分支 `TASK_ASSIGNMENT.md`。

### 4.4 需求追踪矩阵样例

| REQ-ID | 来源 | 用例 | 数据表 | API | 验收标准 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| REQ-REG-02 | 访谈 INT-01 / 跟班 | 并发挂号 | `doctor_schedule`、`registration`、`billing_record` | `POST /registrations` | 50 并发抢 1 号成功 1 次，余号 0，无超卖 |
| REQ-AUD-01 | 访谈 INT-03 | 过敏红牌拦截 | `patient_profile`、`drug_audit_rule`、`prescription` | `POST /doctor/prescriptions` | 赵测试开阿莫西林返回 422 + `ALLERGY` 明细，不生成账单 |
| REQ-SCH-01 | 跟班 / 探针 | 多项检查智能排程 | `exam_item`、`exam_dependency`、`exam_schedule_plan` | `POST /scheduling/optimize` | 四项默认检查 157 min → 117 min，省 40 min；CT 队列 10→25 时 CT/B 超顺序交换 |
| REQ-PHA-02 | 访谈 INT-05 | 发药扣库存 | `drug`、`prescription` | `POST /pharmacy/prescriptions/{rxId}/dispense` | 布洛芬库存 3 时两张各 2 盒并发，仅 1 单成功，失败单回滚至 `PAID` |
| REQ-ANA-01 | 看板口径核对 | 每日账单汇总 | `billing_record` | `GET /analytics/daily-revenue` | 与 `todayTotal` 一致，排除 `REFUNDED`，按 REG/RX/EXAM 分组 |

---

## 5 询问 AI：模拟对象的三段式提问

### 5.1 方法论

让 AI 扮演**虚拟受访者**而不是「需求分析师」，核心是三段式输出约束 + 交叉验证：

1. **Persona 注入**：角色名、当日时段、权限边界、种子数据（如赵测试青霉素过敏、3 号排班仅 1 号、布洛芬库存 3）、强约束「只能引用 schema.sql 现有字段和 API_CONTRACT.md 现有路径」。
2. **三段式提问**：`每天做什么` / `遇到什么异常` / `需要系统如何记录`（每段都要落到字段、状态和错误码）。
3. **探针追问 & 多角色交叉**：把 A 角色的回答喂给 B 角色质询（如把医生回答给药师看，检查「阻断处方会不会被发药」），找出口径冲突。
4. **防幻觉校验**：AI 输出逐条对照权威文档，凡出现「住院号 / 医保结算 / 真实身份证 / 不存在的表字段」一律剔除。

### 5.2 可直接复制的 3 个 Prompt 模板

**模板 A · 单角色虚拟受访者（最常用）**

```text
你现在扮演 SmartHIS 门诊系统的【角色：{DOCTOR / CASHIER / PHARMACIST / ADMIN / PATIENT}】，
姓名：{张明远医生 / 王慧收费员 / 陈安药师 / 系统管理员 / 赵测试}，时段：早高峰 08:00-12:00。

请严格依据我提供的三份权威文件回答（附 docs/schema.sql、docs/API_CONTRACT.md、docs/seed_demo.sql），
只讨论一期门诊范围，禁止提及住院、医保、真实支付、物联网或不存在的表字段。

按以下三段输出：
1. 每天做什么：按时间顺序列出 5-8 个动作，每个动作写「触发条件 → 操作 → 产出单据/状态」；
2. 遇到什么异常：至少列出 5 种真实异常，写清触发条件、业务后果、当前人工补救方式；
3. 需要系统如何记录：对每条异常给出「表名.字段 + 状态流转 + HTTP/业务码 + 前端提示 + 对应 API」，
   并说明哪些数据必须留痕用于追责或日结对账。

输出用 Markdown 表格，字段名必须与 schema.sql 逐字一致，接口路径必须与 API_CONTRACT.md 逐字一致。
不确定之处标注【待人工确认】，不要编造。
```

**模板 B · 多角色对抗式访谈（挖需求冲突）**

```text
依次扮演 SmartHIS 的收费员王慧、医生张明远、药师陈安、患者赵测试，
围绕同一场景「赵测试（青霉素过敏）挂号后，医生开了阿莫西林，随后去缴费并取药」，
每人从自己的岗位视角回答：我能看到什么、我不能看到什么、我这一步最怕什么异常、系统必须给我什么提示。
最后汇总一张「跨角色口径冲突表」，指出信息在哪个交接点丢失或权限过宽/过严，并给出修正建议。
依据 docs/schema.sql 与 docs/API_CONTRACT.md，禁止编造字段与接口。
```

**模板 C · 答辩评委反向质询（查遗漏边界）**

```text
你是 SmartHIS 项目的答辩评委兼医院信息科主任。基于 docs/API_CONTRACT.md 与 docs/schema.sql，
针对「并发挂号防超卖、前置审方拦截、DAG 智能检查调度、发药乐观锁扣库存、运营看板口径」
提出 10 个最容易被学生忽略的边界问题（例如：未采集过敏史算不算安全？409 后前端能不能自动重试？
退号后旧账单能否支付？队列模拟会不会改写历史路线？看板 revenue 与收费记录对不上怎么办？）。
每题给出「正确口径」和「常见错误答法」，只依据现有文档，不引入一期外功能。
```

### 5.3 模拟输出样例 1 · 医生「张明远」（模板 A 实跑示范）

**① 每天做什么**

| 时段 | 动作 | 触发条件 | 产出/状态 |
| :--- | :--- | :--- | :--- |
| 08:00 | 打卡上班 | 到诊室 | `sys_user.on_duty_status=ON_DUTY` |
| 08:05 | 看工作台概览 | 开诊前 | `completed` / `waiting` / `remainQuota` |
| 08:10 | 查看待诊队列 | 有已付挂号 | `DoctorQueueItem[]`（含 `patientName`、`allergyTags`） |
| 08:15 | 叫号 | 患者签到且已缴费 | `registration.status=IN_CONSULT`、`consult_start` |
| 08:18 | 问诊并保存病历 | 完成问诊 | `medical_record(chief_complaint,diagnosis,advice)` |
| 08:22 | 开处方并审方 | 需药物治疗 | `prescription(audit_status=PASS/WARN)` 或 `AUDIT_BLOCKED` + `RX` 待付单 |
| 08:25 | 开检查单并看路线 | 需医技检查 | `exam_order(naive_minutes,optimized_minutes,saved_minutes)` + `exam_schedule_plan` + `EXAM` 待付单 |
| 08:28 | 完诊 | 处置结束 | `registration.status=COMPLETED`、`consult_end` |

**② 遇到什么异常**

| 异常 | 触发条件 | 业务后果 | 人工补救 |
| :--- | :--- | :--- | :--- |
| 过敏红牌 | 赵测试（`allergy_tags=青霉素`）开阿莫西林（`AMOX_500`/青霉素类） | 严重用药安全事故 | 改开阿奇霉素等大环内酯类 |
| 配伍禁忌 | 林远航开华法林 + 阿司匹林 | 消化道大出血风险 | 避免联用，必要时请心内科/临床药师评估 |
| 重复用药 / 超量 | 同开两种解热镇痛药，或数量超 `drug.max_single_dose` | 不良反应风险 | 确认是否保留单药、复核疗程剂量 |
| 过敏标签缺失 | 队列 `allergyTags=null` | 无法判断安全，不能视为「无过敏」 | 当面询问并请窗口补录，保存后重新审方 |
| 未打卡 / 未缴费 | `on_duty_status≠ON_DUTY` 或挂号费 `UNPAID` | 无法叫号，队列不可见 | 先打卡 / 引导患者先缴挂号费 |
| 并发冲突 | 排班/库存被他人改动 | 旧数据失效 | 刷新后重新确认，不盲目重放写请求 |

**③ 需要系统如何记录**

| 异常 | 落库字段 / 状态 | HTTP/业务码 | 前端行为 | 对应 API |
| :--- | :--- | :--- | :--- | :--- |
| 过敏/配伍阻断 | 预检 200 仅返回 `status/hits/elapsedMs` **不落库**；正式开方保留 `prescription.status=AUDIT_BLOCKED`、`audit_status=BLOCK`、`audit_summary`，**不生成账单** | `422` | 逐条展示 `reason/suggestion/drugs`，禁止支付或发药 | `POST /audit/prescription`（预检）、`POST /doctor/prescriptions`（正式） |
| 重复/超量预警 | `prescription.audit_status=WARN`，正常生成 `RX/PENDING_PAY` | `200` | 展示警告，医生确认后无需二次提交 | `POST /doctor/prescriptions` |
| 队列 `null` 标签 | `patient_profile.allergy_tags` 不自动填「无」；队列返回 `null` | `200` | 高亮「未采集」，提醒当面核对 | `GET /doctor/queue` |
| 并发冲突 | 依赖 `doctor_schedule.version` / `drug.version` 乐观锁 | `409` | 重新拉取号源/库存/队列，**禁止自动重放写请求** | 对应写接口统一 |

### 5.4 模拟输出样例 2 · 药师「陈安」（模板 A 实跑示范）

**① 每天做什么**：查低库存药品（`stock_qty <= safety_stock`，如布洛芬 3 ≤ 15）→ 查 `GET /pharmacy/prescriptions/pending` 待发药队列 → 核处方状态 `PAID` 与 `audit_status`、核患者过敏标签 → `POST /pharmacy/prescriptions/{rxId}/dispense` 发药扣库存 → 补货录入 → 日末盘点。

**② 遇到什么异常**

| 异常 | 触发条件 | 业务后果 | 人工补救 |
| :--- | :--- | :--- | :--- |
| 库存不足 / 并发超卖 | 布洛芬仅 3 盒，两张各 2 盒同时发；或 `version` 被并发修改 | 否则出现负库存、先到者拿不到药 | 拒绝超量单，提示补货或退费 |
| 明细部分失败 | 一张处方含多药，其中一药库存不足 | 不能只扣一半 | 整张回滚，所有明细库存恢复 |
| 阻断处方混入 | `AUDIT_BLOCKED` 处方被误传发药 | 医疗安全事故 | 系统层拒绝，此单不进待发药队列 |
| 过敏标签后改 | 患者发药前更正过敏标签 | 已开出处方可能不再安全 | 重新审方，必要时拦截发药 |
| 账单与发药不一致 | 已付但发药失败 | 患者已付款 | 保留 `PAID` 账单，走补货发药或退款流程 |

**③ 需要系统如何记录**：`drug(stock_qty, version)` 乐观锁更新 `WHERE id=? AND stock>=? AND version=?`，影响行数 0 → 409；`prescription.status=DISPENSED`、`dispensed_by`、`dispensed_at`；失败时整张回滚至 `PAID`，`billing_record` 已支付记录保留；`GET /pharmacy/drugs` 输出低库存预警标识。

### 5.5 异常 → 系统记录总表（跨角色收敛）

| 异常场景 | 触发条件 | 必须记录 | 状态/错误码 | 界面行为 |
| :--- | :--- | :--- | :--- | :--- |
| 号源抢完 / 版本冲突 | `remain_quota<=0` 或 `version` 变更 | `doctor_schedule.remain_quota/version` | `409` | 刷新余号，不自动重放写请求 |
| 未付退号 | 挂号 `WAITING` 且账单 `UNPAID` | `registration=CANCELLED`、回补号源、旧账单作废 | `200` | 旧账单不再出现在待缴列表、不可支付 |
| 已付退号 | 挂号 `WAITING` 且账单 `PAID` | `registration=CANCELLED`、回补号源、`billing_record=REFUNDED` | `200` | 重复退号不二次回补 |
| 过敏红牌 | `ALLERGY` 规则命中 | `prescription=AUDIT_BLOCKED` + `audit_summary`，无账单 | `422` | 展示 `reason/suggestion/drugs` |
| 配伍禁忌 | `INTERACTION` 规则命中 | 同上 | `422` | 同上 |
| 重复用药/超量 | `DUPLICATE` / `OVERDOSE` 命中 | `prescription.audit_status=WARN`，正常生成账单 | `200` | 展示预警，确认后放行 |
| 发药库存不足 | `stock_qty < qty` 或 `version` 冲突 | 整张处方回滚至 `PAID`，库存与版本不变 | `409` | 刷新库存，提示补货/退款 |
| 队列/路线口径变化 | `simulate-queue` 调整人数 | 仅改 `department.current_queue_count`，**不改写历史路线**；试算 `queueOverrides` 不写库 | `200` | 重查检查目录与看板，历史订单按创建时 `SavedStep[]` 展示 |
| Token 失效 / 越权 | 401 / 403 | `sys_user.role/enabled` | `401`/`403` | 401 清会话发 `his:expired`；403 提示无权限、保留登录 |
| 档案绑定缺失 | `auth/me.patientId == null` | `patient_profile.user_id` | `200` | 提示核对档案并停止挂号，不用账号 `id` 代替 |

### 5.6 AI 模拟的防幻觉校验清单

- [ ] 所有表名、字段名与 `docs/schema.sql` 逐字一致，无「住院号/医保类型/真实身份证」等一期外字段；
- [ ] 所有接口路径与 `docs/API_CONTRACT.md` 逐字一致，权限与契约表一致；
- [ ] 预检 `/audit/prescription` 明确「200 但 BLOCK 不落库」，正式开方明确「422 且保留 `AUDIT_BLOCKED`」；
- [ ] 409 明确「不自动重放写请求」，422 明确「展示 `auditHits` 明细」；
- [ ] 金额只用 `BigDecimal`、时间只用 `LocalDateTime`、证件号脱敏；
- [ ] 看板口径与契约 7.5 节一致（含待缴挂号、`revenue` 排除 `REFUNDED`、`blocked` 一处方只计一次、拥堵 60/30 分级）；
- [ ] 每条 AI 结论标注「已核对 / 待人工确认」，未经核对不得直接写进 SRS。

---

## 6 在 6 天冲刺中的落地安排

| 天数 | 调研动作 | 产出 |
| :--- | :--- | :--- |
| Day 1 | 团队 30 分钟模拟窗口访谈（5 人分饰 5 窗口）+ 用模板 A 跑 5 个角色 AI 模拟 | 访谈记录表、5 份角色三段式清单、REQ 初稿 |
| Day 2–3 | 开发同时用模板 B 做跨角色口径核对，发现权限/状态冲突即提给组长改契约 | 异常 → 记录总表、Open Issues 关闭记录 |
| Day 4 | 用模板 C 做评委质询，逐条对照 JUnit 并发测试与端到端联调 | 边界用例清单、测试补充 |
| Day 5–6 | 把 REQ 追踪矩阵、功能矩阵、角色职责回填 SRS 与答辩材料 | 定稿需求规格说明书 + 3 分钟演示剧本 |

> 演示探针建议：赵测试（青霉素过敏）→ 触发 422 红牌；3 号排班仅剩 1 号 → 50 并发抢号；布洛芬库存 3 → 发药回滚；四项检查 157→117 分钟、CT 队列 10→25 → 路线顺序交换；`POST /demo/reset-rush-hour` → 一键复原剧场。
