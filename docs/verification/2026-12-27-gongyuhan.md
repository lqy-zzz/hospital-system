# 龚宇瀚 · 12 月 27 日开工验收记录

仓库为 lqy-zzz/hospital-system。个人分支 `feat/gongyuhan-billing-pharmacy` 已完成 fetch、切换与快进同步。验收版本为 `015428933420543ad24164a91cdc568f6c1458f5`，与远端相差 0 个提交。已核对 AGENTS.md、docs/schema.sql、docs/API_CONTRACT.md 第 4 节、跨模块联调约定及个人任务卡 v2.0。

## 现有代码和接口

以下接口统一以 `/api/v1` 开头。公共响应包含 `code`、`message`、`data`、`timestamp`。

| 操作 | 接口及关键字段 | 当前实现 |
|---|---|---|
| 查待缴 | GET /billing/pending，可选 patientId。返回 id、regId、bizType、bizId、amount、status 等 | 患者按当前登录人关联档案筛选。患者、收费员、管理员可访问。REG、RX、EXAM 分别为挂号、处方、检查。 |
| 支付 | POST /billing/{billId}/pay，传 payMethod，如 MOCK_CASH | billId 取待缴账单的 id。支付后账单 UNPAID → PAID。挂号保持 WAITING，对应医生队列按已付挂号费筛选。处方变为 PAID，检查单变为 SCHEDULED。 |
| 收款记录 | GET /billing/records，返回 records、todayTotal | 收费员、管理员可查。今日实收汇总当天已付账单的 amount。 |
| 查药品 | GET /pharmacy/drugs，含 stockQty、safetyStock、version、lowStock | 药师、医生、管理员可查。库存小于或等于安全线时预警。 |
| 新增或补货 | POST /pharmacy/drugs。补货传 id、stockQty；新增含 drugCode、name、category、spec、unit、price 等 | 药师、管理员可写。补货时 stockQty 表示本次增加的数量。 |
| 复核和发药 | GET /pharmacy/prescriptions/pending 返回 prescription 与 items。POST /pharmacy/prescriptions/{rxId}/dispense 使用处方 id | 药师、管理员可操作。成功后处方为 DISPENSED。逐项按 version 扣库存，任一项失败则整方回滚。 |
| 队列与路线 | POST /scheduling/optimize 传 examCodes、queueOverrides。POST /scheduling/simulate-queue 传 deptId、currentQueueCount | 前者为试算，后者更新实际检查室人数，允许管理员、医生、收费员写入。页面已有数字输入、手动重算、耗时对比和路线展示。 |

收费页和药房页目前都渲染 Pending 占位组件。12 月 28 日的首个页面任务是显示待缴挂号费、用账单 id 提交支付、刷新列表并验证对应医生入队。调度滑块、自动重算和确认写入属于后续任务。

## 交接人和验收口径

| 对接人 | 联调内容 |
|---|---|
| 熊爽（挂号） | 创建挂号后核对 regId 和 REG/UNPAID 账单。退号后核对待缴列表和旧账单状态。 |
| 熊梽巍（医生站） | 按同一 regId 核对缴费前后对应医生的队列，并核对正式处方、检查单的缴费状态。 |
| 李青原（调度后端、公共契约） | 核对试算与实际队列写入接口。公共契约变更及跨模块测试由组长处理。 |
| 张扬（看板） | 核对当日实收、低库存以及实际队列变化。临时试算应不影响看板。 |

交接关系依据仓库分工核实，以上为后续联调事项。

[个人任务卡](https://github.com/lqy-zzz/hospital-system/blob/015428933420543ad24164a91cdc568f6c1458f5/TASK_ASSIGNMENT.md) · [接口契约](https://github.com/lqy-zzz/hospital-system/blob/015428933420543ad24164a91cdc568f6c1458f5/docs/API_CONTRACT.md)

## 实测结果

- 后端在工作目录的 Microsoft JDK 21 上执行 `mvnw.cmd test`，结果为 BUILD SUCCESS。共 31 项，失败 0，错误 0，跳过 0。H2 测试覆盖未缴费时医生队列为空、缴费后仅对应医生可见、重复支付返回 409，以及发药并发与库存回滚。
- 前端按锁文件安装依赖后执行 `npm run build`。TypeScript 检查与 Vite 生产构建均通过，转换 2297 个模块，退出码 0。
- 12 月 27 日开工核对通过。业务源码未改动，个人分支工作区干净。
