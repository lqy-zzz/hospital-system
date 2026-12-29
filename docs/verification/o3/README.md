# SmartHIS 临床工作台 v1.2 验收记录

本轮基于主干 `1023ecb`，对应本地 `feat/o3-clinical-redesign`。其父提交为 `6d1d436`，差异仅为重构提示、参考图和文档。未向远端推送。

## 1 自动化验证

在 backend 执行 `.\mvnw.cmd test`。使用 Java 21.0.8、Spring Boot 4.2.1、Spring Framework 7.1.1、Spring Security 7.2.1、MyBatis-Plus 3.5.19、SpringDoc 3.3.1、JUnit Jupiter 5.14.5 和 H2 2.5.252。默认配置使用独立 H2 内存库。另在临时 MySQL 8.4.10 空库通过数据源覆盖和 SQL 初始化复跑同一套测试，两个环境各通过 50 项。未操作现有开发库。

```text
[INFO] Tests run: 50, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

| 测试组 | 通过 | 核对内容 |
| --- | ---: | --- |
| 原始六组 | 37 | 并发 3、接诊 2、审方 7、库存 1、调度 9、工作流 15 |
| ClinicalTest | 11 | 体征增删改查、阈值、身份及关联校验、分诊、优先级、病历草稿 |
| SummaryWriterTest | 2 | 离线、仅传固定症状词、本机兼容接口和故障回退 |

在 frontend 执行 `npm run build`。Node.js 24.24.0、React 19.3.1、TypeScript 5.9.3、Vite 6.4.6、Tailwind CSS 4.3.5、lucide-react 0.544.0、ECharts 5.6.0。

```text
tsc --noEmit && vite build
vite v6.4.6 building for production...
✓ 2307 modules transformed.
✓ built in 7.36s
```

[查看两次 Maven 测试汇总与前端构建输出](build.txt)。

另在隔离库导入 1023ecb 版结构与种子，插入一条挂号后执行 [v1.2 迁移](../../migrations/v1.2.sql)。查询版本、表数、挂号单号、分诊优先级和挂号费，结果为 `8.4.10  16  demo-migrate  NORMAL  15.00`。旧数据保留，新增列按默认值填充。

## 2 浏览器联调

使用无头 Edge 和 Playwright。先通过本机接口准备四笔已缴费挂号、一条完诊记录与优先级。随后从浏览器登录医生、收费员、药师、患者和管理员。最终复测记录 198 次页面接口响应，唯一的非 2xx 是预期的正式处方 422，未捕获页面异常。

| 场景 | 核对结果与证据 |
| --- | --- |
| 医生与患者 | [服务队列](queue.png)包含当前接诊、常规与优先候诊、缺失过敏史提示和已完诊记录。[患者全景](chart.png)可恢复已保存的病历，体温 37.8 标红。最小化再展开草稿仍在，完诊后打开另一患者无旧主诉。 |
| 审方与医嘱 | [独立预检](audit.png)返回阻断，[正式开方](blocked.png)弹窗显示原因。调整演示药品后正常出单，前四项检查按表单序 124→117 分钟。 |
| 收费与发药 | [收费结算](billing.png)中，4 × 15.00 + 22.80 + 483.00 = 565.80 元。[西药房](pharmacy.png)复核后确认发药，接口回查阿奇霉素由 80 盒变为 79 盒。 |
| 导诊与看板 | [三层路线](route.png)演示序 157→117 分钟，节省 40 分钟。[运营指挥台](analytics.png)显示同一实收。医生访问看板未请求七日营收。管理员打开重置弹窗后取消。 |
| 权限与适配 | 收费员直达详情、患者访问他人档案均被拒绝。患者查看本人无医生工具栏。管理员快搜卡号直达林远航并核对收缩压上箭头，快速建档成功。患者完成挂号与退号。[866 像素看板](analytics-866.png)断言横轴单位边界在图内。[390 像素全景](mobile-chart.png)和[移动抽屉](mobile-drawer.png)无整页水平溢出。 |

### 本机复现

需要仓库依赖、Python 的 Playwright 包和本机 Edge。分别从仓库根目录启动以下三个 PowerShell 终端，先等后端和前端启动完成，再执行脚本。仅用于全新的 H2 实训实例，脚本会写入虚构业务记录。重复执行前重启后端。复测截图写入 `.tools.local/o3-replay`。

```powershell
# 终端一
Set-Location backend
$env:AI_API_BASE = $null
$env:AI_API_KEY = $null
$env:SPRING_DATASOURCE_URL = $null
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=test" "-Dspring-boot.run.arguments=--server.port=18783 --server.address=127.0.0.1"

# 终端二
Set-Location frontend
$env:HIS_BACKEND = 'http://127.0.0.1:18783'
npm run dev -- --host 127.0.0.1 --port 15783 --strictPort

# 终端三
python docs/verification/o3/replay.py --fresh-h2
```

## 3 组长合并复核

1. 在空库用完整脚本，在已备份的旧库只执行一次 [增量迁移](../../migrations/v1.2.sql)。旧表字段保留，新建 patient_vital 表，registration 增加 triage_priority。
2. 核对[接口契约第 8 节](../../API_CONTRACT.md#8-患者全景与临床工作区)，特别是管理员纠错权限、医生费用展示和分诊确认写入。外部模型只用本地模拟接口验证，未调用真实模型。教学症状匹配不解析否定句和病史，不能作为实际临床分诊依据。
3. 在功能分支复跑自动化，确认迁移和实训截图后通过 PR 合并。完整变更按路径见[文件清单](files.md)。
