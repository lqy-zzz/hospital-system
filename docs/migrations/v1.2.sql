-- 仅在已备份的旧版 MySQL 实训库执行一次，保留原有记录
ALTER TABLE registration ADD COLUMN triage_priority VARCHAR(16) NOT NULL DEFAULT 'NORMAL';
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
