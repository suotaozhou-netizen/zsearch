-- =============================================================================
-- 关键词表达式扩容：最多 500 个关键词、表达式最长 10000 字符
-- 适用：已按旧版 schema.sql 建表（keywords/exclude_keywords 为 VARCHAR(2000)）的数据库
-- 执行前建议备份 monitor_setting / source_monitor_setting
-- =============================================================================

SET NAMES utf8mb4;

ALTER TABLE monitor_setting
    MODIFY COLUMN keywords         TEXT DEFAULT NULL COMMENT '关键词表达式（+ AND / | OR / * NEAR / () 分组）',
    MODIFY COLUMN exclude_keywords TEXT DEFAULT NULL COMMENT '排除词表达式';

ALTER TABLE source_monitor_setting
    MODIFY COLUMN keywords         TEXT DEFAULT NULL COMMENT '关键词表达式（可空，仅按信息源过滤时）',
    MODIFY COLUMN exclude_keywords TEXT DEFAULT NULL COMMENT '排除词表达式';