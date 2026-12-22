-- 火龙果生长监测系统 / MySQL 8.0
-- 顺序：导入本文件、migrations 中的脚本，再按需导入 seed-demo.sql。脚本均采用 UTF-8。
-- 8.0.16 起执行 CHECK 约束。状态迁移、跨行规则和对象权限由业务 Service 在事务中复核。
-- 基础结构含 11 张表，扩展表位于 migrations。农事、采收、模拟农事共表；处置时间线、审计、幂等共表。
-- 六项指标固定为 AIR_TEMPERATURE、AIR_HUMIDITY、SOIL_TEMPERATURE、SOIL_MOISTURE、LIGHT_INTENSITY、SOIL_PH。
-- DATETIME(6) 按 UTC 存储，planting_date 为北京时间业务日期；日期统计先将北京时间边界转 UTC。
-- 图片键为相对路径。assets/seed/ 下的共用示例由应用按只读资源读取，换头像或恢复默认时保留共用文件。
-- 看板、历史趋势和 Spring AI 解读复用现有观测、阈值快照与档案。智能解读即时生成，无独立会话表。

CREATE DATABASE IF NOT EXISTS dragon_fruit_growth
  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE dragon_fruit_growth;
SET NAMES utf8mb4;
SET time_zone = '+00:00';

-- C01–C03、A01。会话撤销递增 session_version，管理员生成临时密码只保存 BCrypt 散列及标记。
CREATE TABLE IF NOT EXISTS app_user (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  phone VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NULL,
  email VARCHAR(254) COLLATE utf8mb4_bin NULL COMMENT 'Service 清理并转小写',
  nickname VARCHAR(20) NOT NULL,
  password_hash CHAR(60) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  role_code ENUM('ADMIN','TECHNICIAN','USER') NOT NULL DEFAULT 'USER',
  enabled TINYINT UNSIGNED NOT NULL DEFAULT 1,
  must_change_password TINYINT UNSIGNED NOT NULL DEFAULT 0,
  session_version BIGINT UNSIGNED NOT NULL DEFAULT 1,
  avatar_path VARCHAR(255) NULL,
  avatar_version BIGINT UNSIGNED NOT NULL DEFAULT 0,
  row_version BIGINT UNSIGNED NOT NULL DEFAULT 1,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_phone (phone),
  UNIQUE KEY uk_user_email (email),
  KEY ix_user_role_enabled (role_code, enabled, id),
  CONSTRAINT ck_user_login CHECK ((phone IS NOT NULL AND phone <> '') OR (email IS NOT NULL AND email <> '')),
  CONSTRAINT ck_user_flags CHECK (enabled IN (0,1) AND must_change_password IN (0,1)),
  CONSTRAINT ck_user_nickname CHECK (CHAR_LENGTH(TRIM(nickname)) BETWEEN 2 AND 20)
) ENGINE=InnoDB COMMENT='账号、角色、会话与头像';

-- A02、A03。当前配置为品种下最大版本号。修改品种资料与修改阈值分别留痕。
CREATE TABLE IF NOT EXISTS cultivar (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  name VARCHAR(80) NOT NULL,
  description VARCHAR(1000) NOT NULL DEFAULT '',
  pest_notes VARCHAR(1000) NOT NULL DEFAULT '',
  cover_image_path VARCHAR(255) NULL,
  enabled TINYINT UNSIGNED NOT NULL DEFAULT 0,
  row_version BIGINT UNSIGNED NOT NULL DEFAULT 1,
  created_by BIGINT UNSIGNED NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_cultivar_name (name),
  KEY ix_cultivar_enabled (enabled, id),
  CONSTRAINT fk_cultivar_creator FOREIGN KEY (created_by) REFERENCES app_user(id),
  CONSTRAINT ck_cultivar_enabled CHECK (enabled IN (0,1))
) ENGINE=InnoDB COMMENT='品种和展示图';

-- JSON 区间结构为 {lower,upper,unit,ruleVersion,source}，source 为 BASE 或 STAGE。
-- base_ranges 用指标码键，stage_overrides 用「阶段 -> 指标」存覆盖项，effective_ranges 存全部解析后的阶段规则。
-- 锁品种后发布新的 config_version；未变动指标沿用该阶段的 ruleVersion，区间发生变化时递增。
CREATE TABLE IF NOT EXISTS threshold_config (
  cultivar_id BIGINT UNSIGNED NOT NULL,
  config_version BIGINT UNSIGNED NOT NULL,
  base_ranges JSON NOT NULL,
  stage_overrides JSON NOT NULL,
  effective_ranges JSON NOT NULL,
  demo_data TINYINT UNSIGNED NOT NULL DEFAULT 0,
  change_note VARCHAR(255) NULL,
  created_by BIGINT UNSIGNED NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (cultivar_id, config_version),
  CONSTRAINT fk_threshold_cultivar FOREIGN KEY (cultivar_id) REFERENCES cultivar(id),
  CONSTRAINT fk_threshold_creator FOREIGN KEY (created_by) REFERENCES app_user(id),
  CONSTRAINT ck_threshold_json CHECK (
    JSON_TYPE(base_ranges) = 'OBJECT' AND JSON_TYPE(stage_overrides) = 'OBJECT' AND JSON_TYPE(effective_ranges) = 'OBJECT'
    AND JSON_CONTAINS_PATH(base_ranges,'all','$.AIR_TEMPERATURE','$.AIR_HUMIDITY','$.SOIL_TEMPERATURE','$.SOIL_MOISTURE','$.LIGHT_INTENSITY','$.SOIL_PH') = 1
    AND JSON_CONTAINS_PATH(effective_ranges,'all','$.SEEDLING','$.VEGETATIVE','$.BUD_DIFFERENTIATION','$.FLOWERING','$.FRUIT_SET','$.HARVEST') = 1
    AND config_version > 0 AND demo_data IN (0,1)
  )
) ENGINE=InnoDB COMMENT='按品种版本保留基础、覆盖及生效阈值';

-- A04。技术员数据范围实时取 owner_id。交接时锁负责人及地块，更新未结预警责任人并写交接消息。
CREATE TABLE IF NOT EXISTS plot (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  plot_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  name VARCHAR(80) NOT NULL,
  public_name VARCHAR(80) NULL COMMENT '未配置时公开读模型使用 name',
  plot_type ENUM('GREENHOUSE','FIELD') NOT NULL,
  location_description VARCHAR(255) NOT NULL DEFAULT '',
  owner_id BIGINT UNSIGNED NOT NULL,
  enabled TINYINT UNSIGNED NOT NULL DEFAULT 1,
  row_version BIGINT UNSIGNED NOT NULL DEFAULT 1,
  created_by BIGINT UNSIGNED NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_plot_code (plot_code),
  KEY ix_plot_owner (owner_id, enabled, id),
  KEY ix_plot_filter (plot_type, enabled, id),
  CONSTRAINT fk_plot_owner FOREIGN KEY (owner_id) REFERENCES app_user(id),
  CONSTRAINT fk_plot_creator FOREIGN KEY (created_by) REFERENCES app_user(id),
  CONSTRAINT ck_plot_enabled CHECK (enabled IN (0,1))
) ENGINE=InnoDB COMMENT='棚区或田间地块';

-- A05、A06、U01–U02。已发布且在种才有公开详情。归档/终止清除发布标记，保留原档与发布操作日志。
CREATE TABLE IF NOT EXISTS planting_batch (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  batch_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  plot_id BIGINT UNSIGNED NOT NULL,
  cultivar_id BIGINT UNSIGNED NOT NULL,
  planting_date DATE NOT NULL,
  batch_status ENUM('ACTIVE','ARCHIVED','TERMINATED') NOT NULL DEFAULT 'ACTIVE',
  active_plot_key BIGINT UNSIGNED GENERATED ALWAYS AS (CASE WHEN batch_status = 'ACTIVE' THEN plot_id ELSE NULL END) STORED,
  note VARCHAR(500) NULL,
  public_summary VARCHAR(1000) NULL,
  is_published TINYINT UNSIGNED NOT NULL DEFAULT 0,
  published_at DATETIME(6) NULL,
  published_by BIGINT UNSIGNED NULL,
  ended_at DATETIME(6) NULL,
  ended_by BIGINT UNSIGNED NULL,
  end_reason VARCHAR(500) NULL,
  row_version BIGINT UNSIGNED NOT NULL DEFAULT 1,
  created_by BIGINT UNSIGNED NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_batch_code (batch_code),
  UNIQUE KEY uk_batch_active_plot (active_plot_key),
  UNIQUE KEY uk_batch_cultivar_pair (id, cultivar_id),
  KEY ix_batch_plot_history (plot_id, planting_date, id),
  KEY ix_batch_cultivar_status (cultivar_id, batch_status, id),
  KEY ix_batch_public (is_published, batch_status, cultivar_id, id),
  CONSTRAINT fk_batch_plot FOREIGN KEY (plot_id) REFERENCES plot(id),
  CONSTRAINT fk_batch_cultivar FOREIGN KEY (cultivar_id) REFERENCES cultivar(id),
  CONSTRAINT fk_batch_creator FOREIGN KEY (created_by) REFERENCES app_user(id),
  CONSTRAINT fk_batch_publisher FOREIGN KEY (published_by) REFERENCES app_user(id),
  CONSTRAINT fk_batch_ender FOREIGN KEY (ended_by) REFERENCES app_user(id),
  CONSTRAINT ck_batch_publish CHECK (
    (is_published = 0 AND published_at IS NULL AND published_by IS NULL)
    OR (is_published = 1 AND batch_status = 'ACTIVE' AND published_at IS NOT NULL AND published_by IS NOT NULL)
  ),
  CONSTRAINT ck_batch_end CHECK (
    (batch_status = 'ACTIVE' AND ended_at IS NULL AND ended_by IS NULL AND end_reason IS NULL)
    OR (batch_status <> 'ACTIVE' AND ended_at IS NOT NULL AND ended_by IS NOT NULL
        AND (batch_status = 'ARCHIVED' OR (end_reason IS NOT NULL AND CHAR_LENGTH(TRIM(end_reason)) > 0)))
  )
) ENGINE=InnoDB COMMENT='种植批次、发布和生命周期';

-- A05、T03、U02。当前阶段由最近的 started_at 确定，下一条 started_at 为上一阶段右端点。
CREATE TABLE IF NOT EXISTS batch_stage (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  batch_id BIGINT UNSIGNED NOT NULL,
  stage_code ENUM('SEEDLING','VEGETATIVE','BUD_DIFFERENTIATION','FLOWERING','FRUIT_SET','HARVEST') NOT NULL,
  started_at DATETIME(6) NOT NULL,
  created_by BIGINT UNSIGNED NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  change_note VARCHAR(500) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_stage_batch_identity (batch_id, id),
  UNIQUE KEY uk_stage_code (batch_id, stage_code),
  UNIQUE KEY uk_stage_start (batch_id, started_at),
  CONSTRAINT fk_stage_batch FOREIGN KEY (batch_id) REFERENCES planting_batch(id),
  CONSTRAINT fk_stage_creator FOREIGN KEY (created_by) REFERENCES app_user(id)
) ENGINE=InnoDB COMMENT='生长阶段时间线';

-- T01–T02、V07、V14。更正建立单链，samples 仍按 sample_no 计一次；复制原采样、来源及快照。
-- 写入服务锁批次获取序号，先将原版本标记 SUPERSEDED，再插入 VALID 新版本，同事务更新预警。
CREATE TABLE IF NOT EXISTS observation (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  batch_id BIGINT UNSIGNED NOT NULL,
  stage_id BIGINT UNSIGNED NOT NULL,
  cultivar_id BIGINT UNSIGNED NOT NULL,
  config_version BIGINT UNSIGNED NOT NULL,
  sample_no BIGINT UNSIGNED NOT NULL,
  revision_no INT UNSIGNED NOT NULL DEFAULT 1,
  replaces_observation_id BIGINT UNSIGNED NULL,
  observation_status ENUM('VALID','SUPERSEDED') NOT NULL DEFAULT 'VALID',
  valid_sample_key BIGINT UNSIGNED GENERATED ALWAYS AS (CASE WHEN observation_status = 'VALID' THEN sample_no ELSE NULL END) STORED,
  observation_source ENUM('MANUAL','DEMO') NOT NULL,
  observed_at DATETIME(6) NOT NULL,
  air_temperature DECIMAL(12,2) NOT NULL,
  air_humidity DECIMAL(12,2) NOT NULL,
  soil_temperature DECIMAL(12,2) NOT NULL,
  soil_moisture DECIMAL(12,2) NOT NULL,
  light_intensity DECIMAL(12,2) NOT NULL,
  soil_ph DECIMAL(12,2) NOT NULL,
  threshold_snapshot JSON NOT NULL COMMENT '本阶段六项已解析区间，结构与 effective_ranges 下阶段对象相同',
  judgments JSON NOT NULL COMMENT '六项指标键到 LOW、NORMAL 或 HIGH 的映射',
  note VARCHAR(500) NULL,
  correction_reason VARCHAR(500) NULL,
  created_by BIGINT UNSIGNED NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_obs_revision (batch_id, sample_no, revision_no),
  UNIQUE KEY uk_obs_valid_sample (batch_id, valid_sample_key),
  UNIQUE KEY uk_obs_replaces (replaces_observation_id),
  UNIQUE KEY uk_obs_evidence (batch_id, stage_id, id),
  UNIQUE KEY uk_obs_correction_parent (id, batch_id, stage_id, sample_no, config_version, observed_at, observation_source),
  KEY ix_obs_valid_latest (batch_id, stage_id, observation_status, sample_no),
  KEY ix_obs_history (batch_id, observed_at, id),
  CONSTRAINT fk_obs_batch_cultivar FOREIGN KEY (batch_id, cultivar_id) REFERENCES planting_batch(id, cultivar_id),
  CONSTRAINT fk_obs_stage FOREIGN KEY (batch_id, stage_id) REFERENCES batch_stage(batch_id, id),
  CONSTRAINT fk_obs_threshold FOREIGN KEY (cultivar_id, config_version) REFERENCES threshold_config(cultivar_id, config_version),
  CONSTRAINT fk_obs_replaces FOREIGN KEY (replaces_observation_id, batch_id, stage_id, sample_no, config_version, observed_at, observation_source)
    REFERENCES observation(id, batch_id, stage_id, sample_no, config_version, observed_at, observation_source),
  CONSTRAINT fk_obs_creator FOREIGN KEY (created_by) REFERENCES app_user(id),
  CONSTRAINT ck_obs_values CHECK (
    air_humidity BETWEEN 0 AND 100 AND soil_moisture BETWEEN 0 AND 100 AND soil_ph BETWEEN 0 AND 14 AND light_intensity >= 0
  ),
  CONSTRAINT ck_obs_sort_time CHECK (observed_at <= created_at AND sample_no > 0),
  CONSTRAINT ck_obs_correction CHECK (
    (revision_no = 1 AND replaces_observation_id IS NULL AND correction_reason IS NULL)
    OR (revision_no > 1 AND replaces_observation_id IS NOT NULL AND correction_reason IS NOT NULL AND CHAR_LENGTH(TRIM(correction_reason)) > 0)
  ),
  CONSTRAINT ck_obs_json CHECK (
    JSON_TYPE(threshold_snapshot) = 'OBJECT' AND JSON_TYPE(judgments) = 'OBJECT'
    AND JSON_CONTAINS_PATH(threshold_snapshot,'all','$.AIR_TEMPERATURE','$.AIR_HUMIDITY','$.SOIL_TEMPERATURE','$.SOIL_MOISTURE','$.LIGHT_INTENSITY','$.SOIL_PH') = 1
    AND JSON_CONTAINS_PATH(judgments,'all','$.AIR_TEMPERATURE','$.AIR_HUMIDITY','$.SOIL_TEMPERATURE','$.SOIL_MOISTURE','$.LIGHT_INTENSITY','$.SOIL_PH') = 1
  )
) ENGINE=InnoDB COMMENT='原始采样、阈值证据及更正版本';

-- T05–T06、A07。在种同批次同指标最多一条未结事件。阈值、生长阶段与测值由关联观测还原。
CREATE TABLE IF NOT EXISTS alert (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  batch_id BIGINT UNSIGNED NOT NULL,
  stage_id BIGINT UNSIGNED NOT NULL,
  metric_code VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  alert_status ENUM('PENDING','PROCESSING','WAITING_RETEST','CLOSED') NOT NULL DEFAULT 'PENDING',
  open_metric_key VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin GENERATED ALWAYS AS
    (CASE WHEN alert_status <> 'CLOSED' THEN metric_code ELSE NULL END) STORED,
  assignee_id BIGINT UNSIGNED NOT NULL,
  first_observation_id BIGINT UNSIGNED NOT NULL,
  latest_observation_id BIGINT UNSIGNED NOT NULL,
  triggered_at DATETIME(6) NOT NULL,
  treatment_sample_no BIGINT UNSIGNED NULL COMMENT '提交处置时本批次已采样的最大 sample_no',
  treatment_submitted_at DATETIME(6) NULL,
  close_reason ENUM('RETEST_PASSED','INPUT_CORRECTED','BATCH_TERMINATED') NULL,
  close_observation_id BIGINT UNSIGNED NULL,
  close_conclusion VARCHAR(500) NULL,
  closed_by BIGINT UNSIGNED NULL,
  closed_at DATETIME(6) NULL,
  row_version BIGINT UNSIGNED NOT NULL DEFAULT 1,
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_alert_open_metric (batch_id, open_metric_key),
  UNIQUE KEY uk_alert_stage_identity (batch_id, stage_id, id),
  KEY ix_alert_assignee_state (assignee_id, alert_status, triggered_at, id),
  KEY ix_alert_batch_state (batch_id, alert_status, triggered_at, id),
  KEY ix_alert_closed_at (closed_at, batch_id, id),
  KEY ix_alert_close_obs (close_observation_id),
  CONSTRAINT fk_alert_stage FOREIGN KEY (batch_id, stage_id) REFERENCES batch_stage(batch_id, id),
  CONSTRAINT fk_alert_first_obs FOREIGN KEY (batch_id, stage_id, first_observation_id) REFERENCES observation(batch_id, stage_id, id),
  CONSTRAINT fk_alert_latest_obs FOREIGN KEY (batch_id, stage_id, latest_observation_id) REFERENCES observation(batch_id, stage_id, id),
  CONSTRAINT fk_alert_close_obs FOREIGN KEY (batch_id, stage_id, close_observation_id) REFERENCES observation(batch_id, stage_id, id),
  CONSTRAINT fk_alert_assignee FOREIGN KEY (assignee_id) REFERENCES app_user(id),
  CONSTRAINT fk_alert_closer FOREIGN KEY (closed_by) REFERENCES app_user(id),
  CONSTRAINT ck_alert_metric CHECK (metric_code IN ('AIR_TEMPERATURE','AIR_HUMIDITY','SOIL_TEMPERATURE','SOIL_MOISTURE','LIGHT_INTENSITY','SOIL_PH')),
  CONSTRAINT ck_alert_treatment CHECK (
    ((treatment_sample_no IS NULL AND treatment_submitted_at IS NULL) OR (treatment_sample_no IS NOT NULL AND treatment_submitted_at IS NOT NULL))
    AND (alert_status <> 'WAITING_RETEST' OR treatment_sample_no IS NOT NULL)
  ),
  CONSTRAINT ck_alert_close CHECK (
    (alert_status <> 'CLOSED' AND close_reason IS NULL AND close_observation_id IS NULL AND close_conclusion IS NULL AND closed_by IS NULL AND closed_at IS NULL)
    OR (alert_status = 'CLOSED' AND close_reason IS NOT NULL AND close_conclusion IS NOT NULL AND CHAR_LENGTH(TRIM(close_conclusion)) > 0
        AND closed_by IS NOT NULL AND closed_at IS NOT NULL AND closed_at >= triggered_at
        AND ((close_reason = 'BATCH_TERMINATED' AND close_observation_id IS NULL)
          OR (close_reason = 'INPUT_CORRECTED' AND close_observation_id IS NOT NULL)
          OR (close_reason = 'RETEST_PASSED' AND close_observation_id IS NOT NULL AND treatment_sample_no IS NOT NULL)))
  )
) ENGINE=InnoDB COMMENT='预警状态与复测证据';

-- T05。首次通知序号固定 1，交接按预警内递增。读列表时同时校验收件人和当前地块归属。
CREATE TABLE IF NOT EXISTS in_app_message (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  alert_id BIGINT UNSIGNED NOT NULL,
  recipient_id BIGINT UNSIGNED NOT NULL,
  delivery_no INT UNSIGNED NOT NULL,
  message_type ENUM('ALERT_TRIGGERED','ALERT_HANDOVER') NOT NULL,
  title VARCHAR(120) NOT NULL,
  content VARCHAR(500) NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  read_at DATETIME(6) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_msg_delivery (alert_id, delivery_no),
  KEY ix_msg_recipient (recipient_id, read_at, created_at, id),
  CONSTRAINT fk_msg_alert FOREIGN KEY (alert_id) REFERENCES alert(id),
  CONSTRAINT fk_msg_recipient FOREIGN KEY (recipient_id) REFERENCES app_user(id),
  CONSTRAINT ck_msg_delivery CHECK ((message_type = 'ALERT_TRIGGERED' AND delivery_no = 1) OR (message_type = 'ALERT_HANDOVER' AND delivery_no > 1)),
  CONSTRAINT ck_msg_read CHECK (read_at IS NULL OR read_at >= created_at)
) ENGINE=InnoDB COMMENT='站内预警、交接通知和已读状态';

-- T03、T04、T06。按 occurred_at 统计采收。模拟农事可同时出现在预警详情与生长档案。
CREATE TABLE IF NOT EXISTS growth_record (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  batch_id BIGINT UNSIGNED NOT NULL,
  stage_id BIGINT UNSIGNED NOT NULL,
  alert_id BIGINT UNSIGNED NULL,
  record_kind ENUM('FARM','HARVEST','SIMULATED_CONTROL') NOT NULL,
  activity_code ENUM('INSPECT','FERTILIZE','PRUNE','BAG','IRRIGATE','SUPPLEMENT_LIGHT','VENTILATE','OTHER','HARVEST') NOT NULL,
  occurred_at DATETIME(6) NOT NULL,
  description VARCHAR(1000) NOT NULL,
  quantity DECIMAL(12,2) NULL,
  quantity_unit VARCHAR(20) NULL,
  weight_kg DECIMAL(12,2) NULL,
  quality_grade VARCHAR(40) NULL,
  fruit_count INT UNSIGNED NULL,
  note VARCHAR(500) NULL,
  created_by BIGINT UNSIGNED NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  row_version BIGINT UNSIGNED NOT NULL DEFAULT 1,
  voided_by BIGINT UNSIGNED NULL,
  voided_at DATETIME(6) NULL,
  void_reason VARCHAR(500) NULL,
  PRIMARY KEY (id),
  KEY ix_growth_timeline (batch_id, occurred_at, id),
  KEY ix_growth_yield (record_kind, voided_at, occurred_at, batch_id),
  CONSTRAINT fk_growth_stage FOREIGN KEY (batch_id, stage_id) REFERENCES batch_stage(batch_id, id),
  CONSTRAINT fk_growth_alert FOREIGN KEY (batch_id, stage_id, alert_id) REFERENCES alert(batch_id, stage_id, id),
  CONSTRAINT fk_growth_creator FOREIGN KEY (created_by) REFERENCES app_user(id),
  CONSTRAINT fk_growth_voider FOREIGN KEY (voided_by) REFERENCES app_user(id),
  CONSTRAINT ck_growth_kind CHECK (
    (record_kind = 'HARVEST' AND activity_code = 'HARVEST' AND alert_id IS NULL AND weight_kg IS NOT NULL AND weight_kg > 0
      AND quantity IS NULL AND quantity_unit IS NULL)
    OR (record_kind = 'SIMULATED_CONTROL' AND activity_code IN ('IRRIGATE','SUPPLEMENT_LIGHT','VENTILATE') AND alert_id IS NOT NULL
      AND weight_kg IS NULL AND quality_grade IS NULL AND fruit_count IS NULL)
    OR (record_kind = 'FARM' AND activity_code <> 'HARVEST' AND weight_kg IS NULL AND quality_grade IS NULL AND fruit_count IS NULL)
  ),
  CONSTRAINT ck_growth_qty CHECK ((quantity IS NULL AND quantity_unit IS NULL) OR (quantity >= 0 AND quantity IS NOT NULL AND quantity_unit IS NOT NULL AND quantity_unit <> '')),
  CONSTRAINT ck_growth_void CHECK (
    (voided_at IS NULL AND voided_by IS NULL AND void_reason IS NULL)
    OR (alert_id IS NULL AND voided_at IS NOT NULL AND voided_by IS NOT NULL AND void_reason IS NOT NULL AND CHAR_LENGTH(TRIM(void_reason)) > 0)
  ),
  CONSTRAINT ck_growth_time CHECK (occurred_at <= created_at AND (voided_at IS NULL OR voided_at >= created_at))
) ENGINE=InnoDB COMMENT='统一农事、采收及模拟调控记录';

-- 操作时按 actor + action + target + key 认定幂等，SHA-256 用 UNHEX 入 request_hash。
-- target_id=0 表示尚未分配实体 ID，例如创建，result_id 保存创建结果。alert_id 用于预警时间线。
-- 事务内先占用请求键，再写业务及返回摘要。日志和摘要仅保存非敏感数据。
CREATE TABLE IF NOT EXISTS operation_log (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  actor_id BIGINT UNSIGNED NULL COMMENT 'NULL 用于系统事件或管理员资格锁',
  action_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  target_type ENUM('SYSTEM','USER','CULTIVAR','PLOT','BATCH','STAGE','OBSERVATION','ALERT','MESSAGE','GROWTH_RECORD') NOT NULL,
  target_id BIGINT UNSIGNED NOT NULL DEFAULT 0,
  alert_id BIGINT UNSIGNED NULL,
  idempotency_key CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
  request_hash BINARY(32) NULL,
  result_status ENUM('PENDING','SUCCESS','REJECTED') NOT NULL DEFAULT 'SUCCESS',
  result_id BIGINT UNSIGNED NULL,
  result_snapshot JSON NULL COMMENT '必要时保存原响应中的非敏感字段',
  detail JSON NULL COMMENT '动作原因、责任人交接、状态及处置前采样序号等',
  acted_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_op_idempotency (actor_id, action_code, target_type, target_id, idempotency_key),
  KEY ix_op_target (target_type, target_id, acted_at, id),
  KEY ix_op_alert (alert_id, acted_at, id),
  CONSTRAINT fk_op_actor FOREIGN KEY (actor_id) REFERENCES app_user(id),
  CONSTRAINT fk_op_alert FOREIGN KEY (alert_id) REFERENCES alert(id),
  CONSTRAINT ck_op_idempotency CHECK (
    (idempotency_key IS NULL AND request_hash IS NULL)
    OR (idempotency_key IS NOT NULL AND request_hash IS NOT NULL AND actor_id IS NOT NULL)
  )
) ENGINE=InnoDB COMMENT='业务审计、处置时间线及幂等引用';

-- SELECT ... FOR UPDATE 锁住保留行 id=1，可串行化管理员资格总量校验和演示数据初始化。
INSERT INTO operation_log (id, action_code, target_type, target_id, detail)
SELECT 1, 'ADMIN_ROSTER_GUARD', 'SYSTEM', 0, JSON_OBJECT('purpose','管理员资格写入锁')
WHERE NOT EXISTS (SELECT 1 FROM operation_log WHERE id = 1);

-- 公开详情只使用此视图及同一条已公开批次的阶段时间线。技术员与管理员从业务表查询各自数据范围。
CREATE OR REPLACE SQL SECURITY INVOKER VIEW v_public_growth AS
SELECT b.id AS batch_id, c.id AS cultivar_id, c.name AS cultivar_name,
       c.description AS cultivar_description, c.cover_image_path,
       COALESCE(p.public_name, p.name) AS plot_name,
       s.stage_code, s.started_at AS stage_started_at, b.public_summary,
       CASE
         WHEN o.id IS NULL THEN 'PENDING_COLLECTION'
         WHEN JSON_SEARCH(o.judgments,'one','LOW') IS NOT NULL OR JSON_SEARCH(o.judgments,'one','HIGH') IS NOT NULL
           OR EXISTS (SELECT 1 FROM alert a WHERE a.batch_id = b.id AND a.alert_status <> 'CLOSED') THEN 'ATTENTION'
         ELSE 'NORMAL'
       END AS growth_status,
       o.observed_at AS latest_observed_at,
       GREATEST(b.updated_at, p.updated_at, c.updated_at, s.started_at, COALESCE(o.created_at,s.started_at),
         COALESCE((SELECT MAX(a.updated_at) FROM alert a WHERE a.batch_id = b.id),s.started_at)) AS updated_at
FROM planting_batch b
JOIN plot p ON p.id = b.plot_id
JOIN cultivar c ON c.id = b.cultivar_id
JOIN batch_stage s ON s.id = (SELECT s1.id FROM batch_stage s1 WHERE s1.batch_id = b.id ORDER BY s1.started_at DESC LIMIT 1)
LEFT JOIN observation o ON o.id = (
  SELECT o1.id FROM observation o1 WHERE o1.batch_id = b.id AND o1.stage_id = s.id AND o1.observation_status = 'VALID'
  ORDER BY o1.sample_no DESC LIMIT 1
)
WHERE b.is_published = 1 AND b.batch_status = 'ACTIVE';

-- 采收图表/明细统一从有效采收取数，筛选为 occurred_at >= 起点 AND occurred_at < 结束次日零时。
CREATE OR REPLACE SQL SECURITY INVOKER VIEW v_valid_harvest AS
SELECT g.id AS record_id, g.batch_id, b.plot_id, b.cultivar_id, g.stage_id, g.occurred_at AS harvested_at,
       g.weight_kg, g.quality_grade, g.fruit_count, g.created_by
FROM growth_record g JOIN planting_batch b ON b.id = g.batch_id
WHERE g.record_kind = 'HARVEST' AND g.voided_at IS NULL;
