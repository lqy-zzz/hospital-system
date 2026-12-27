# SmartHIS 统一接口契约 (API Contract v1.0)

> 基础前缀：`/api/v1`  
> 认证方式：`Authorization: Bearer <jwt_token>`（登录、Swagger 与健康检查接口除外）  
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

## 1. 认证与患者档案 (`付罗清` · `feat/fuluoqing-auth-patient`)
| Method | Path | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| POST | `/api/v1/auth/login` | 登录并返回 JWT + 用户信息 | 公开 |
| POST | `/api/v1/auth/register` | 患者自助注册 | 公开 |
| GET  | `/api/v1/auth/me` | 获取当前登录用户信息 | 已登录 |
| GET  | `/api/v1/admin/users` | 分页查看用户列表 | ADMIN |
| POST | `/api/v1/admin/users` | 新增医护/收费/药房账号 | ADMIN |
| GET  | `/api/v1/patients` | 检索患者档案（按姓名/卡号/手机号） | ADMIN/DOCTOR/CASHIER |
| POST | `/api/v1/patients` | 新建患者档案（含 `allergyTags`） | ADMIN/DOCTOR/CASHIER |
| GET  | `/api/v1/patients/{id}` | 查询档案详情 | 本人或医护 |
| PUT  | `/api/v1/patients/{id}` | 更新档案与过敏标签 | ADMIN/DOCTOR/本人 |
| GET  | `/api/v1/patients/{id}/history` | 历次就诊、病历、处方与检查单归档 | 本人或医护 |

## 2. 科室资源与并发挂号 (`熊爽` · `feat/xiongshuang-resource-reg`)
| Method | Path | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| GET  | `/api/v1/departments` | 查询所有科室/检查室及当前排队人数 | 已登录 |
| POST | `/api/v1/departments` | 新增或编辑科室 | ADMIN |
| GET  | `/api/v1/schedules` | 按日期/科室查询医生排班与剩余号源 | 已登录 |
| POST | `/api/v1/schedules` | 创建医生排班（含总号源与挂号费） | ADMIN |
| POST | `/api/v1/registrations` | **并发安全挂号**（乐观锁扣 `remain_quota` + 自动生成待缴费挂号账单） | PATIENT/CASHIER/ADMIN |
| POST | `/api/v1/registrations/{id}/cancel` | 退号并回滚号源 | PATIENT/CASHIER/ADMIN |
| GET  | `/api/v1/registrations/my` | 我的挂号单列表 | PATIENT |

## 3. 医生工作站 (`熊梽巍` · `feat/xiongzhiwei-doctor-station`)
| Method | Path | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| POST | `/api/v1/doctor/duty-status` | 医生上下班/暂停接诊打卡 | DOCTOR |
| GET  | `/api/v1/doctor/summary` | 今日已接诊数、待诊数与剩余号源 | DOCTOR |
| GET  | `/api/v1/doctor/queue` | 当前待接诊患者队列 | DOCTOR |
| POST | `/api/v1/doctor/registrations/{regId}/call` | 叫号并切换状态为 `IN_CONSULT` | DOCTOR |
| POST | `/api/v1/doctor/records` | 保存/更新电子病历 | DOCTOR |
| POST | `/api/v1/doctor/prescriptions` | 开具电子处方（**内部强制先调 `/audit` 前置审方引擎**；若命中 `BLOCK` 返回 `422`） | DOCTOR |
| POST | `/api/v1/doctor/exam-orders` | 开具多项检查单（**内部自动调用 DAG 智能调度引擎计算最优路线**） | DOCTOR |
| POST | `/api/v1/doctor/registrations/{regId}/finish` | 完成本次接诊 | DOCTOR |

## 4. 收费结算与药房管理 (`龚宇瀚` · `feat/gongyuhan-billing-pharmacy`)
| Method | Path | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| GET  | `/api/v1/billing/pending` | 查询待缴费单据（挂号/处方/检查） | CASHIER/PATIENT/ADMIN |
| POST | `/api/v1/billing/{billId}/pay` | 完成缴费（事务同步更新业务单为 `PAID`/`SCHEDULED`） | CASHIER/PATIENT/ADMIN |
| GET  | `/api/v1/billing/records` | 缴费历史与当日收费汇总 | CASHIER/ADMIN |
| GET  | `/api/v1/pharmacy/drugs` | 药品列表与库存预警标识 | PHARMACIST/DOCTOR/ADMIN |
| POST | `/api/v1/pharmacy/drugs` | 新增/补货药品 | PHARMACIST/ADMIN |
| GET  | `/api/v1/pharmacy/prescriptions/pending` | 待发药已缴费处方队列 | PHARMACIST/ADMIN |
| POST | `/api/v1/pharmacy/prescriptions/{rxId}/dispense` | **确认发药（乐观锁自动扣减药品库存，不足返 `409`）** | PHARMACIST/ADMIN |
| POST | `/api/v1/scheduling/simulate-queue` | 动态调整各检查室排队人数（答辩现场演示路线重排） | ADMIN/DOCTOR/CASHIER |

## 5. 核心创新引擎 (`李青原` · `feat/lqy-core-engine`)
| Method | Path | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| POST | `/api/v1/audit/prescription` | 前置合理用药审方预检（返回 `PASS`/`WARN`/`BLOCK` + 命中规则明细 + 耗时 `ms`） | DOCTOR/PHARMACIST/ADMIN |
| POST | `/api/v1/scheduling/optimize` | 多项检查 DAG 智能调度（传入 `examCodes[]` + 可选实时队列覆盖，返回 `naiveOrder`, `optimizedOrder`, `naiveMinutes`, `optimizedMinutes`, `savedMinutes`, 每步步行/等待/原因） | 已登录 |
| GET  | `/api/v1/scheduling/exam-orders/{orderId}` | 查询某张检查单的智能就诊路线图 | 已登录 |
| GET  | `/api/v1/scheduling/exam-items` | 查询检查目录与医学 DAG 依赖边 | 已登录 |

## 6. 运营决策看板与答辩演示 (`张扬` · `feat/zhangyang-analytics-demo`)
| Method | Path | 说明 | 权限 |
| :--- | :--- | :--- | :--- |
| GET  | `/api/v1/analytics/overview` | 今日挂号量、营收、审方拦截次数、平均省时分钟数、低库存药品数 | ADMIN/DOCTOR |
| GET  | `/api/v1/analytics/dept-congestion` | 各科室实时排队人数、负荷率与拥堵预测等级 | 已登录 |
| GET  | `/api/v1/analytics/daily-revenue` | 近 7 日按业务类型（挂号/处方/检查）账单趋势 | ADMIN |
| POST | `/api/v1/demo/reset-rush-hour` | **一键重置“医院早高峰答辩剧场”演示场景**（需 `ADMIN` 权限） | ADMIN |
