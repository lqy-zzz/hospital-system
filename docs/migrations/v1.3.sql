-- 在已备份的 v1.2 MySQL 实训库执行一次。现有账号保留原启停状态。
ALTER TABLE sys_user
    ADD COLUMN pending_review TINYINT(1) NOT NULL DEFAULT 0 COMMENT '待审核的员工申请',
    ADD COLUMN credential_version INT NOT NULL DEFAULT 0 COMMENT '密码重置时递增，吊销旧会话',
    ADD COLUMN reset_code_hash CHAR(64) COMMENT '一次性重置码摘要',
    ADD COLUMN reset_expires_at DATETIME COMMENT '重置码失效时间';
