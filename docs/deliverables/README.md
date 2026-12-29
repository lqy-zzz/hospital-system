# 医院系统 SmartHIS 文档交付体系索引

[临床工作台验收记录和截图](../verification/o3/README.md) · [旧库增量升级](../migrations/v1.2.sql)

## 1 文档格式统一规范

本目录及仓库中所有正式文档均严格执行以下实训排版标准：

- 字体规范：中文标题及各级标题使用黑体（`SimHei`），正文使用宋体（`SimSun`），英文与数字统一使用 `Times New Roman`；
- 字号层级：一级标题三号（`16 pt`），二级标题四号（`14 pt`），三级与四级标题小四号（`12 pt`），正文小四号（`12 pt`）；
- 段落规范：正文首行缩进 2 字符、`1.5` 倍行距；各级标题段前段后适当留白并设置与下段同页；
- 页码规范：封面无页码；摘要与目录单独使用大写罗马数字（`Ⅰ、Ⅱ、Ⅲ`）底部居中；正文从 `1` 起使用阿拉伯数字（`1、2、3`）底部居中；
- 层级编号：严格采用 `1` / `1.1` / `1.1.1` / `1.1.1.1`。

## 2 核心汇报与八大实训交付文档清单

| 序号 | 文档名称 | 当前状态 | Word / 在线文档 |
| :---: | :--- | :--- | :--- |
| 00 | 系统流程与设计定稿方案（5 分钟汇报版，含 6 幅工程图与临床工作台实测图） | 已完成 | [定稿方案 Word](00_SmartHIS系统流程与设计定稿方案.docx) · [在线版](00_SmartHIS系统流程与设计定稿方案.md) |
| 01 | 项目立项书 | 已完成 | [立项书](01_项目立项书.docx) |
| 02 | 需求规格说明书（SRS） | 已完成（对齐 v1.2） | [需求规格](02_需求规格说明书_SRS.docx) |
| 03 | 用例图与业务流程图说明书（含 4 幅高清图） | 已完成（对齐 v1.2） | [用例与流程](03_用例图与业务流程图说明书.docx) |
| 04 | 系统概要设计说明书（含架构图与 14 组 16 表 E-R 图） | 已完成 | [概要设计](04_系统概要设计说明书.docx) |
| 05 | 系统详细设计说明书（含核心算法伪代码与 SQL） | 已完成（对齐 v1.2） | [详细设计](05_系统详细设计说明书.docx) |
| 06 | 测试计划与测试用例说明书 | 已完成（50 项自动化与五角色实测） | [测试计划](06_测试计划与测试用例说明书.docx) |
| 07 | 部署运维手册 | 已完成 | [部署运维](07_部署运维手册.docx) |
| 08 | 答辩材料（PPT 12 页大纲 + 3 分钟剧本 + 10 问 + 4 图） | 已完成 | [答辩材料](08_答辩材料_演讲稿与3分钟演示剧本.docx) |

## 3 仓库配套技术文档（已同步转换为统一 Word 格式）

| 序号 | 对应源文件 | Word 规范版 |
| :---: | :--- | :--- |
| 配套 01 | [README.md](../../README.md) | [项目总览与协作指南](配套技术文档/配套01_项目总览与协作指南.docx) |
| 配套 02 | [AGENTS.md](../../AGENTS.md) | [工程规范与多 Agent 协作宪法](配套技术文档/配套02_工程规范与多Agent协作宪法_AGENTS.docx) |
| 配套 03 | [API_CONTRACT.md](../API_CONTRACT.md) | [统一接口契约 v1.2](配套技术文档/配套03_统一接口契约_API_CONTRACT.docx) |
| 配套 04 | [CODEX_MASTER_PROMPT.md](../CODEX_MASTER_PROMPT.md) | [Codex 主控启动提示词](配套技术文档/配套04_Codex主控启动提示词.docx) |
| 配套 05 | [QUICKSTART.md](../QUICKSTART.md) | [快速启动指南](配套技术文档/配套05_快速启动指南_QUICKSTART.docx) |
| 配套 06 | [REQUIREMENT_RESEARCH_GUIDE.md](../REQUIREMENT_RESEARCH_GUIDE.md) | [需求调研与角色建模实操手册](配套技术文档/配套06_需求调研与角色建模实操手册.docx) |
| 配套 07 | [验收 README](../verification/README.md) · [联调记录](../verification/INTEGRATION.md) | [核心引擎与联调验收记录（含 7 张实测图）](配套技术文档/配套07_核心引擎与联调验收记录.docx) |
| 配套 08 | [CODEX_O3_REDESIGN_PROMPT.md](../CODEX_O3_REDESIGN_PROMPT.md) | [Codex × OpenMRS O3 中文临床重构主控指令](配套技术文档/配套08_Codex_O3临床级重构主控指令.docx) |
| 组长任务卡 | [TASK_ASSIGNMENT.md](../../TASK_ASSIGNMENT.md)（见各分支根目录） | `TASK_ASSIGNMENT.docx`（各分支独立维护） |

## 4 工程图目录说明

| 说明书 | 工程图原图 |
| --- | --- |
| 00 定稿方案 / 03 用例与流程 | [系统总用例](diagrams/01_use_case_diagram.png) · [门诊全闭环泳道](diagrams/02_outpatient_swimlane.png) · [DAG 调度](diagrams/03_dag_scheduling_flow.png) · [前置审方](diagrams/04_prescription_audit_flow.png) |
| 00 定稿方案 / 04 概要设计 | [系统分层架构](diagrams/05_system_architecture.png) · [数据库 E-R 图](diagrams/06_er_diagram.png) |

数据库表名和字段以 [schema.sql](../schema.sql) 为准。脚本按 14 组业务对象组织，处方和检查申请各对应两张表，共 16 张物理表。
