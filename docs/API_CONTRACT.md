# SmartHIS 统一接口契约 (版本 v1.3)

> 基础前缀：`/api/v1`  
> 认证方式：`Authorization: Bearer <jwt_token>`（登录、注册、找回方式、模拟短信、凭码重置密码、Swagger 与健康检查接口除外）
> 所有接口统一返回：
```json
{
  "code": 200,
  "message": "ok",
  "data": {},
  "timestamp": 1798330000000
}
```
错误码：`400` 参数非法 | `401` 未认证 | `403` 权限不足 | `404` 不存在 | `409` 乐观锁/库存/号源冲突 | `422` 前置审方阻断 | `500` 服务端错误。

---

## 1 认证与患者档案 (`付罗清` · `feat/fuluoqing-auth-patient`)
| 方法 | 路径 | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| POST | `/api/v1/auth/login` | 登录并返回 JWT + 用户信息 | 公开 |
| POST | `/api/v1/auth/register` | 患者自助注册 | 公开 |
| POST | `/api/v1/auth/signup` | 手机号注册患者或提交员工申请 | 公开 |
| GET | `/api/v1/auth/reset-options` | 返回找回开关 patientSms、注册开关 patientSignupSms 和演示开关 demoData | 公开 |
| POST | `/api/v1/auth/patient-sms/signup` | 申请患者注册验证码 | 本机演示 |
| POST | `/api/v1/auth/patient-sms` | 模拟发送找回密码验证码 | 患者、已审核普通员工（实训） |
| POST | `/api/v1/auth/patient-sms/reset` | 通过模拟短信修改本人密码 | 患者、已审核普通员工（实训） |
| POST | `/api/v1/auth/reset-password` | 使用一次性重置码更换密码 | 公开 |
| POST | `/api/v1/admin/users/{id}/review` | 审核尚未启用的员工申请 | ADMIN |
| POST | `/api/v1/admin/users/{id}/reset-code` | 核验身份后为非管理员签发单次重置码 | ADMIN |
| POST | `/api/v1/admin/users/{id}/delete` | 请求体 `{"username":"待删除的登录账号"}`，成功返回 `data=true` | ADMIN |
| GET  | `/api/v1/auth/me` | 获取当前登录用户信息 | 已登录 |
| GET  | `/api/v1/admin/users` | 分页查看用户列表 | ADMIN |
| POST | `/api/v1/admin/users` | 新增医护/收费/药房账号 | ADMIN |
| GET  | `/api/v1/patients` | 检索患者档案（按姓名/卡号/手机号） | ADMIN/DOCTOR/CASHIER |
| POST | `/api/v1/patients` | 新建患者档案（含 `allergyTags`） | ADMIN/DOCTOR/CASHIER |
| GET  | `/api/v1/patients/{id}` | 查询档案详情 | ADMIN/DOCTOR/本人 |
| PUT  | `/api/v1/patients/{id}` | 更新档案与过敏标签 | ADMIN/DOCTOR/本人 |
| GET  | `/api/v1/patients/{id}/history` | 历次就诊、病历、处方与检查单归档 | ADMIN/DOCTOR/本人 |

### 1.1 账号注册与找回

- 新页面调用 `POST /auth/signup`，请求示例为 `{"phone":"13800000511","realName":"演示医生","role":"DOCTOR","password":"Training8"}`。手机号为 11 位演示登录名，首位 1，第二位 3–9。不发送真实短信。姓名必填，最长 50 个字符。注册和重置密码均要求 8 个字符以上，UTF-8 长度不超过 72 字节。账号冲突返回 409。
- 注册返回账号信息，不返回令牌。PATIENT 额外必填 6 位字符串 `code`，验证成功后自动创建独立档案，禁止按同号匹配既有病历。DOCTOR、CASHIER、PHARMACIST、TECH 的申请初始为 `enabled=false, pendingReview=true`，密码正确但未审核时登录返回 403。ADMIN 不接受自助注册。兼容接口 `/auth/register` 始终只创建患者，必须同时提交 `phone` 和 `code`，手机号形式的 username 必须与 phone 相同。既有账号继续按原用户名登录。
- 管理员向 `/admin/users/{id}/review` 提交 `{"approve":true,"deptId":1}`。系统只允许对应角色的开放门诊、检查室、收费窗口或药房。提交 `{"approve":false}` 仅撤销待审申请，允许重新注册。状态冲突返回 409。
- 管理员核验身份后调用 `/admin/users/{id}/reset-code`，仅面向已启用的非管理员。响应含 `code` 和 `expiresInMinutes`，有效期 15 分钟，重新签发立即覆盖旧码。数据库只保存摘要和失效时间。
- 删除账号时服务端核对 ID 和完整登录账号。管理员或本人返回 403，待审核申请、账号不匹配、仍在候诊或接诊返回 409，已删除或不存在返回 404。待审核员工可驳回。删除医生会关闭当天和以后的排班。
- 删除会清除登录凭据、重置码及账号手机号，吊销会话并移出账号列表。原用户 ID 和姓名保留以便追溯业务，保留历史病历。删除患者账号会在同一事务内按绑定档案 ID 删除该患者全部实训账单（含待缴、已缴和已退费），同步更新收款记录、今日有效挂号、今日实收与每日营收。旧团队库中已删除患者遗留的在诊、待检查、待复诊挂号置为已取消，保留病历，已接诊号源不回补。员工账号删除不影响患者账单。团队库启动时只清理有明确账号删除标记的历史残留账单，未绑定账号的窗口档案、普通停用账号不受影响。手机号重新注册后获得全新 ID 和独立档案。原档案不再用于新挂号。团队入口不开放管理接口。
- GET /patients 返回的摘要增加 canDetail 和 activeSlotsToday。收费员空关键词返回 200、空数组及检索提示。收费员和医生按完整姓名、就诊卡号或手机号精确匹配，结果只包含基础标识、脱敏电话和操作提示，不提供生日、证件、过敏信息。仅收费员的 activeSlotsToday 列出今天有效挂号的时段，用于代挂防重。管理员保留模糊检索。
- 医生无关键词时仅列出本人本科室今日候诊、当前接诊中、检查中、待复诊（含跨日）及本人已完诊患者。按关键词找到无接诊关系的患者时 canDetail 为 false。详情、维护、历史、体征、临床查询与审方在服务端再次检查关系，无权访问返回 403。医生的挂号历史仅限本人接诊记录。
- 患者名录与关键词检索仅展示窗口独立建档和已绑定启用患者账号的档案。账号删除后旧档案不再列出，旧表单提交返回 409。历史就诊和账单仍按原权限查询。
- 用户提交 `POST /auth/reset-password`，必填 `username`、`code` 和新密码 `password`。无效或过期统一返回 400。成功返回 true，原子消费重置码并递增凭据版本，旧令牌下次请求返回 401。

### 1.2 注册与找回密码的模拟短信

- 找回方式返回 `{ "patientSms": true }` 时默认显示「手机号验证码」，保留「管理员重置码」。仅供虚构数据实训。team / test 开启 smarthis.demo-sms 且实际连接来自回环地址时允许正式域名 Host，不信任转发头来判断来源。关闭时发码及重置接口都返回 403。开关和限制见[本地联调指南](QUICKSTART.md)。
- 团队邀请网关额外要求使用最近 7 天注册或登录该账号的浏览器。网关从安全 Cookie 查找绑定，从服务端设置 X-Team-Account，后端核对账号 ID 和手机号。切换账号、清除 Cookie、网关重启或绑定过期后，需重新登录或请管理员核验并发放重置码。模拟验证码会在页面显示，禁止将后端端口直接对外开放。
- 注册发码向 `/auth/patient-sms/signup` 提交 `phone`。已登记的手机号或同名登录账号返回 409。两个患者注册入口均在创建用户和档案前校验手机号和注册验证码，验证码不可用于重置密码。验证码错误或缺失返回 400，错误 5 次作废。模拟短信不可用时，发码与患者注册返回 403。员工申请仍走人工审核。
- 找回发码向 `/auth/patient-sms` 只传 `phone`。仅对 sys_user.phone 唯一匹配的已启用、非待审 PATIENT、DOCTOR、CASHIER、PHARMACIST、TECH 开放。ADMIN 禁止短信重置，档案中的联系电话不参与匹配。格式错误、号码不唯一或账号不符合条件均返回 400。
- 成功返回 `demoCode`（6 位数字字符串）、`expiresInSeconds`（300）和 `resendAfterSeconds`（60）。冷却期重复申请返回 429，data 为剩余秒数。验证码只在服务进程内短期保留，重新发送覆盖上次验证码，重启失效。
- 重置提交 `phone`、`code`、`password`。校验账号、凭据版本和有效期，密码规则同注册。错误 5 次作废，成功后原验证码、原登录会话和之前发放的管理员重置码失效。响应中的 `username` 用于回填登录框，不自动登录。与管理员重置码互不通用。

## 2 科室资源与并发挂号 (`熊爽` · `feat/xiongshuang-resource-reg`)
| 方法 | 路径 | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| GET  | `/api/v1/departments` | 查询所有科室/检查室及当前排队人数 | 已登录 |
| POST | `/api/v1/departments` | 新增或编辑科室 | ADMIN |
| GET | `/api/v1/admin/roster` | 各科已启用且已通过审核的医生数，返回 deptId、doctors，未出现的科室为 0 | ADMIN |
| POST | `/api/v1/admin/roster` | 补齐含今天在内 7 天的排班，返回新建班次数，重复执行不重排已有号源 | ADMIN |
| GET  | `/api/v1/schedules` | 按日期/科室查询医生排班与剩余号源 | 已登录 |
| POST | `/api/v1/schedules` | 创建医生排班（含总号源与挂号费） | ADMIN |
| POST | `/api/v1/registrations` | **并发安全挂号**（乐观锁扣 `remain_quota` + 自动生成待缴费挂号账单） | PATIENT/CASHIER/ADMIN |
| POST | `/api/v1/registrations/{id}/cancel` | 退号并回滚号源 | PATIENT/CASHIER/ADMIN |
| GET  | `/api/v1/registrations/my` | 我的挂号单列表 | PATIENT |

新建门诊调用 `POST /api/v1/departments`，例如 `{"deptType":"OUTPATIENT","name":"运动医学门诊","building":"门诊楼","floorNo":2,"zoneIndex":1,"avgServiceMinutes":10}`。新门诊省略编码时由服务端生成，同名返回 409。楼层 1–99，分区 1–10，平均接诊时长 1–1440 分钟。编辑时附带 id，省略 code 沿用原值，禁止修改编码、类型。传 enabled 停用或恢复，候诊或接诊中停用返回 409。医生审核、启用门诊及每日零点按[智能排班规则](QUICKSTART.md#门诊管理与智能排班)自动补班。

## 3 医生工作站 (`熊梽巍` · `feat/xiongzhiwei-doctor-station`)
| 方法 | 路径 | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| POST | `/api/v1/doctor/duty-status` | 医生上下班/暂停接诊打卡 | DOCTOR |
| GET  | `/api/v1/doctor/roster` | 本人今天起 7 日内有效班次，按日期时段排序，返回 date、shift、clinic、remaining、total | DOCTOR |
| GET  | `/api/v1/doctor/summary` | 今日完诊数、已付待诊数与开放排班余号 | DOCTOR |
| GET  | `/api/v1/doctor/queue` | 当前待接诊患者队列 | DOCTOR |
| GET  | `/api/v1/doctor/current-consultation` | 恢复本人未结束的接诊和已保存病历，无接诊时 data 为 null | DOCTOR |
| POST | `/api/v1/doctor/registrations/{regId}/call` | 叫号并切换状态为 `IN_CONSULT` | DOCTOR |
| POST | `/api/v1/doctor/records` | 保存/更新电子病历 | DOCTOR |
| POST | `/api/v1/doctor/prescriptions` | 开具电子处方（**内部强制先调 `/audit` 前置审方引擎**；若命中 `BLOCK` 返回 `422`） | DOCTOR |
| POST | `/api/v1/doctor/exam-orders` | 开具多项检查单（**内部自动调用 DAG 智能调度引擎计算最优路线**） | DOCTOR |
| POST | `/api/v1/doctor/registrations/{regId}/finish` | 转入检查或完成本次接诊 | DOCTOR |

## 4 收费结算与药房管理 (`龚宇瀚` · `feat/gongyuhan-billing-pharmacy`)
| 方法 | 路径 | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| GET  | `/api/v1/billing/pending` | 查询待缴费单据（挂号/处方/检查） | CASHIER/PATIENT/ADMIN |
| POST | `/api/v1/billing/{billId}/pay` | 完成缴费（事务同步更新业务单为 `PAID`/`SCHEDULED`） | CASHIER/PATIENT/ADMIN |
| GET  | `/api/v1/billing/records` | 缴费历史与当日收费汇总 | CASHIER/ADMIN |
| GET  | `/api/v1/pharmacy/drugs` | 药品列表与库存预警标识 | PHARMACIST/DOCTOR/ADMIN |
| POST | `/api/v1/pharmacy/drugs` | 新增/补货药品 | PHARMACIST/ADMIN |
| GET  | `/api/v1/pharmacy/prescriptions/pending` | 待发药已缴费处方队列 | PHARMACIST/ADMIN |
| POST | `/api/v1/pharmacy/prescriptions/{rxId}/dispense` | **确认发药（乐观锁自动扣减药品库存，不足返 `409`）** | PHARMACIST/ADMIN |
| POST | `/api/v1/scheduling/simulate-queue` | 动态调整各检查室排队人数（答辩现场演示路线重排） | ADMIN/DOCTOR/CASHIER |

## 5 核心创新引擎 (`李青原` · `feat/lqy-core-engine`)
| 方法 | 路径 | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| POST | `/api/v1/audit/prescription` | 前置合理用药审方预检（返回 `PASS`/`WARN`/`BLOCK` + 命中规则明细 + 耗时 `ms`） | DOCTOR/ADMIN |
| POST | `/api/v1/scheduling/optimize` | 多项检查 DAG 智能调度（传入 `examCodes[]` + 可选实时队列覆盖，返回 `naiveOrder`, `optimizedOrder`, `naiveMinutes`, `optimizedMinutes`, `savedMinutes`, 每步步行/等待/原因） | 已登录 |
| GET  | `/api/v1/scheduling/exam-orders/{orderId}` | 查询检查路线与已发布的逐项报告 | ADMIN/开单医生/患者本人 |
| GET  | `/api/v1/scheduling/exam-items` | 查询检查目录与医学 DAG 依赖边 | 已登录 |

## 6 运营决策看板与答辩演示 (`张扬` · `feat/zhangyang-analytics-demo`)
| 方法 | 路径 | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| GET  | `/api/v1/analytics/overview` | 今日挂号量、营收、审方拦截次数、平均省时分钟数、低库存药品数及 demoData 开关 | ADMIN/DOCTOR |
| GET  | `/api/v1/analytics/dept-congestion` | 各科室实时排队人数、负荷率与当前拥堵等级 | 已登录 |
| GET  | `/api/v1/analytics/daily-revenue` | 近 7 日按业务类型（挂号/处方/检查）账单趋势 | ADMIN |
| POST | `/api/v1/demo/reset-rush-hour` | 恢复演示队列、指定排班余量和药品库存，保留业务记录。团队库关闭该操作，返回 403 | ADMIN |

## 7 跨模块联调约定

以下路径以 `/api/v1` 为前缀。示例只展示 `data` 中的相关字段。共享函数和类型见 [frontend/src/api/index.ts](../frontend/src/api/index.ts)，页面调用时省略前缀。

**数值输入**　ID、药品数量、排队人数等整数参数请使用整数字面量。带小数点或指数的 JSON 数字传入整数参数时返回 400，不截断后执行。金额按原有十进制规则处理。试算覆盖和发布队列均接受 0 至 10000 人，0 表示无人排队。请求缺少人数时不得写入默认值。

### 7.1 登录、刷新和患者档案

- 处方审方的患者选择与患者名录使用同一过滤规则。已归档或不存在的档案提交审方返回 404。

启动时若 `GET /auth/me` 断网、返回 403 或服务异常，保留令牌，隐藏业务页并提供重新验证和切换账号。主动切换账号会退出原会话。只有当前令牌对应的 401 可触发自动退出，旧令牌的迟到响应应忽略。

`POST /auth/login` 返回的 `data.user` 和 `GET /auth/me` 返回的 `data` 采用相同的用户结构。登录仍返回顶层 `token` 和 `patientId`，兼容旧调用。以下为种子患者刷新后的字段节选。

```json
{"id":6,"username":"patient1","realName":"赵测试","role":"PATIENT","patientId":1,"onDutyStatus":"OFF_DUTY"}
```

- `onDutyStatus` 是当前账号的打卡状态。医生工作站初始化或重新进入时从 `GET /auth/me` 读取最新值。仅医生可向 `POST /doctor/duty-status` 提交 `{"onDutyStatus":"PAUSED"}`，可选值为 `ON_DUTY`、`PAUSED`、`OFF_DUTY`。打卡成功后按响应刷新按钮，暂停或离岗时不得叫号。若另一窗口改变了状态，叫号返回 409 后重查打卡状态和队列。
- `id` 是账号 ID，`patientId` 是该账号关联的档案 ID。员工和未绑定档案的账号返回 `patientId: null`。患者端缺少绑定时提示核对档案并停止挂号，不能用账号 ID 代替。员工代挂须先按权限检索并选定档案。
- 患者只能读写本人档案。收费员可以检索与建档，不能读取详情、修改档案或读取历史。管理员保留全院检索和维护权限。医生读写受接诊关系约束。用户列表与新增员工响应不承诺会话专用字段。
- `PUT /patients/{id}` 要求 `name`、`gender`，性别取 `MALE`、`FEMALE` 或 `OTHER`。过敏标签可用中英文逗号分隔，传空字符串清空。保存后重新查询队列并重新审方，不能沿用旧结果。

```ts
import { get, put, type User, type Patient, type PatientUpdate } from './api'

async function saveMyProfile(update: PatientUpdate) {
  const user = await get<User>('/auth/me')
  if (user.role !== 'PATIENT' || user.patientId == null) throw new Error('请先核对患者档案')
  return put<Patient>(`/patients/${user.patientId}`, update)
}
```

### 7.2 挂号、医生队列与收费

排班返回 `doctorOnDutyStatus` 和 `dutyRequired`。`ON_DUTY`、`PAUSED`、`OFF_DUTY` 分别表示在岗接诊、暂停接诊、未打卡。医生打卡仅当日有效，跨日未重新打卡按未打卡处理。服务器判定当日排班的 `dutyRequired` 为 true，只有当日在岗医生的开放、未截止班次才可挂号。手动挂号、智能分配和窗口代挂均遵守此限制，提交时再次核验，未打卡或暂停返回 409，不扣号、不生成账单。未来预约不受今日打卡状态影响。已挂号记录及其缴费规则保持不变。医生上班时今日开放排班总余号为 0 会收到放号提示。

同一患者按 work_date 与 time_slot 跨科室、跨排班防重。挂号事务先锁患者档案，已有 WAITING（含未缴费）、IN_CONSULT、WAIT_EXAM 或 RETURN_WAIT 时返回 409「该患者在本日此时段已有有效挂号，请先完成就诊或退号」。退号、完诊后释放该时段限制。叫号时再次锁定患者，已有其他进行中接诊返回 409。医生仅可查看和处理本科室分给本人的挂号。队列在前台每 10 秒刷新一次，页面重新可见或获得焦点时立即刷新。

1. `POST /registrations` 传入 `{"patientId":1,"scheduleId":1}`。成功后挂号为 `WAITING`，生成一笔 `REG/UNPAID`。待缴窗口可见，医生此时不能叫号。
2. 从 `GET /billing/pending` 获取账单 ID。向 `POST /billing/{billId}/pay` 提交 `{"payMethod":"MOCK_CASH"}`。只模拟实训支付。挂号费支付后，当天对应医生才看得到这条待诊记录。1 号排班对应 `dr_zhang`，3 号排班对应 `dr_li`。
3. `GET /doctor/queue` 返回 `DoctorQueueItem[]`，按排班和队列号排序。保留原挂号字段，新增 `patientName` 与 `allergyTags`。档案缺失时这两项为 `null`。标签为 null、空串或仅有空格时高亮「未采集」，请当面核实后补录。缺失标签本身不触发 422，预检 PASS 也不表示已确认无过敏。队列不附带电话和证件信息。
4. `GET /doctor/summary` 中 `completed` 为今日已完诊数，`waiting` 使用上述待诊条件，`remainQuota` 为该医生今日所有开放排班余号之和。叫号要求医生为 `ON_DUTY`，使用挂号 ID 调用 `POST /doctor/registrations/{regId}/call`。
5. 退号仅适用于待诊挂号。未付退号后原账单不再出现在待缴列表，旧账单不可支付。已付退号后账单为 `REFUNDED`。重复退号不能再次回补号源。

6. 同一医生同时只能有一条进行中的接诊。两个窗口叫不同患者时只允许一方成功，另一方收到 409，尚未叫到的患者留在待诊队列。遇到 409 时重查打卡、当前接诊和队列，不自动重发写请求。
7. 进入医生站、刷新及完诊后调用共享函数 `getCurrentConsultation()`。对应的 `GET /doctor/current-consultation` 从令牌取得医生身份，无需参数。成功且 `data=null` 才表示空闲。查询失败时禁用叫号并允许重试。历史遗留多条时按 `consultStart` 再按 `id` 升序逐条恢复，含跨日未结束记录。
8. 恢复响应沿用下方队列节选的字段，`status` 为 `IN_CONSULT`，另含 `consultStart`（本地 ISO 日期时间或 null）与 `record`。病历仅返回挂号、患者和医生均匹配的已保存内容，字段为 `chiefComplaint`、`presentIllness`、`diagnosis`、`advice`，未保存时整个 `record` 为 null。每次切换挂号先清空原病历草稿、药品、审方结果、勾选检查和路线，丢弃旧挂号的迟到响应。恢复时不自动重新开单。

队列单行节选中，`id` 是后续接诊使用的 `regId`。

```json
{"id":1,"patientId":1,"patientName":"赵测试","allergyTags":"青霉素","scheduleId":1,"status":"WAITING","queueNumber":19}
```

### 7.3 审方与前端错误处理

- `POST /audit/prescription` 是预检。成功请求以 HTTP 200 返回 `status`、`hits` 和 `elapsedMs`，即使 `status` 为 `BLOCK` 也不保存处方、不生成账单、不累计拦截次数。
- `POST /doctor/prescriptions` 必须重新审方。请求示例为 `{"regId":1,"items":[{"drugId":1,"qty":1,"dosageUsage":"实训演示"}]}`。正式阻断以 HTTP 422 返回命中数组，保留 `AUDIT_BLOCKED` 记录，不生成账单。放行和仅预警都返回 `{prescription,audit}`，状态为 PENDING_REVIEW。药师审核通过后才生成 RX 账单。
- `get<T>`、`post<T>`、`put<T>` 成功时返回解包后的数据，失败时抛 `ApiError`。原始明细保留在 `error.data`。

| HTTP 与业务码 | `error.action` | 页面行为 |
| --- | --- | --- |
| 401 | `login` | 当前令牌失效时拦截器清除会话并发出 `his:expired`。登录失败显示原因，旧会话迟到的响应不能清除新令牌 |
| 403 | `forbidden` | 提示无权限，停止操作，保留当前登录 |
| 409 | `refresh` | 重新拉取相关号源、队列、账单或库存。核对最新状态后再由操作者决定，禁止自动重放写请求 |
| 422 | `audit` | 逐条展示 `error.auditHits` 的 `reason`、`suggestion`、`drugs`，无明细时显示 `error.message`。已阻断的单据不得支付或发药 |

### 7.4 排队模拟、检查申请与发药

| 操作 | 权限与输入 | 影响 |
| --- | --- | --- |
| `POST /scheduling/optimize` | 已登录，`{"examCodes":["CT_CHEST","US_ABD","BLOOD_FAST","ECG"],"queueOverrides":{"5":10}}` | 只在本次试算覆盖科室 ID 5 的人数，不写库。返回 `Plan`，传统顺序仅用于对照 |
| `POST /scheduling/simulate-queue` | 管理员、医生、收费员，`{"deptId":5,"currentQueueCount":25}` | 修改启用检查室的当前人数，取值为 0–10000 的整数。成功后重查检查目录和看板，不改写历史路线 |
| `POST /doctor/exam-orders` | 接诊医生，传入 `regId` 和 `examCodes` | 使用当前数据库队列计算，返回含三项耗时的订单并创建 `EXAM` 账单。待付期间可以预览路线 |
| `GET /scheduling/exam-orders/{orderId}` | 已登录，患者只可查看本人 | 按 `stepOrder` 返回创建时保存的 `SavedStep[]`，没有试算专用的 `prepMinutes`，不重新计算 |

### 7.4.1 检查目录和本人实时路线

团队库在启动时只补缺失的基础配置。新增 exam_item.category、exam_schedule_plan.input_order 和 finished_at。存量单没有记录医生勾选顺序，按原有步骤排序。模板共 9 类 60 项，其中血液检验 10 项、体液及其他检验 5 项、超声 9 项、计算机断层扫描 7 项、磁共振 5 项、放射 6 项、心电及心功能 5 项、内镜 4 项、专科 9 项。价格、耗时、前置条件和常用项用于课程实训。

| 接口 | 权限 | 规则 |
|---|---|---|
| GET /admin/exams | 管理员 | 返回全部项目、依赖与启用的检查室。医生开单使用 GET /scheduling/exam-items，只展示启用项目 |
| POST /admin/exams | 管理员 | 新增时不传 id。编辑须传 id，编码 examCode 不可变。提供 name、category、deptId、durationMinutes、prepMinutes、requiresFasting、price、enabled 及完整的 prerequisites 数组。每个条件含 beforeExamCode、minGapMinutes、reason。拒绝循环、重复及无效依赖。同单同时开具时才应用依赖。未完单限制更改地点和前置条件。停用不删除原单 |
| GET /scheduling/my-route | 患者 | 从登录态解析本人，不接受指定患者或模拟人数。返回 plan、rooms、unpaid、fasting、arrivals。arrivals 按路线内的 examCode（含跨单重名后缀）索引，值含明细 id、state（RESERVED 保留资格、READY 已签到、CALLED 已叫号、MISSED 未到场）和暂不可签到的原因 reason。无待检查项目时 plan 为空。未付费单仅提示缴费，支付后跨单汇总，完成后移出。每 10 秒和切回前台刷新 |
| GET /scheduling/queue | 管理员 | 按缴费时间、账单编号及步骤查询已缴费待检查明细 |
| POST /scheduling/queue/{id}/complete | 管理员 | 管理员补录须传 {"text":"实训检查报告"}。id 为明细编号。核对前置项目和最小间隔后将明细标为 DONE。最后一项完成时整单改为 DONE。禁止重复确认 |

检查费缴清保留各项目的排队资格。患者在检查室自行确认到达，不采集位置。预约当日及之后可签到，未叫号的签到在次日失效。按患者锁定，跨挂号、跨申请单同时最多一项已签到或已叫号。撤销、标记未到场、改约或退费释放签到。未到场、撤销、跨日未签到均不改变账单和原顺序，重新签到后在未叫号者中恢复原位置。已叫号持续到报告发布或负责人标记未到场。我的就诊中 READY、MISSED 均为待检查明细的展示状态，仍可改约。

签到前按同室更早缴费的待检项目估算，剔除已标记未到场者。签到后当前项固定在两条路线首位，仅计入更早缴费且已签到者。两种估算都优先计入其他已叫号的患者，按患者去重、按项目累计时长。同一时刻对比医生开单顺序与满足同单依赖、间隔、准备时间、步行时间的推荐路线。大组合采用有搜索预算的剪枝求解。传统顺序仅作比较。已保存的开单时估计不随实时队列改写。

管理员保留原有模拟试算和队列调整。模拟人数不进入患者的实时路线。以下默认耗时为演示库对照数据。

默认四项检查的传统耗时为 157 分钟，推荐耗时为 117 分钟。固定采血 6 人、B 超 12 人、心电图 1 人时，将 CT 从 10 人调至 25 人可以观察到 CT 与 B 超的顺序交换。

挂号费与处方、检查费用分阶段结算。处方支付后为 `PAID`，检查支付后为 `SCHEDULED`。药房成功发药后处方为 `DISPENSED`。任一明细扣减失败，整张处方回滚至 `PAID`，所有明细库存恢复，已支付的账单仍保留。

### 7.5 看板口径和数据边界

当日统计以数据库当天零点为起点。应用和数据库应使用同一业务时区。看板由张扬实现，正式数据以服务端聚合为准。

| 现有字段 | 数据来源与口径 |
| --- | --- |
| `registrations` | 当日创建且未取消的挂号人次，含待缴费，排除已删除患者。按原档案绑定的账号识别，不按手机号识别。窗口独立建档与仅停用账号仍计入。审方拦截、预警和检查省时统计也排除已删除患者 |
| `revenue` | 当日按 `paid_at` 实收且当前为 `PAID` 的账单金额，排除已退款。与收费记录的 `todayTotal` 核对 |
| `blocked` | 当日创建且 `audit_status=BLOCK` 的正式处方数，同一处方命中多条规则仍只计一次 |
| `averageSavedMinutes` | 当日创建的检查单按 `saved_minutes` 计算平均，含待付单。仅试算不参与，空集为 0 |
| `lowStock` | 当前启用且库存小于或等于安全库存的药品种数 |
| `queue`、`waitMinutes`、`hourlyLoadPercent`、`level` | 科室当前人数、人数乘平均服务分钟数、等待分钟数乘 100 除以 60 向下取整、当前负荷等级。满 60 分钟为 HIGH，满 30 分钟为 MEDIUM，其余为 LOW |
| `day`、`bizType`、`amount` | 管理员查看最近七个自然日按支付日期和 REG、RX、EXAM 分组的实收。前端按日期和类别补零 |

**扩展统计字段**　旧版响应不含预警数和累计省时。共享 `Overview` 兼容以下可选字段 `warned`、`totalSavedMinutes`、`generatedAt`（本地 ISO 日期时间）。预警数按当日正式处方最终状态 `WARN` 计数，累计省时与平均值取同一检查单集合求和。暂缺字段显示「暂无数据」。分时挂号量可按挂号创建时间分桶，不能当成历史队列长度。当前科室表只保存即时快照，分时队列应使用真实采样并标注采样窗口。样本不足时不提供预测，新增存储需组长统一评审。

**门诊科室筛选**

- `GET /analytics/overview`、`/analytics/dept-congestion`、`/analytics/daily-revenue`、`/billing/pending` 和 `/billing/records` 支持可选的 `deptId`。管理员可筛选以上全部接口，收费员可筛选账单和公开拥堵信息。省略参数表示全部范围。显式指定非正数、停用、不存在或非门诊科室返回 400。角色没有接口或筛选权限返回 403。
- 账单、处方、检查单按原挂号单的 `dept_id` 归属，检查执行科室、收款人、发药窗口不改变归属。待缴账单可叠加 `patientId`。退费明细保留，今日实收与趋势仅计已收款净额。患者只能查看自己的待缴账单，不能指定科室。
- 概览返回 `deptId`、`waiting`（已缴挂号费的今日待诊及待复诊患者去重）、`inConsult`（接诊中人次）、`completed`（今日诊毕人次）。今日有效挂号按创建时间统计，排除已退号和已删除患者。仅全院概览提供 `lowStock`。医生的概览限定所属门诊，无营收金额或全院库存，七日营收接口仅管理员可访问。
- 医生看板查询本科室拥堵，禁止跨门诊。为兼容检查调度，医生不指定科室读取拥堵时同时获得检查室的匿名队列。其他角色不指定科室仍可按原权限读取公共队列。筛选不授予跨科接诊、患者档案或管理权限。

**拥堵预测兼容**　对 `GET /analytics/dept-congestion` 的数组调用 `rows.map(normalizeCongestion)`。旧响应保留即时数据并返回空样本和空预测。扩展响应的 `recentSamples` 每点包含 `sampledAt` 和 `queue`，如提供 `sampleCount` 须与数组长度一致。仅当服务端 `forecastAvailable=true`、至少 3 点且 `sampleWindowSeconds ≥ 20`、`forecast` 依次含第 1、2 小时的有效人数与等待分钟数时展示预测。当前和预测负荷率均向下取整。服务端应按科室和时间间隔采样，避免多个窗口轮询挤掉历史。

管理员重置只恢复种子队列、3 号排班余量和布洛芬库存，保留业务记录。不会重设过敏标签或排班日期。连续演示按前后增量核账。

[联调验收记录与复测方式](verification/INTEGRATION.md)

## 8 患者全景与临床工作区

以下接口均以 `/api/v1` 为前缀，使用现有令牌和统一响应结构。本人权限由服务端根据患者档案的 `user_id` 判定。收费员只能检索和建档，药师没有临床档案读取权限。

| 方法 | 路径 | 角色 | 数据与约束 |
| --- | --- | --- | --- |
| GET | `/patients/{id}/vitals` | 管理员、医生、本人 | 体征数组，按录入时间、编号倒序，空数组表示未测 |
| POST | `/patients/{id}/vitals` | 管理员、医生 | 新增一组体征，服务端记录操作人、时间和异常标记 |
| PUT | `/patients/{id}/vitals/{vitalId}` | 管理员 | 全量更正误录的实训数据，保留时间并重算标记，记录更正人 |
| DELETE | `/patients/{id}/vitals/{vitalId}` | 管理员 | 删除误录的实训数据并返回编号，必须同时匹配患者与体征编号 |
| GET | `/patients/{id}/medications` | 管理员、医生、本人 | 有效处方明细，含 prescriptionId、drugName、qty、dosageUsage，排除取消与阻断 |
| GET | `/patients/{id}/bills` | 管理员、本人 | billNo、bizType、amount、status、createdAt，保留退款，排除退号作废单 |
| GET | `/doctor/completed` | 医生 | 当天本人已完诊记录，含 id、patientId、patientName、queueNumber、consultEnd、deptId |
| POST | `/doctor/registrations/{id}/priority` | 医生 | 医生确认后提交 `{"priority":"PRIORITY"}`，仅本人当日已付候诊挂号可改，冲突返回 409 |
| POST | `/ai/triage` | 管理员、医生 | 只生成分诊建议，返回 department、priority、risks、summary、source |
| POST | `/ai/soap-draft` | 管理员、医生 | 只生成病历草稿，返回 s、o、a、p、risks、source |

### 8.1 体征输入与返回

```json
{"regId":null,"temperature":37.5,"systolicBp":121,"diastolicBp":78,"heartRate":91,"spo2":97,"respiratoryRate":18}
```

除可空的挂号编号外均必填。体温为 25–50 ℃，最多一位小数。收缩压 1–350、舒张压 1–250（毫米汞柱）、心率 1–300、血氧 0–100、呼吸频率 1–100 均用整数。提供挂号编号时须属于该患者且未退号。输入无效返回 400，档案不存在返回 404，越权返回 403，误改其他患者记录返回 409。

响应保留上述字段，另含 id、patientId、recordedBy、recordedAt、abnormalFlag 和 alerts。例中标记为 1，提示为 `["体温↑"]`。实训规则按体温 ≥37.5、收缩压 ≥140 或 <90、舒张压 ≥90 或 <60、心率 >100 或 <60、血氧 <95 逐项标出方向。呼吸频率只校验输入范围。无命中返回 0 和空数组。

### 8.2 分诊与病历草稿

```json
{"symptoms":"咳嗽两天，伴发热","age":28,"vitals":{"temperature":37.8,"spo2":97},"allergyTags":"青霉素"}
```

两个接口共用输入。主诉 symptoms 为 1–500 个字符且不能全为空白，年龄可选 0–130 岁，vitals 可仅含部分体征，过敏标签最多 255 字符。优先级从高到低为 URGENT（紧急）、PRIORITY（优先）、NORMAL（常规）。挂号默认 NORMAL，队列字段为 triagePriority。优先级用于显示与筛选，保留原有排班内队列号。医生结合接诊情况确认，建议本身不会叫号或改库。

草稿的 s、o、a、p 依次为患者自述、客观体征、待评估事项与计划。诊断由医生填写，复核后才调用原病历保存接口。规则和模板仅供实训，不能用于实际诊断。缺少配置或模型超时会使用本地规则。外部模型只补充待核对的追问，不参与优先级、审方或处方决策。模型配置见[启动指南](QUICKSTART.md)。

医生在全景页只能根据挂号及医嘱查看相关费用，不调用结算账单或营收接口。每次更换档案重新装载，抽屉最小化保留当前页面内草稿，关闭、切换患者或离页即丢弃未保存内容。

## 9 六角色门诊流转

以下路径以 `/api/v1` 为前缀。每次就诊以挂号 ID 关联，检查和处方按各自单据推进。检查室、患者、审核人均由服务端核实，客户端不能指定签发人。

| 方法与路径 | 访问角色 | 请求和结果 |
|---|---|---|
| GET /scheduling/journey | 患者 | 只返回本人 visits、exams、prescriptions。挂号费与诊疗状态分开。检查含地点、报告、签发人和完成时间，处方排除已撤销、被替换和被拦截的版本 |
| GET /scheduling/tech/queue | 医技人员 TECH | 先列已叫号、再列当日已签到、最后列保留资格的项目。含明细 id、患者姓名、单号、项目、状态、叫号人编号、arrived 和 missed |
| POST /scheduling/steps/{id}/check-in | 患者本人 | 空对象。到期已缴、前置检查及间隔满足、检查室有人在岗时可签到。重复签到或已有进行中的检查返回 409 |
| POST /scheduling/steps/{id}/leave | 患者本人 | 空对象。只允许撤销当日未叫号的签到 |
| POST /scheduling/tech/{id}/call | 本室在岗医技 | 空对象。限已签到且在缴费时间、账单编号、步骤、明细编号排序中排首位者，重新检查前置约束和间隔，通过后将 PENDING 改为 CALLED |
| POST /scheduling/tech/{id}/missed | 当前负责的在岗医技 | 空对象。仅本人负责的已叫号项目可退回 PENDING，清除签到与本次叫号归属，记录未到场时间，保留排队资格 |
| POST /scheduling/tech/{id}/report | 当前负责的在岗医技人员 | {"text":"虚构实训报告"}，非空且最多 2000 字符。保存报告和签发时间并置为 DONE，不能重复发布 |
| GET /pharmacy/reviews | 药师 | 返回待审处方数组。每条含 context、prescription 和 items，展示姓名、就诊卡号、过敏史、诊断、开方医生、药品与用法 |
| POST /pharmacy/reviews/{id} | 药师 | {"approve":true,"reason":""}，审核意见最多 500 字符。退回必须填原因。仅 PENDING_REVIEW 可审核，重复处理返回 409 |
| GET /pharmacy/reviews/returned/{regId} | 本次接诊医生 | 查询 RETURNED 处方、审核意见和原明细 |
| POST /pharmacy/reviews/returned/{regId}/{id}/cancel | 本次接诊医生 | 空对象，撤销一张已退回处方，不产生账单 |

- TECH 通过员工申请绑定一个启用的 EXAM 科室。只能访问本人身份、科室列表和医技工作台，不能读患者档案、收费或药房数据。
- 医生结束本次接诊时有未完成检查则转入 WAIT_EXAM。每张申请单全部完成才置 DONE，同次就诊的最后一单完成后转 RETURN_WAIT。医生跨日也可叫回原挂号，不重复占用号源或收取挂号费。检查未完成时提交新处方返回 409。
- 药师通过后转 PENDING_PAY 并在同一事务生成一张账单。退回转 RETURNED，已完诊挂号重新进入原医生队列。医生通过 POST /doctor/prescriptions 传入原单编号 replacesId 和完整明细，重新执行前置审方。新单通过预检后旧单转 REPLACED。未处理退方禁止完诊。
- 已缴费的 PAID 处方进入发药队列，响应另含 patientName 和 patientNo。确认发药成功转 DISPENSED。既有账单仍按原支付、发药状态继续处理。

## 门诊、医技交班和库存增补

以下路径沿用 `/api/v1` 前缀。日期按医院服务器本地日期计算。

- `GET /departments` 的门诊排队人数为当天已缴挂号费且候诊的患者与待复诊患者的去重人数。已叫号、未付款、退号和完诊均不占候诊队列。团队运营看板使用实际门诊及检查队列，独立演示看板仍支持模拟。
- `POST /departments` 新增 `amMinutes`（30–300）、`pmMinutes`（30–240）、`returnPercent`（0–50），默认分别为 180、180、10。自动排班按扣除预留时间后的班长除以医生近 28 天本科接诊均值向下取整，最少 1 号。取 2–120 分钟的完诊样本，少于 3 次用科室均值，否则向上取整并限制在科室均值的半倍至两倍之间。历史需求可下调放号量。已有号源总量不重算。
- `GET /schedules` 返回 `expired` 和 `endTime`。上午 08 点、下午 14 点开始，夜诊 21 点截止。截止时刻起新排班、挂号、补缴挂号费返回 409。已付款挂号不自动作废。
- `GET /scheduling/alerts` 仅患者本人，返回含 `eventKey` 和 `message` 的提醒列表。覆盖接诊、检查叫号、未到场、当日报告、复诊和取药。页面每 10 秒和切回前台时刷新，确认后当前页面会话不再重复提示。再次叫号会生成新的提醒标识。

| 接口 | 角色 | 行为 |
|---|---|---|
| GET、POST /scheduling/tech/duty | 医技 | 查询布尔值，提交 `{"onDuty":true}` 或 false。当日有效，跨日须重新打卡。未上班队列为空，叫号和报告返回 403 |
| GET /scheduling/tech/colleagues | 医技 | 本检查室其他在岗人员的 id 和 name |
| POST /scheduling/tech/{id}/handover | 医技 | 已叫号项目的负责人提交 `{"targetId":数字编号}`，目标须为同室其他在岗人员。记录交出人和时间，接班人继续签发 |
| POST /scheduling/orders/{id}/reschedule | 本人、收费员、管理员 | 提交 date（YYYY-MM-DD），今天至未来 30 天。仅处理已缴单的未检项目，改约当天须有人在岗。未来项目到期前退出实时路线及队列 |
| POST /scheduling/orders/{id}/refund | 收费员、管理员 | 提交 reason（1–200 字）及可选的 expectedAmount 核对可退金额。返回模拟退款金额。已叫号、重复退费、部分退费缺少历史单价或金额已变均返回 409 |

开单、缴费检查对应检查室是否有人当日上岗。有已叫号项目须先完成或交接。最后一位值班人有到期已缴项目时不能下班或删除账号。已叫号的检查单暂不可改约或退费。全部退费时账单记 REFUNDED，部分退费保留已完成报告，账单为 PAID 且金额改为净额。原检查单保留原价、退费原因、金额、时间和操作人。无未结检查时自动进入待复诊。

`GET /billing/records` 检查账单补充 orderStatus、appointmentDate、refundAmount、refundable。`GET /scheduling/journey` 检查补充 orderId、appointmentDate、refundAmount（按单统计），新增 RESCHEDULED 和 CANCELLED 状态。含中药的处方提交时必须提供 doseCount（1–99 的整数）与 preparation（煎服方式，最多 200 字），只写入中药处方，患者进度同步显示。每项 qty 是整张处方发药总量。

新增及补货 `POST /pharmacy/drugs` 必填 batchNo（最多 48 字）及 expiresOn（当天或以后）。同药同批须保持相同有效期。列表增加 batches、expiredQty、nearExpiryQty（含今天到未来 30 天）、usableQty，安全库存按可发数量判断。发药在同一事务中按有效期从早到晚扣减，再使用升级前未登记的库存。过期库存不可发药，数量不足整单回滚。
