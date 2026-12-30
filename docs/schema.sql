-- ============================================================================
-- 医院系统 SmartHIS 核心数据库结构 (MySQL 8.4 / 8.0, 兼容 H2 MySQL Mode)
-- 权威版本：v1.3 — 仅组长李青原可修改，其余成员只读引用
-- 字符集：utf8mb4 / utf8mb4_0900_ai_ci
-- ============================================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------------------------------------------------------
-- 1. sys_user — 系统用户与 5 角色 RBAC 账户
-- role: ADMIN | DOCTOR | CASHIER | PHARMACIST | PATIENT
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS sys_user;
CREATE TABLE sys_user (
    duty_date           DATE,
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username        VARCHAR(50)  NOT NULL UNIQUE COMMENT '登录账号',
    password_hash   VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希',
    real_name       VARCHAR(50)  NOT NULL COMMENT '真实姓名',
    role            VARCHAR(20)  NOT NULL COMMENT 'ADMIN/DOCTOR/CASHIER/PHARMACIST/TECH/PATIENT',
    phone           VARCHAR(20)           COMMENT '联系电话',
    dept_id         BIGINT                COMMENT '所属科室（医生/药房关联）',
    on_duty_status  VARCHAR(20)  NOT NULL DEFAULT 'OFF_DUTY' COMMENT '医生打卡状态: ON_DUTY/PAUSED/OFF_DUTY',
    enabled         TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用',
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    pending_review TINYINT(1) NOT NULL DEFAULT 0 COMMENT '待审核的员工申请',
    credential_version INT NOT NULL DEFAULT 0 COMMENT '密码重置时递增，吊销旧会话',
    reset_code_hash CHAR(64) COMMENT '一次性重置码摘要',
    reset_expires_at DATETIME COMMENT '重置码失效时间',
    INDEX idx_user_role (role),
    INDEX idx_user_dept (dept_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统用户与角色表';

-- ----------------------------------------------------------------------------
-- 2. patient_profile — 患者档案（含过敏史标签供前置审方）
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS patient_profile;
CREATE TABLE patient_profile (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT       UNIQUE   COMMENT '关联 sys_user.id（患者账号可空，支持窗口建档）',
    patient_no      VARCHAR(32)  NOT NULL UNIQUE COMMENT '就诊卡号/病历号',
    name            VARCHAR(50)  NOT NULL,
    gender          VARCHAR(10)  NOT NULL COMMENT 'MALE/FEMALE/OTHER',
    birth_date      DATE                  COMMENT '出生日期',
    phone           VARCHAR(20)           COMMENT '手机号',
    id_card_masked  VARCHAR(30)           COMMENT '脱敏证件号（演示用，严禁存真实身份证）',
    allergy_tags    VARCHAR(255)          COMMENT '过敏标签，逗号分隔，如: 青霉素,磺胺类',
    blood_type      VARCHAR(10)           COMMENT '血型',
    emergency_note  VARCHAR(255)          COMMENT '既往病史/特殊提示',
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_patient_name (name),
    INDEX idx_patient_phone (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='患者基础档案表';

-- ----------------------------------------------------------------------------
-- 3. department — 科室与检查室空间属性（支持步行距离与拥堵计算）
-- dept_type: OUTPATIENT(门诊) | EXAM(医技检查) | PHARMACY(药房) | CASHIER(收费)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS department;
CREATE TABLE department (
    am_minutes          INT NOT NULL DEFAULT 180,
    pm_minutes          INT NOT NULL DEFAULT 180,
    return_percent      INT NOT NULL DEFAULT 10,
    id                  BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    code                VARCHAR(32)  NOT NULL UNIQUE COMMENT '科室编码，如 CARDIOLOGY / CT / LAB',
    name                VARCHAR(60)  NOT NULL COMMENT '科室名称',
    dept_type           VARCHAR(20)  NOT NULL COMMENT 'OUTPATIENT/EXAM/PHARMACY/CASHIER',
    building            VARCHAR(30)  NOT NULL DEFAULT '门诊楼' COMMENT '楼栋',
    floor_no            INT          NOT NULL DEFAULT 1 COMMENT '楼层号（用于步行时间估算）',
    zone_index          INT          NOT NULL DEFAULT 1 COMMENT '同楼层分区坐标 1~10',
    avg_service_minutes INT          NOT NULL DEFAULT 10 COMMENT '单人次平均耗时(分钟)',
    current_queue_count INT          NOT NULL DEFAULT 0 COMMENT '当前实时排队人数（演示可模拟）',
    enabled             TINYINT(1)   NOT NULL DEFAULT 1,
    created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='科室与空间资源表';

-- ----------------------------------------------------------------------------
-- 4. doctor_schedule — 医生排班与号源池（乐观锁防超卖）
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS doctor_schedule;
CREATE TABLE doctor_schedule (
    id              BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    doctor_id       BIGINT        NOT NULL COMMENT '关联 sys_user.id',
    dept_id         BIGINT        NOT NULL COMMENT '关联 department.id',
    work_date       DATE          NOT NULL COMMENT '出诊日期',
    time_slot       VARCHAR(16)   NOT NULL COMMENT 'AM / PM / NIGHT',
    total_quota     INT           NOT NULL DEFAULT 30 COMMENT '总号源数',
    remain_quota    INT           NOT NULL DEFAULT 30 COMMENT '剩余号源数',
    reg_fee         DECIMAL(10,2) NOT NULL DEFAULT 15.00 COMMENT '挂号费',
    status          VARCHAR(20)   NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/FULL/CLOSED',
    version         INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_doctor_slot (doctor_id, work_date, time_slot),
    INDEX idx_schedule_date_dept (work_date, dept_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='医生排班与号源池表';

-- ----------------------------------------------------------------------------
-- 5. registration — 门诊挂号记录
-- status: WAITING(待叫号) | IN_CONSULT(接诊中) | WAIT_EXAM(待检查) | RETURN_WAIT(待复诊) | COMPLETED(已诊毕) | CANCELLED(已退号)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS registration;
CREATE TABLE registration (
    id              BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    reg_no          VARCHAR(32)   NOT NULL UNIQUE COMMENT '挂号流水号',
    patient_id      BIGINT        NOT NULL,
    schedule_id     BIGINT        NOT NULL,
    dept_id         BIGINT        NOT NULL,
    doctor_id       BIGINT        NOT NULL,
    queue_number    INT           NOT NULL COMMENT '就诊队列序号',
    reg_fee         DECIMAL(10,2) NOT NULL,
    status          VARCHAR(20)   NOT NULL DEFAULT 'WAITING',
    triage_priority VARCHAR(16) NOT NULL DEFAULT 'NORMAL',
    checked_in_at   DATETIME               COMMENT '取号/签到时间',
    consult_start   DATETIME               COMMENT '开始接诊时间',
    consult_end     DATETIME               COMMENT '结束接诊时间',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_reg_patient (patient_id),
    INDEX idx_reg_doctor_status (doctor_id, status),
    INDEX idx_reg_dept_date (dept_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门诊挂号单表';

-- ----------------------------------------------------------------------------
-- 6. medical_record — 电子病历
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS medical_record;
CREATE TABLE medical_record (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    reg_id          BIGINT       NOT NULL UNIQUE COMMENT '关联 registration.id',
    patient_id      BIGINT       NOT NULL,
    doctor_id       BIGINT       NOT NULL,
    chief_complaint VARCHAR(500) NOT NULL COMMENT '主诉',
    present_illness TEXT                  COMMENT '现病史',
    diagnosis       VARCHAR(300) NOT NULL COMMENT '临床诊断',
    advice          VARCHAR(500)          COMMENT '医嘱建议',
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_mr_patient (patient_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='电子病历表';

-- ----------------------------------------------------------------------------
-- 7. drug — 药品字典与库存（乐观锁防超卖）
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS drug_batch;
create table if not exists drug_batch (
 id bigint auto_increment primary key, drug_id bigint not null, batch_no varchar(48) not null,
 expires_on date not null, remaining int not null, unique(drug_id,batch_no)
);

DROP TABLE IF EXISTS drug;
CREATE TABLE drug (
    id              BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    drug_code       VARCHAR(32)   NOT NULL UNIQUE COMMENT '药品编码',
    pharmacy_type   VARCHAR(8) NOT NULL DEFAULT 'WEST',
    name            VARCHAR(100)  NOT NULL COMMENT '药品名称',
    category        VARCHAR(50)   NOT NULL COMMENT '药理分类（如 青霉素类/头孢类/抗凝药）',
    spec            VARCHAR(80)   NOT NULL COMMENT '规格（如 0.5g*24粒/盒）',
    unit            VARCHAR(20)   NOT NULL COMMENT '单位（盒/瓶/支）',
    price           DECIMAL(10,2) NOT NULL COMMENT '单价',
    max_single_dose INT           NOT NULL DEFAULT 10 COMMENT '单次处方推荐最大数量（超量预警用）',
    stock_qty       INT           NOT NULL DEFAULT 0 COMMENT '当前库存',
    safety_stock    INT           NOT NULL DEFAULT 20 COMMENT '安全库存预警线',
    version         INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    enabled         TINYINT(1)    NOT NULL DEFAULT 1,
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_drug_category (category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='药品字典与库存表';

-- ----------------------------------------------------------------------------
-- 8. drug_audit_rule — 前置合理用药审方规则库（创新点②）
-- rule_type: ALLERGY(过敏拦截) | INTERACTION(配伍禁忌) | DUPLICATE(重复用药) | OVERDOSE(超量预警)
-- severity: BLOCK(红牌阻断) | WARN(橙色预警)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS drug_audit_rule;
CREATE TABLE drug_audit_rule (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    rule_code       VARCHAR(32)  NOT NULL UNIQUE,
    rule_type       VARCHAR(20)  NOT NULL COMMENT 'ALLERGY/INTERACTION/DUPLICATE/OVERDOSE',
    severity        VARCHAR(10)  NOT NULL COMMENT 'BLOCK/WARN',
    target_a        VARCHAR(80)  NOT NULL COMMENT '过敏关键词或药品A编码/分类',
    target_b        VARCHAR(80)           COMMENT '药品B编码/分类（过敏规则可为空）',
    reason          VARCHAR(300) NOT NULL COMMENT '阻断/预警说明',
    suggestion      VARCHAR(300)          COMMENT '给医生的调整建议',
    enabled         TINYINT(1)   NOT NULL DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='合理用药前置审方规则表';

-- ----------------------------------------------------------------------------
-- 9. prescription & prescription_item — 电子处方主表与明细
-- status: AUDIT_BLOCKED | PENDING_REVIEW | RETURNED | REPLACED | PENDING_PAY | PAID | DISPENSED | CANCELLED
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS prescription;
CREATE TABLE prescription (
    dose_count          INT,
    preparation         VARCHAR(200),
    id              BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    rx_no           VARCHAR(32)   NOT NULL UNIQUE COMMENT '处方号',
    pharmacy_type   VARCHAR(8) NOT NULL DEFAULT 'WEST',
    reg_id          BIGINT        NOT NULL,
    patient_id      BIGINT        NOT NULL,
    doctor_id       BIGINT        NOT NULL,
    total_amount    DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    audit_status    VARCHAR(20)   NOT NULL DEFAULT 'PASS' COMMENT 'PASS/WARN/BLOCK',
    audit_summary   VARCHAR(1000)          COMMENT '前置审方结果 JSON 或摘要',
    reviewed_by         BIGINT,
    reviewed_at         DATETIME,
    review_note         VARCHAR(500),
    replaces_id         BIGINT,
    status          VARCHAR(20)   NOT NULL DEFAULT 'PENDING_PAY',
    dispensed_by    BIGINT                 COMMENT '发药药师 sys_user.id',
    dispensed_at    DATETIME               COMMENT '发药时间',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_rx_reg (reg_id),
    INDEX idx_rx_status (status),
    INDEX idx_rx_patient (patient_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='电子处方主表';

DROP TABLE IF EXISTS prescription_item;
CREATE TABLE prescription_item (
    id              BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    prescription_id BIGINT        NOT NULL,
    drug_id         BIGINT        NOT NULL,
    drug_name       VARCHAR(100)  NOT NULL,
    qty             INT           NOT NULL,
    unit_price      DECIMAL(10,2) NOT NULL,
    dosage_usage    VARCHAR(200)  NOT NULL COMMENT '用法用量，如 每日3次 每次1粒 饭后',
    subtotal        DECIMAL(10,2) NOT NULL,
    INDEX idx_rxi_rx (prescription_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='处方药品明细表';

-- ----------------------------------------------------------------------------
-- 10. exam_item — 医技检查项目目录
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS exam_item;
CREATE TABLE exam_item (
    id                  BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    category            VARCHAR(32)   NOT NULL DEFAULT '其他检查',
    exam_code           VARCHAR(32)   NOT NULL UNIQUE COMMENT '检查编码，如 BLOOD_FAST/US_ABD/CT_CHEST/ECG',
    name                VARCHAR(80)   NOT NULL,
    dept_id             BIGINT        NOT NULL COMMENT '所属检查科室 department.id',
    duration_minutes    INT           NOT NULL DEFAULT 10 COMMENT '单项检查平均耗时(分钟)',
    prep_minutes        INT           NOT NULL DEFAULT 0 COMMENT '前置准备耗时(如憋尿30分钟)',
    requires_fasting    TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否需要空腹',
    price               DECIMAL(10,2) NOT NULL DEFAULT 50.00,
    enabled             TINYINT(1)    NOT NULL DEFAULT 1,
    INDEX idx_exam_dept (dept_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='医技检查项目目录表';

-- ----------------------------------------------------------------------------
-- 11. exam_dependency — 医学检查前置依赖 DAG 规则（创新点①）
-- 表示 before_exam_code 必须在 after_exam_code 之前完成
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS exam_dependency;
CREATE TABLE exam_dependency (
    id                  BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    before_exam_code    VARCHAR(32)  NOT NULL COMMENT '前置检查编码',
    after_exam_code     VARCHAR(32)  NOT NULL COMMENT '后置检查编码',
    min_gap_minutes     INT          NOT NULL DEFAULT 0 COMMENT '两项之间最小间隔(分钟)',
    reason              VARCHAR(200) NOT NULL COMMENT '医学原因，如 空腹抽血须在进食/造影前完成',
    UNIQUE KEY uk_exam_edge (before_exam_code, after_exam_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='检查项目医学前置约束边(DAG)';

-- ----------------------------------------------------------------------------
-- 12. exam_order & exam_schedule_plan — 检查申请单与智能排程方案
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS exam_order;
CREATE TABLE exam_order (
    appointment_date    DATE,
    refund_amount       DECIMAL(10,2),
    refund_reason       VARCHAR(200),
    refunded_at         DATETIME,
    refunded_by         BIGINT,
    id                  BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_no            VARCHAR(32)   NOT NULL UNIQUE,
    reg_id              BIGINT        NOT NULL,
    patient_id          BIGINT        NOT NULL,
    doctor_id           BIGINT        NOT NULL,
    total_amount        DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    naive_minutes       INT                    COMMENT '传统顺序预计总耗时(分钟)',
    optimized_minutes   INT                    COMMENT 'DAG 智能调度预计总耗时(分钟)',
    saved_minutes       INT                    COMMENT '预计节省分钟数',
    status              VARCHAR(20)   NOT NULL DEFAULT 'PENDING_PAY' COMMENT 'PENDING_PAY/SCHEDULED/DONE/CANCELLED',
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_eo_reg (reg_id),
    INDEX idx_eo_patient (patient_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='检查申请单主表';

DROP TABLE IF EXISTS exam_schedule_plan;
CREATE TABLE exam_schedule_plan (
    handover_from       BIGINT,
    handover_at         DATETIME,
    id                  BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    exam_order_id       BIGINT      NOT NULL,
    input_order         INT         COMMENT '医生原始勾选顺序',
    finished_at         DATETIME    COMMENT '检查完成时间',
    technician_id       BIGINT,
    arrived_at          DATETIME,
    missed_at           DATETIME,
    call_round          INT NOT NULL DEFAULT 0,
    called_at           DATETIME,
    report_text         VARCHAR(2000),
    step_order          INT         NOT NULL COMMENT '推荐执行顺序 1,2,3...',
    exam_code           VARCHAR(32) NOT NULL,
    order_price     DECIMAL(10,2),
    exam_name           VARCHAR(80) NOT NULL,
    dept_id             BIGINT      NOT NULL,
    floor_no            INT         NOT NULL,
    queue_ahead         INT         NOT NULL DEFAULT 0 COMMENT '排程时刻前方排队人数',
    walk_minutes        INT         NOT NULL DEFAULT 0 COMMENT '从上一站步行耗时',
    wait_minutes        INT         NOT NULL DEFAULT 0 COMMENT '预计排队等待耗时',
    service_minutes     INT         NOT NULL DEFAULT 0 COMMENT '检查本身耗时',
    start_offset_min    INT         NOT NULL DEFAULT 0 COMMENT '相对开始偏移(分钟)',
    end_offset_min      INT         NOT NULL DEFAULT 0 COMMENT '相对结束偏移(分钟)',
    reason              VARCHAR(200)         COMMENT '推荐原因说明',
    status              VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/CALLED/DONE',
    INDEX idx_esp_order (exam_order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='多项检查智能调度明细表';

-- ----------------------------------------------------------------------------
-- 13. billing_record — 收费结算与每日账单
-- biz_type: REG(挂号费) | RX(处方费) | EXAM(检查费)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS billing_record;
CREATE TABLE billing_record (
    id              BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    bill_no         VARCHAR(32)   NOT NULL UNIQUE COMMENT '收费单号',
    reg_id          BIGINT        NOT NULL,
    patient_id      BIGINT        NOT NULL,
    biz_type        VARCHAR(16)   NOT NULL COMMENT 'REG/RX/EXAM',
    biz_id          BIGINT        NOT NULL COMMENT '关联业务主键ID',
    amount          DECIMAL(10,2) NOT NULL,
    pay_method      VARCHAR(20)   NOT NULL DEFAULT 'MOCK_CASH' COMMENT 'MOCK_CASH/MOCK_WECHAT/MOCK_ALIPAY',
    status          VARCHAR(20)   NOT NULL DEFAULT 'UNPAID' COMMENT 'UNPAID/PAID/REFUNDED',
    cashier_id      BIGINT                 COMMENT '收费员 sys_user.id',
    paid_at         DATETIME,
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_bill_date_status (paid_at, status),
    INDEX idx_bill_patient (patient_id),
    INDEX idx_bill_biz (biz_type, biz_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收费结算记录表';

DROP TABLE IF EXISTS patient_vital;
CREATE TABLE patient_vital (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    patient_id BIGINT NOT NULL,
    reg_id BIGINT,
    temperature DECIMAL(4,1) NOT NULL,
    systolic_bp INT NOT NULL,
    diastolic_bp INT NOT NULL,
    heart_rate INT NOT NULL,
    spo2 INT NOT NULL,
    respiratory_rate INT NOT NULL,
    abnormal_flag TINYINT NOT NULL,
    recorded_by BIGINT NOT NULL,
    recorded_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_vital_patient_time (patient_id, recorded_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门诊生命体征';

SET FOREIGN_KEY_CHECKS = 1;
