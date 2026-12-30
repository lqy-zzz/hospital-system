-- ============================================================================
-- SmartHIS 早高峰答辩剧场种子数据 (Seed Demo)
-- 注意：全部为本地实训虚构演示数据，严禁使用真实患者隐私信息
-- 默认演示密码统一为：123456（由后端初始化时以 BCrypt 写入；SQL 占位哈希仅供结构参考，
-- 后端启动 DataInitializer 若检测到演示账号缺失或为占位符，会自动用 BCryptPasswordEncoder("123456") 写入）
-- ============================================================================

SET NAMES utf8mb4;

-- 1. 科室与空间属性（模拟门诊楼 1F~3F 早高峰排队状态）
INSERT INTO department (id, code, name, dept_type, building, floor_no, zone_index, avg_service_minutes, current_queue_count) VALUES
(1,  'INTERNAL', '呼吸与全科门诊', 'OUTPATIENT', '门诊楼', 2, 2, 10, 8),
(2,  'CARDIO',   '心内科门诊',     'OUTPATIENT', '门诊楼', 2, 6, 12, 5),
(3,  'LAB_FAST', '空腹检验科',     'EXAM',       '门诊楼', 1, 2,  4, 6),
(4,  'US_ABD',   '腹部B超室',      'EXAM',       '门诊楼', 3, 2,  8, 12),
(5,  'CT_ROOM',  '影像CT室',       'EXAM',       '门诊楼', 1, 8,  6, 18),
(6,  'ECG_ROOM', '心电图室',       'EXAM',       '门诊楼', 2, 8,  5, 1),
(7,  'PHARMACY', '门诊西药房',     'PHARMACY',   '门诊楼', 1, 5,  3, 7),
(8,  'CASHIER',  '综合收费窗口',   'CASHIER',    '门诊楼', 1, 4,  2, 4);

-- 2. 5 角色演示账号（真实 BCrypt 由后端 DataInitializer 确保同步为 123456）
INSERT INTO sys_user (id, username, password_hash, real_name, role, phone, dept_id, on_duty_status) VALUES
(1, 'admin',      '$2a$10$DEMO_PLACEHOLDER_HASH_REPLACED_ON_BOOT', '系统管理员', 'ADMIN',      '13800000001', NULL, 'ON_DUTY'),
(2, 'dr_zhang',   '$2a$10$DEMO_PLACEHOLDER_HASH_REPLACED_ON_BOOT', '张明远医生', 'DOCTOR',     '13800000002', 1,    'ON_DUTY'),
(3, 'dr_li',      '$2a$10$DEMO_PLACEHOLDER_HASH_REPLACED_ON_BOOT', '李清岚医生', 'DOCTOR',     '13800000003', 2,    'ON_DUTY'),
(4, 'cashier1',   '$2a$10$DEMO_PLACEHOLDER_HASH_REPLACED_ON_BOOT', '王慧收费员', 'CASHIER',    '13800000004', 8,    'ON_DUTY'),
(5, 'pharm1',     '$2a$10$DEMO_PLACEHOLDER_HASH_REPLACED_ON_BOOT', '陈安药师',   'PHARMACIST', '13800000005', 7,    'ON_DUTY'),
(6, 'patient1',   '$2a$10$DEMO_PLACEHOLDER_HASH_REPLACED_ON_BOOT', '赵测试',     'PATIENT',    '13800000006', NULL, 'OFF_DUTY');

-- 本地演示库的两名示例医生已完成当日打卡，团队库不执行此脚本。
UPDATE sys_user SET duty_date = CURRENT_DATE WHERE id IN (2,3) AND role='DOCTOR' AND on_duty_status='ON_DUTY';

-- 3. 患者档案（1 号演示患者特意标注青霉素过敏，答辩一键触发红牌拦截！）
INSERT INTO patient_profile (id, user_id, patient_no, name, gender, birth_date, phone, id_card_masked, allergy_tags, blood_type, emergency_note) VALUES
(1, 6,    'P20261227001', '赵测试', 'MALE',   '1998-05-12', '13800000006', '5101**********0011', '青霉素', 'A', '青霉素类药物严重皮疹过敏史'),
(2, NULL, 'P20261227002', '周嘉禾', 'FEMALE', '1990-11-03', '13900000007', '5101**********0022', '',       'O', '无已知药物过敏史'),
(3, NULL, 'P20261227003', '林远航', 'MALE',   '1965-03-21', '13900000008', '5101**********0033', '磺胺类', 'B', '长期服用抗凝药华法林');

-- 4. 药品字典（含乐观锁库存与青霉素/配伍禁忌演示药）
INSERT INTO drug (id, drug_code, name, category, spec, unit, price, max_single_dose, stock_qty, safety_stock) VALUES
(1, 'AMOX_500',  '阿莫西林胶囊',     '青霉素类', '0.5g*24粒',  '盒', 18.50, 3, 120, 20),
(2, 'CEF_250',   '头孢克肟分散片',   '头孢类',   '0.1g*12片',  '盒', 26.00, 3, 95,  20),
(3, 'AZITH_250', '阿奇霉素片',       '大环内酯', '0.25g*6片',  '盒', 22.80, 2, 80,  15),
(4, 'WARF_25',   '华法林钠片',       '抗凝药',   '2.5mg*60片', '瓶', 12.00, 2, 40,  10),
(5, 'ASP_100',   '阿司匹林肠溶片',   'NSAIDs',   '100mg*30片', '盒', 16.50, 3, 150, 30),
(6, 'PARA_500',  '对乙酰氨基酚片',   '解热镇痛', '0.5g*20片',  '盒', 9.80,  3, 200, 40),
(7, 'IBUP_200',  '布洛芬缓释胶囊',   '解热镇痛', '0.3g*20粒',  '盒', 19.20, 2, 3,   15); -- 故意低库存用于防超卖压测演示

-- 5. 前置合理用药审方规则库（创新点②）
INSERT INTO drug_audit_rule (rule_code, rule_type, severity, target_a, target_b, reason, suggestion) VALUES
('R_ALLERGY_PEN',  'ALLERGY',     'BLOCK', '青霉素',   '青霉素类',  '患者档案记录有【青霉素】过敏史，禁止开具青霉素类药物！', '建议更换为大环内酯类（如阿奇霉素）或评估后使用其他替代药。'),
('R_ALLERGY_SUL',  'ALLERGY',     'BLOCK', '磺胺类',   '磺胺类',    '患者有【磺胺类】过敏史，禁止开具磺胺类制剂！',           '请选择非磺胺类抗菌药。'),
('R_DDI_WARF_ASP', 'INTERACTION', 'BLOCK', 'WARF_25',  'ASP_100',   '华法林与阿司匹林联用会显著增加消化道大出血风险！',       '请避免联合使用，必要时请心内科/临床药师评估。'),
('R_DUP_ANTIPYR',  'DUPLICATE',   'WARN',  '解热镇痛', '解热镇痛',  '处方中包含两种同属【解热镇痛】类的药物，存在重复用药风险。', '请确认是否需保留单药或调整给药间隔。'),
('R_OVERDOSE_GEN', 'OVERDOSE',    'WARN',  '*',        NULL,        '单次处方开药数量超过推荐上限，请复核疗程与剂量。',         '建议核对医嘱天数与患者体重/肝肾功能。');

-- 6. 医技检查项目目录（覆盖 1F~3F）
INSERT INTO exam_item (id, exam_code, name, dept_id, duration_minutes, prep_minutes, requires_fasting, price) VALUES
(1, 'BLOOD_FAST', '空腹血常规与生化', 3, 4,  0,  1, 68.00),
(2, 'US_ABD',     '腹部彩色B超',      4, 8,  10, 1, 120.00),
(3, 'CT_CHEST',   '胸部高分辨率CT',   5, 6,  0,  0, 260.00),
(4, 'ECG',        '常规十二导联心电图',6, 5,  0,  0, 35.00),
(5, 'XR_CHEST',   '胸部DR正位片',     5, 5,  0,  0, 90.00);

-- 7. 检查项目医学前置约束 DAG（创新点①）
INSERT INTO exam_dependency (before_exam_code, after_exam_code, min_gap_minutes, reason) VALUES
('BLOOD_FAST', 'US_ABD',   5, '空腹抽血优先完成，避免长时间空腹候诊引发低血糖；饮水憋尿/进食检查须排在抽血后。'),
('BLOOD_FAST', 'CT_CHEST', 0, '建议先完成1F空腹采血，避免增强造影剂或候诊干扰检验结果。'),
('ECG',        'CT_CHEST', 0, '2F心电图室当前排队极短，优先完成可大幅降低患者往返与等待峰值。');

-- 8. 医生当日排班与号源池（默认按 CURDATE() 演示，后端启动也可刷新为当日）
INSERT INTO doctor_schedule (id, doctor_id, dept_id, work_date, time_slot, total_quota, remain_quota, reg_fee, status) VALUES
(1, 2, 1, CURDATE(), 'AM', 30, 12, 15.00, 'OPEN'),
(2, 2, 1, CURDATE(), 'PM', 30, 30, 15.00, 'OPEN'),
(3, 3, 2, CURDATE(), 'AM', 20, 1,  25.00, 'OPEN'), -- 仅剩 1 个号！适合并发抢号防超卖压测
(4, 3, 2, CURDATE(), 'PM', 20, 20, 25.00, 'OPEN');

-- 9. 虚构门诊体征
INSERT INTO patient_vital (patient_id,temperature,systolic_bp,diastolic_bp,heart_rate,spo2,respiratory_rate,abnormal_flag,recorded_by) VALUES
(1,37.6,118,76,88,98,18,1,2),
(2,36.5,112,72,76,99,16,0,2),
(3,36.8,152,96,84,97,18,1,3);
