-- =============================================================================
-- zsearch-server 最终建表脚本（唯一权威版本，不保留增量迁移）
-- 生成日期：2026-12-01
-- 对齐实体：com.zst.zsearch 下的实体类
--   auth.model.entity.SysUser       -> sys_user
--   biz.model.entity.MonitorGroup   -> monitor_group
--   biz.model.entity.MonitorSetting -> monitor_setting
--   biz.model.entity.SourceMonitorGroup   -> source_monitor_group
--   biz.model.entity.SourceMonitorSetting -> source_monitor_setting
--   biz.model.entity.ExportTask     -> export_task
--   biz.model.entity.AIReportTask   -> ai_report_task
--   biz.model.entity.TagBackfillTask -> tag_backfill_task
--   biz.model.entity.SearchStopChar  -> search_stop_char
--
-- 说明：
-- 1. 结构变更时直接重新生成本文件，不再维护 ALTER/迁移脚本。
-- 2. create_time / update_time / status / create_user_* 均由 Java 代码显式赋值，
--    数据库默认值仅作兜底。
-- 3. 监测分组/方案采用逻辑删除（status=1），name 不建物理唯一索引：删除后允许
--    重建同名，唯一性由应用层在事务内校验（status=0 AND name=? AND id<>excludeId）。
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 1. 系统用户
--    实体：auth.model.entity.SysUser
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user (
    id          INT          NOT NULL AUTO_INCREMENT,
    username    VARCHAR(50)  NOT NULL,
    password    VARCHAR(100) NOT NULL COMMENT 'BCrypt 密文',
    nickname    VARCHAR(50)  DEFAULT NULL,
    status      TINYINT      NOT NULL DEFAULT 0 COMMENT '0:正常 1:停用',
    create_time DATETIME     NOT NULL,
    update_time DATETIME     NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci
  COMMENT = '系统用户';

-- 默认管理员：admin / admin123，首次登录后请尽快修改密码
INSERT INTO sys_user (username, password, nickname, status, create_time, update_time)
VALUES ('admin', '$2b$10$yk.7Qxil3rrart7Z33UG8uHtz3x5E6K8llsZWEeKndEYq5kaZLYXe', '管理员', 0, NOW(), NOW())
ON DUPLICATE KEY UPDATE id = id;

-- -----------------------------------------------------------------------------
-- 2. 关键词监测 · 分组
--    实体：MonitorGroup
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS monitor_group (
    id          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    name        VARCHAR(50) NOT NULL                COMMENT '分组名称',
    status      TINYINT     NOT NULL DEFAULT 0      COMMENT '0:正常 1:删除',
    create_time DATETIME    DEFAULT NULL            COMMENT '创建时间',
    update_time DATETIME    DEFAULT NULL            COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_monitor_group_status_name (status, name)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci
  COMMENT = '关键词监测-分组';

-- -----------------------------------------------------------------------------
-- 3. 关键词监测 · 设置（方案）
--    实体：MonitorSetting
--    max_backfill_days：最大回溯天数，仅打标签方案生效，默认 7
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS monitor_setting (
    id                BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    group_id          BIGINT        NOT NULL                COMMENT '所属分组 id',
    name              VARCHAR(30)   NOT NULL                COMMENT '方案名',
    keywords          TEXT          DEFAULT NULL            COMMENT '关键词表达式（+ AND / | OR / * NEAR / () 分组）',
    exclude_keywords  TEXT          DEFAULT NULL            COMMENT '排除词表达式',
    query_mode        TINYINT       NOT NULL DEFAULT 0      COMMENT '0查询时关键词匹配 1入库打标',
    max_backfill_days TINYINT       NOT NULL DEFAULT 7      COMMENT '最大回溯天数（1-7），仅打标签方案生效',
    status            TINYINT       NOT NULL DEFAULT 0      COMMENT '0:正常 1:删除',
    create_time       DATETIME      DEFAULT NULL            COMMENT '创建时间',
    update_time       DATETIME      DEFAULT NULL            COMMENT '更新时间',
    create_user_id    INT           DEFAULT NULL            COMMENT '创建用户id（sys_user.id）',
    create_user_name  VARCHAR(50)   DEFAULT NULL            COMMENT '创建用户名（sys_user.username）',
    PRIMARY KEY (id),
    KEY idx_monitor_setting_group_status_name (group_id, status, name)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci
  COMMENT = '关键词监测-设置';

-- -----------------------------------------------------------------------------
-- 4. 信息源监测 · 分组
--    实体：SourceMonitorGroup
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS source_monitor_group (
    id          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    name        VARCHAR(50) NOT NULL                COMMENT '分组名称',
    status      TINYINT     NOT NULL DEFAULT 0      COMMENT '0:正常 1:删除',
    create_time DATETIME    DEFAULT NULL            COMMENT '创建时间',
    update_time DATETIME    DEFAULT NULL            COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_source_monitor_group_status_name (status, name)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci
  COMMENT = '信息源监测-分组';

-- -----------------------------------------------------------------------------
-- 5. 信息源监测 · 设置（方案）
--    实体：SourceMonitorSetting
--    site_ids / uids 存逗号分隔字符串，由 MonitorSettingValues.join 写入，
--    读出时经 splitToLongs / split 还原为 List。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS source_monitor_setting (
    id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    group_id         BIGINT        NOT NULL                COMMENT '所属分组 id',
    name             VARCHAR(30)   NOT NULL                COMMENT '方案名',
    keywords         TEXT          DEFAULT NULL            COMMENT '关键词表达式（可空，仅按信息源过滤时）',
    exclude_keywords TEXT          DEFAULT NULL            COMMENT '排除词表达式',
    status           TINYINT       NOT NULL DEFAULT 0      COMMENT '0:正常 1:删除',
    site_ids         VARCHAR(1000) DEFAULT NULL            COMMENT '固定监测平台，逗号分隔的 siteId 编码，如 1,2,3',
    uids             VARCHAR(2000) DEFAULT NULL            COMMENT '固定监测平台账号，逗号分隔',
    create_time      DATETIME      DEFAULT NULL            COMMENT '创建时间',
    update_time      DATETIME      DEFAULT NULL            COMMENT '更新时间',
    create_user_id   INT           DEFAULT NULL            COMMENT '创建用户id（sys_user.id）',
    create_user_name VARCHAR(50)   DEFAULT NULL            COMMENT '创建用户名（sys_user.username）',
    PRIMARY KEY (id),
    KEY idx_source_monitor_setting_group_status_name (group_id, status, name)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci
  COMMENT = '信息源监测-设置';

-- -----------------------------------------------------------------------------
-- 6. 文章离线导出任务
--    实体：ExportTask
--    monitor_type 与 MonitorType 枚举一致：0 通用查询，1 关键词监测，2 定向监测。
--    query_params 保存创建时的查询条件 + 导出字段 + 排序快照（JSON），
--    任务执行时按快照重建 ES 查询，保证结果可复现。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS export_task (
    id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    monitor_type     TINYINT      NOT NULL                COMMENT '模块:0通用 1关键词监测 2定向监测',
    task_name        VARCHAR(200) DEFAULT NULL            COMMENT '下载/展示名',
    query_params     MEDIUMTEXT   NOT NULL                COMMENT '查询条件+导出字段+排序快照JSON',
    total_rows       INT          DEFAULT NULL            COMMENT '满足条件总数',
    exported_rows    INT          NOT NULL DEFAULT 0      COMMENT '已导出行数',
    status           TINYINT      NOT NULL DEFAULT 0      COMMENT '0待处理 1处理中 2成功 3失败',
    error_msg        VARCHAR(1000) DEFAULT NULL           COMMENT '失败原因',
    create_user_id   INT          NOT NULL                COMMENT '创建用户id',
    create_user_name VARCHAR(50)  DEFAULT NULL            COMMENT '创建用户名',
    create_time      DATETIME     DEFAULT NULL            COMMENT '创建时间',
    update_time      DATETIME     DEFAULT NULL            COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_export_task_user_time (create_user_id, create_time),
    KEY idx_export_task_status (status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci
  COMMENT = '离线导出任务';

-- -----------------------------------------------------------------------------
-- 7. AI 报告任务
--    实体：AIReportTask
--    report_type：1 简报，2 快报-通用查询，3 快报-关键词监测，4 快报-信源监测。
--    query_snapshot 保存创建时全部入参 JSON（简报含 articleId），按快照取数。
--    status：0 待提交，1 生成中，2 成功，3 失败，4 已删除（软删除）。
--    任务 id 直接作为 agent 的 jobId（幂等键）；agent 侧结果 2h 过期，
--    后端轮询到成功后立即回写 document。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS ai_report_task (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键，同时作为 agent jobId',
    report_type      TINYINT         NOT NULL                COMMENT '1简报 2快报-通用 3快报-关键词 4快报-信源',
    title            VARCHAR(255)    DEFAULT NULL            COMMENT '报告标题，成功后取 document.title',
    setting_id       BIGINT          DEFAULT NULL            COMMENT '快报:监测单元id',
    query_snapshot   MEDIUMTEXT      NOT NULL                COMMENT '创建时全部入参JSON(简报含articleId)',
    status           TINYINT         NOT NULL DEFAULT 0      COMMENT '0待提交 1生成中 2成功 3失败 4已删除',
    error_msg        VARCHAR(1000)   DEFAULT NULL            COMMENT '失败原因',
    document         LONGTEXT        DEFAULT NULL            COMMENT 'ReportDocument JSON(含sections/plainText)',
    create_user_id   INT             DEFAULT NULL            COMMENT '创建用户id',
    create_user_name VARCHAR(50)     DEFAULT NULL            COMMENT '创建用户名',
    create_time      DATETIME        NOT NULL                COMMENT '创建时间',
    update_time      DATETIME        NOT NULL                COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_ai_report_poll (status, create_time),
    KEY idx_ai_report_user (create_user_id, id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci
  COMMENT = 'AI报告-任务表';

-- -----------------------------------------------------------------------------
-- 8. 打标回溯任务
--    实体：TagBackfillTask
--    打标方案创建/更新后入队，按 created_at 回溯扫描并补写 setting_tags；
--    status：0 待执行，1 执行中，2 成功，3 失败。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tag_backfill_task (
    id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    setting_id       BIGINT        NOT NULL                COMMENT '打标方案id',
    setting_name     VARCHAR(30)   DEFAULT NULL            COMMENT '方案名快照',
    status           TINYINT       NOT NULL DEFAULT 0      COMMENT '0待执行 1执行中 2成功 3失败',
    backfill_days    TINYINT       NOT NULL DEFAULT 7      COMMENT '回溯天数',
    keywords         TEXT          DEFAULT NULL            COMMENT '创建时关键词快照',
    exclude_keywords TEXT          DEFAULT NULL            COMMENT '创建时排除词快照',
    scanned_count    INT           NOT NULL DEFAULT 0      COMMENT '已扫描文档数',
    tagged_count     INT           NOT NULL DEFAULT 0      COMMENT '已打标文档数',
    error_msg        VARCHAR(1000) DEFAULT NULL            COMMENT '失败原因',
    create_time      DATETIME      NOT NULL                COMMENT '创建时间',
    update_time      DATETIME      NOT NULL                COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_tag_backfill_status (status, id),
    KEY idx_tag_backfill_setting (setting_id, status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci
  COMMENT = '打标回溯任务';

-- -----------------------------------------------------------------------------
-- 9. 关键词校验 · 无意义单字
--    实体：SearchStopChar
--    项目启动及定时任务加载 status=0 的单字到内存；查询时拒绝这些单字词条。
--    char_value 统一经过 TextNormalizer（NFKC、小写）后存储。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS search_stop_char (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    char_value  VARCHAR(8)   NOT NULL                COMMENT '单个字符，NFKC+小写后存储',
    status      TINYINT      NOT NULL DEFAULT 0      COMMENT '0启用 1停用',
    remark      VARCHAR(200) DEFAULT NULL            COMMENT '说明',
    create_time DATETIME     DEFAULT NULL            COMMENT '创建时间',
    update_time DATETIME     DEFAULT NULL            COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_search_stop_char_value (char_value)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci
  COMMENT = '关键词校验-无意义单字';

INSERT INTO search_stop_char (char_value, status, remark, create_time, update_time)
VALUES ('的', 0, '助词', NOW(), NOW()),
       ('地', 0, '助词', NOW(), NOW()),
       ('得', 0, '助词', NOW(), NOW()),
       ('了', 0, '时态助词', NOW(), NOW()),
       ('着', 0, '时态助词', NOW(), NOW()),
       ('过', 0, '时态助词', NOW(), NOW()),
       ('吗', 0, '语气词', NOW(), NOW()),
       ('呢', 0, '语气词', NOW(), NOW()),
       ('吧', 0, '语气词', NOW(), NOW()),
       ('啊', 0, '语气词', NOW(), NOW()),
       ('呀', 0, '语气词', NOW(), NOW()),
       ('嘛', 0, '语气词', NOW(), NOW()),
       ('哦', 0, '语气词', NOW(), NOW()),
       ('呗', 0, '语气词', NOW(), NOW()),
       ('么', 0, '语气词', NOW(), NOW()),
       ('在', 0, '介词', NOW(), NOW()),
       ('和', 0, '连词/介词', NOW(), NOW()),
       ('与', 0, '连词/介词', NOW(), NOW()),
       ('及', 0, '连词', NOW(), NOW()),
       ('或', 0, '连词', NOW(), NOW()),
       ('而', 0, '连词', NOW(), NOW()),
       ('且', 0, '连词', NOW(), NOW()),
       ('则', 0, '连词', NOW(), NOW()),
       ('因', 0, '介词/连词', NOW(), NOW()),
       ('由', 0, '介词', NOW(), NOW()),
       ('于', 0, '介词', NOW(), NOW()),
       ('以', 0, '介词', NOW(), NOW()),
       ('为', 0, '介词', NOW(), NOW()),
       ('对', 0, '介词', NOW(), NOW()),
       ('向', 0, '介词', NOW(), NOW()),
       ('从', 0, '介词', NOW(), NOW()),
       ('到', 0, '介词', NOW(), NOW()),
       ('给', 0, '介词', NOW(), NOW()),
       ('被', 0, '介词', NOW(), NOW()),
       ('把', 0, '介词', NOW(), NOW()),
       ('让', 0, '介词', NOW(), NOW()),
       ('使', 0, '介词', NOW(), NOW()),
       ('我', 0, '代词', NOW(), NOW()),
       ('你', 0, '代词', NOW(), NOW()),
       ('他', 0, '代词', NOW(), NOW()),
       ('她', 0, '代词', NOW(), NOW()),
       ('它', 0, '代词', NOW(), NOW()),
       ('们', 0, '代词', NOW(), NOW()),
       ('这', 0, '代词', NOW(), NOW()),
       ('那', 0, '代词', NOW(), NOW()),
       ('其', 0, '代词', NOW(), NOW()),
       ('此', 0, '代词', NOW(), NOW()),
       ('谁', 0, '代词', NOW(), NOW()),
       ('啥', 0, '代词', NOW(), NOW()),
       ('哪', 0, '代词', NOW(), NOW()),
       ('什', 0, '代词', NOW(), NOW()),
       ('怎', 0, '代词', NOW(), NOW()),
       ('是', 0, '判断词', NOW(), NOW()),
       ('有', 0, '判断词', NOW(), NOW()),
       ('也', 0, '副词', NOW(), NOW()),
       ('都', 0, '副词', NOW(), NOW()),
       ('就', 0, '副词', NOW(), NOW()),
       ('又', 0, '副词', NOW(), NOW()),
       ('还', 0, '副词', NOW(), NOW()),
       ('才', 0, '副词', NOW(), NOW()),
       ('只', 0, '副词', NOW(), NOW()),
       ('很', 0, '副词', NOW(), NOW()),
       ('太', 0, '副词', NOW(), NOW()),
       ('更', 0, '副词', NOW(), NOW()),
       ('最', 0, '副词', NOW(), NOW()),
       ('不', 0, '副词', NOW(), NOW()),
       ('没', 0, '副词', NOW(), NOW()),
       ('无', 0, '副词', NOW(), NOW()),
       ('非', 0, '副词', NOW(), NOW()),
       ('未', 0, '副词', NOW(), NOW()),
       ('已', 0, '副词', NOW(), NOW()),
       ('将', 0, '副词', NOW(), NOW()),
       ('正', 0, '副词', NOW(), NOW()),
       ('再', 0, '副词', NOW(), NOW()),
       ('却', 0, '副词', NOW(), NOW()),
       ('但', 0, '连词', NOW(), NOW()),
       ('个', 0, '量词', NOW(), NOW()),
       ('些', 0, '量词', NOW(), NOW()),
       ('种', 0, '量词', NOW(), NOW()),
       ('次', 0, '量词', NOW(), NOW()),
       ('件', 0, '量词', NOW(), NOW()),
       ('条', 0, '量词', NOW(), NOW()),
       ('之', 0, '古汉语虚词', NOW(), NOW()),
       ('乎', 0, '古汉语虚词', NOW(), NOW()),
       ('者', 0, '古汉语虚词', NOW(), NOW()),
       ('矣', 0, '古汉语虚词', NOW(), NOW()),
       ('焉', 0, '古汉语虚词', NOW(), NOW()),
       ('哉', 0, '古汉语虚词', NOW(), NOW())
ON DUPLICATE KEY UPDATE id = id;
