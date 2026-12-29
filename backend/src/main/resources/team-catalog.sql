-- 团队库首次启动所需的科室、审方规则、检查目录和依赖。各科室初始排队为零。
INSERT INTO department (id, code, name, dept_type, building, floor_no, zone_index, avg_service_minutes) VALUES
(1,  'INTERNAL', '呼吸与全科门诊', 'OUTPATIENT', '门诊楼', 2, 2, 10),
(2,  'CARDIO',   '心内科门诊',     'OUTPATIENT', '门诊楼', 2, 6, 12),
(3,  'LAB_FAST', '空腹检验科',     'EXAM',       '门诊楼', 1, 2,  4),
(4,  'US_ABD',   '腹部B超室',      'EXAM',       '门诊楼', 3, 2,  8),
(5,  'CT_ROOM',  '影像CT室',       'EXAM',       '门诊楼', 1, 8,  6),
(6,  'ECG_ROOM', '心电图室',       'EXAM',       '门诊楼', 2, 8,  5),
(7,  'PHARMACY', '门诊西药房',     'PHARMACY',   '门诊楼', 1, 5,  3),
(8,  'CASHIER',  '综合收费窗口',   'CASHIER',    '门诊楼', 1, 4,  2);

INSERT INTO drug_audit_rule (rule_code, rule_type, severity, target_a, target_b, reason, suggestion) VALUES
('R_ALLERGY_PEN',  'ALLERGY',     'BLOCK', '青霉素',   '青霉素类',  '患者档案记录有【青霉素】过敏史，禁止开具青霉素类药物！', '建议更换为大环内酯类（如阿奇霉素）或评估后使用其他替代药。'),
('R_ALLERGY_SUL',  'ALLERGY',     'BLOCK', '磺胺类',   '磺胺类',    '患者有【磺胺类】过敏史，禁止开具磺胺类制剂！',           '请选择非磺胺类抗菌药。'),
('R_DDI_WARF_ASP', 'INTERACTION', 'BLOCK', 'WARF_25',  'ASP_100',   '华法林与阿司匹林联用会显著增加消化道大出血风险！',       '请避免联合使用，必要时请心内科/临床药师评估。'),
('R_DUP_ANTIPYR',  'DUPLICATE',   'WARN',  '解热镇痛', '解热镇痛',  '处方中包含两种同属【解热镇痛】类的药物，存在重复用药风险。', '请确认是否需保留单药或调整给药间隔。'),
('R_OVERDOSE_GEN', 'OVERDOSE',    'WARN',  '*',        NULL,        '单次处方开药数量超过推荐上限，请复核疗程与剂量。',         '建议核对医嘱天数与患者体重/肝肾功能。');

INSERT INTO exam_item (id, exam_code, name, dept_id, duration_minutes, prep_minutes, requires_fasting, price) VALUES
(1, 'BLOOD_FAST', '空腹血常规与生化', 3, 4,  0,  1, 68.00),
(2, 'US_ABD',     '腹部彩色B超',      4, 8,  10, 1, 120.00),
(3, 'CT_CHEST',   '胸部高分辨率CT',   5, 6,  0,  0, 260.00),
(4, 'ECG',        '常规十二导联心电图',6, 5,  0,  0, 35.00),
(5, 'XR_CHEST',   '胸部DR正位片',     5, 5,  0,  0, 90.00);

INSERT INTO exam_dependency (before_exam_code, after_exam_code, min_gap_minutes, reason) VALUES
('BLOOD_FAST', 'US_ABD',   5, '空腹抽血优先完成，避免长时间空腹候诊引发低血糖；饮水憋尿/进食检查须排在抽血后。'),
('BLOOD_FAST', 'CT_CHEST', 0, '建议先完成1F空腹采血，避免增强造影剂或候诊干扰检验结果。'),
('ECG',        'CT_CHEST', 0, '2F心电图室当前排队极短，优先完成可大幅降低患者往返与等待峰值。');
