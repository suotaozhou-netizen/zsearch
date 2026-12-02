-- =============================================================================
-- AI 报告服务 · 任务表
-- 生成日期：2026-11-29
--
-- 说明：
-- 1. agent 侧独立存储任务与结果，支持 HTTP 提交 + 轮询；不依赖任何后端库表。
-- 2. task_id 为幂等键：提交方传入，未传则由 agent 生成 UUID。
-- 3. request_payload 保存提交时的 EvidencePack 原文，用于执行、重启恢复与审计。
-- 4. result_document 保存 ReportDocument JSON，usage/token 等在文档内部。
-- 5. 结果默认保留 2 小时，未完成/待执行任务 24 小时后清理，只删除终态记录。
-- 6. 本文件需手动在目标库执行；执行前请确认已选中正确 schema。
-- =============================================================================

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS ai_report_task (
    id              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    task_id         VARCHAR(64)   NOT NULL                COMMENT '任务id(幂等键,不传则由agent生成UUID)',
    report_type     VARCHAR(16)   NOT NULL                COMMENT '报告类型:简报/快报',
    status          TINYINT       NOT NULL DEFAULT 0      COMMENT '0待执行 1执行中 2成功 3失败 4已取消',
    request_payload MEDIUMTEXT    NOT NULL                COMMENT 'EvidencePack原始JSON',
    result_document MEDIUMTEXT    DEFAULT NULL            COMMENT 'ReportDocument JSON(含sections/html/usage)',
    error_msg       VARCHAR(2000) DEFAULT NULL            COMMENT '失败原因',
    create_time     DATETIME      NOT NULL                COMMENT '创建时间',
    update_time     DATETIME      NOT NULL                COMMENT '更新时间',
    expire_time     DATETIME      NOT NULL                COMMENT '过期清理时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_report_task_task_id (task_id),
    KEY idx_ai_report_task_status (status, create_time),
    KEY idx_ai_report_task_type_status (report_type, status, create_time),
    KEY idx_ai_report_task_expire (expire_time)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci
  COMMENT = 'AI报告-任务表';
