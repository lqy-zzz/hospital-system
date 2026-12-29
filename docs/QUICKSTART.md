# SmartHIS 本地联调

五位队友都可以使用下面的命令。先确认当前分支包含 `backend/pom.xml` 和 `frontend/package-lock.json`。需要 Java 21 和自带 npm 的 Node.js 22 或 24。首次运行需要联网下载依赖。

## 1 用 H2 启动

在仓库根目录使用 PowerShell 7。第一行在终端 A 持续运行，第二、三行在终端 B 依次执行。

```powershell
Set-Location backend && .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=test"
Set-Location frontend && npm ci
npm run dev
```

打开 [前端](http://localhost:5173)、[Swagger UI](http://127.0.0.1:8080/swagger-ui.html) 或 [健康检查](http://127.0.0.1:8080/api/v1/health)。Vite 将 `/api` 转发到回环地址的 8080 端口。调试其他端口时在启动前设置 `$env:HIS_BACKEND`。H2 每次启动都从 [结构](schema.sql) 和 [种子](seed_demo.sql) 重建内存数据库。Maven 构建时直接复制这两个文件。

演示密码统一为 `123456`，仅限本机虚构数据。JWT 有效期两小时，签名密钥在进程启动时生成，后端重启后需要重新登录。Swagger 中先调用 `POST /api/v1/auth/login`，将返回的 `data.token` 粘贴到 Authorize。

| 角色 | 账号 | 推荐验证内容 |
| --- | --- | --- |
| 管理员 | admin | 检查调度、处方预检、查看用户、演示重置 |
| 医生 | dr_zhang、dr_li | 医生工作站接口、开方和检查申请 |
| 收费员 | cashier1 | 建档、挂号、收费 |
| 药师 | pharm1 | 按患者档案 ID 预检、待发药与库存 |
| 患者 | patient1 | 自己的挂号、缴费与就诊历史 |

五角色业务页面均可在网页操作。完整端到端请求示例见 [WorkflowTest](../backend/src/test/java/com/smarthis/WorkflowTest.java)。

## 2 复现核心演示

- 管理员登录后进入“检查调度”查看四项检查。将心电图室排队人数从 1 调到 50 再生成路线，观察第一站变化。模拟人数以科室 ID 为键，只影响本次请求。需要修改共享队列时，授权角色可调用 `POST /api/v1/scheduling/simulate-queue`，请求体为 `{"deptId":6,"currentQueueCount":50}`。
- 传统顺序按输入列表估算，可能不满足医学约束。智能路线只考虑已选项目之间的依赖。第一站步行时间记为 0，其后按楼层差和分区差计算。排队人数按初始快照估算，假设没有新患者插队。检查开始时间取步行与准备完成时刻、前置间隔到期时刻、队列消化完毕时刻三者最大值。
- 调度先按最小增量耗时展开合法节点，再根据当前最短总耗时剪枝。每次最多探索 50,000 个候选步骤，覆盖种子目录的全部合法排列。扩展到大目录时返回搜索预算内的最佳可行路线。节省分钟数保留真实差值，若不合法的输入顺序更短，界面会显示为满足约束多用的时间。
- 在处方审方页切换五个场景并点击“开始预检”。预检只查询数据。医生提交处方时会重新审方，阻断时返回 HTTP 422 和命中详情，保留拦截记录且不生成收费单。规则与建议均来自虚构的教学数据。
- 管理员的 `POST /api/v1/demo/reset-rush-hour` 恢复 8 个科室的排队人数、排班 3 的最后一个号和布洛芬 3 盒库存，保留业务流水。需要全新演示场景时重启 H2。

## 3 使用 MySQL 开发

默认 `dev` 连接本机 MySQL 的 `smarthis` 库。准备专用空库，按顺序导入 `docs/schema.sql` 和 `docs/seed_demo.sql`。**结构脚本包含 DROP TABLE，切勿导入有业务数据的库。** 通过当前终端的 `DB_URL`、`DB_USER`、`DB_PASSWORD` 环境变量覆盖数据库连接参数。进入 backend 执行 `.\mvnw.cmd spring-boot:run`。dev 不自动执行建表脚本，启动时仅补齐演示账号和替换占位哈希。

## 4 验收

在两个位于仓库根目录的终端分别执行。

```powershell
Set-Location backend && .\mvnw.cmd test
Set-Location frontend && npm run build
```

测试由 Surefire 自动启用 test 配置。Spring 7 的默认 Jupiter 扩展依赖 JUnit 6 API，本项目锁定 JUnit 5，通过 [IntegrationTest](../backend/src/test/java/com/smarthis/IntegrationTest.java) 使用 Spring Boot Test 上下文与依赖注入。新增集成测试可以继承该基类。

## 5 临床工作台演示与升级

1. 已有旧版实训数据库时先做好备份，在该库执行一次 [增量脚本](migrations/v1.2.sql)。空库继续使用完整结构与种子脚本。升级后应有 16 张表，原有挂号优先级均为 NORMAL。增量脚本不导入种子，不删除旧记录。
2. 用收费员选择“挂号与排班”，给赵测试办理张明远医生的当日挂号，在“收费结算”支付挂号费。切换医生账号，从“门诊服务队列”叫号。未缴费、离岗或已在接诊时不能再叫号。
3. 在患者全景核对红色过敏标签。点右侧体征图标录入测量值。在问诊病历中输入主诉，生成草稿，补全诊断、复核并保存。点箭头最小化，再点击带圆环的图标恢复。离页前保存病历。
4. 在医嘱篮中加入阿莫西林并填写演示用法，提交会阻断。修改药品后重新提交。选择前四项检查，核对传统 124 分钟、推荐 117 分钟。收费员结清处方与检查，药师确认发药。医生完诊后，患者可在“我的档案”查看本人全景。
5. 从“检查调度”观察另一组顺序，157 分钟降至 117 分钟。滑块只试算，点击写入并确认才会改变共享队列。管理员从“运营指挥台”查看收入和负荷，样本不足时预测显示破折号。

默认离线运行。只有同时配置环境变量 `AI_API_BASE`（兼容服务的版本根地址，以 /v1 结尾）和 `AI_API_KEY` 才会请求其 /chat/completions 路径。可选 `AI_MODEL`，默认 gpt-4o-mini。远端须用 HTTPS，本机回环地址可用 HTTP。只向模型提交固定症状词和追问指令。外部请求超过 5 秒或返回无效内容时退回本地模板。实训期间不使用真实患者数据，密钥不得写入仓库。

[查看五角色复测与浏览器截图](verification/o3/README.md)
