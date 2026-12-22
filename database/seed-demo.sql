-- 导入 schema.sql 后执行。仅为空业务库造数，成功后以初始化标记防重，重跑为无操作。
-- 示例账号共用演示密码 DragonDemo2026!；实际只写入 BCrypt。手机号、邮箱仅供本地演示。
-- admin@example.test / 19900000101 管理员；reviewer@example.test 第二管理员。
-- tech-a@example.test / 19900000102 技术员甲；tech-b@example.test / 19900000103 技术员乙。
-- viewer@example.test 普通用户；disabled@example.test 已停用；temporary@example.test 首次登录改密。
-- 输入图片示例 assets/seed/测试图片.jpg，保留共用示例资源。全部农事、观测值和阈值为模拟数据。
-- 用例定位
-- V01/V02 账号、权限、临时密码、默认/已上传头像；V03 地块 A04 可推进阶段，B02 可开新批。
-- V04/V11 A01 跨日、周、月观测，A03 的边界样本与采收，A04 的空观测。
-- V05/V07/V08 A02 的同源观测更正、补光预警、已读与未读交接消息。
-- V06/V12 A05 的处理中土壤偏干、B01 的模拟灌溉与待复测，AI 用相同观测测试规则降级。
-- V09/V10 A03 的多次采收和作废记录，A01–A04 已发布，B03 已撤下。
-- V13 B02 的终止历史和 A05 可终止在种批次；V14 B01 的既有复测低版本证据。

USE dragon_fruit_growth;
SET NAMES utf8mb4;
SET time_zone = '+00:00';

DROP PROCEDURE IF EXISTS dfg_seed_demo_v1;
DELIMITER $$
CREATE PROCEDURE dfg_seed_demo_v1() SQL SECURITY INVOKER
seed: BEGIN
  DECLARE v_now DATETIME(6);
  DECLARE v_local_day DATE;
  DECLARE v_local_midnight_utc DATETIME(6);
  DECLARE v_seq INT DEFAULT 2;
  DECLARE v_days INT;
  DECLARE v_guard BIGINT UNSIGNED;
  DECLARE v_bcrypt CHAR(60) DEFAULT '$2a$10$0iBTTMSGKmn9hHzy85U8FOTSNQLaZIOhnD7qCfxMxt0CmxGqONrGK';
  DECLARE v_image VARCHAR(255) DEFAULT 'assets/seed/测试图片.jpg';
  DECLARE v_new_moisture JSON;
  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  SET v_now = UTC_TIMESTAMP(6);
  SET v_local_day = DATE(v_now + INTERVAL 8 HOUR);
  SET v_local_midnight_utc = CAST(v_local_day AS DATETIME(6)) - INTERVAL 8 HOUR;

  START TRANSACTION;
  SELECT id INTO v_guard FROM operation_log WHERE id = 1 AND action_code = 'ADMIN_ROSTER_GUARD' FOR UPDATE;
  IF v_guard IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Import schema.sql before the demo seed';
  END IF;
  IF EXISTS (SELECT 1 FROM operation_log WHERE action_code = 'DEMO_SEED_V1' AND target_type = 'SYSTEM' AND target_id = 0) THEN
    COMMIT;
    LEAVE seed;
  END IF;
  IF EXISTS (SELECT 1 FROM app_user) OR EXISTS (SELECT 1 FROM cultivar) OR EXISTS (SELECT 1 FROM plot)
     OR EXISTS (SELECT 1 FROM operation_log WHERE id <> 1) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Demo seed requires an empty business database';
  END IF;

  INSERT INTO app_user (id, phone, email, nickname, password_hash, role_code, enabled, must_change_password,
                        session_version, avatar_path, avatar_version, created_at, updated_at) VALUES
    (1, '19900000101', 'admin@example.test', '演示管理员', v_bcrypt, 'ADMIN', 1, 0,  1, v_image, 1, v_now-INTERVAL 240 DAY, v_now-INTERVAL 240 DAY),
    (2, '19900000102', 'tech-a@example.test', '技术员甲', v_bcrypt, 'TECHNICIAN', 1, 0, 1, v_image, 1, v_now-INTERVAL 239 DAY, v_now-INTERVAL 239 DAY),
    (3, '19900000103', 'tech-b@example.test', '技术员乙', v_bcrypt, 'TECHNICIAN', 1, 0, 1, v_image, 1, v_now-INTERVAL 239 DAY, v_now-INTERVAL 239 DAY),
    (4, NULL, 'viewer@example.test', '生长观察员', v_bcrypt, 'USER', 1, 0, 1, v_image, 1, v_now-INTERVAL 21 DAY, v_now-INTERVAL 21 DAY),
    (5, NULL, 'disabled@example.test', '停用演示账号', v_bcrypt, 'TECHNICIAN', 0, 0, 2, NULL, 0, v_now-INTERVAL 200 DAY, v_now-INTERVAL 10 DAY),
    (6, NULL, 'temporary@example.test', '临时密码账号', v_bcrypt, 'USER', 1, 1, 2, NULL, 0, v_now-INTERVAL 2 DAY, v_now-INTERVAL 1 DAY),
    (7, NULL, 'reviewer@example.test', '备用管理员', v_bcrypt, 'ADMIN', 1, 0, 1, v_image, 1, v_now-INTERVAL 230 DAY, v_now-INTERVAL 230 DAY),
    (8, '19900000108', NULL, '手机演示用户', v_bcrypt, 'USER', 1, 0, 1, NULL, 0, v_now-INTERVAL 8 DAY, v_now-INTERVAL 8 DAY);

  INSERT INTO cultivar (id,name,description,pest_notes,cover_image_path,enabled,created_by,created_at,updated_at) VALUES
    (1,'红心火龙果','用于展示完整生长期、采收与分期阈值的演示品种。','演示关注茎斑和介壳虫巡查。',v_image,1,1,v_now-INTERVAL 170 DAY,v_now-INTERVAL 160 DAY),
    (2,'白心火龙果','用于展示开花期光照阈值、误录更正和交接。','演示关注枝条机械损伤和虫害巡查。',v_image,1,1,v_now-INTERVAL 170 DAY,v_now-INTERVAL 160 DAY),
    (3,'黄皮火龙果','用于展示花芽分化期及旧批次档案。','演示关注果面及根区异常。',v_image,1,1,v_now-INTERVAL 170 DAY,v_now-INTERVAL 160 DAY);

  CREATE TEMPORARY TABLE dfg_seed_rules (
    cultivar_id INT NOT NULL, stage_scope VARCHAR(24) NOT NULL, metric_code VARCHAR(20) NOT NULL,
    lower_bound DECIMAL(12,2) NOT NULL, upper_bound DECIMAL(12,2) NOT NULL, unit_label VARCHAR(8) NOT NULL,
    PRIMARY KEY (cultivar_id,stage_scope,metric_code)
  );
  INSERT INTO dfg_seed_rules VALUES
    (1,'BASE','AIR_TEMPERATURE',18,33,'°C'),(1,'BASE','AIR_HUMIDITY',50,80,'%RH'),
    (1,'BASE','SOIL_TEMPERATURE',16,31,'°C'),(1,'BASE','SOIL_MOISTURE',40,70,'%'),
    (1,'BASE','LIGHT_INTENSITY',6000,30000,'lx'),(1,'BASE','SOIL_PH',5.5,7,'pH'),
    (2,'BASE','AIR_TEMPERATURE',18,34,'°C'),(2,'BASE','AIR_HUMIDITY',45,80,'%RH'),
    (2,'BASE','SOIL_TEMPERATURE',16,32,'°C'),(2,'BASE','SOIL_MOISTURE',35,68,'%'),
    (2,'BASE','LIGHT_INTENSITY',5500,34000,'lx'),(2,'BASE','SOIL_PH',5.5,7.5,'pH'),
    (3,'BASE','AIR_TEMPERATURE',20,32,'°C'),(3,'BASE','AIR_HUMIDITY',55,82,'%RH'),
    (3,'BASE','SOIL_TEMPERATURE',18,30,'°C'),(3,'BASE','SOIL_MOISTURE',42,72,'%'),
    (3,'BASE','LIGHT_INTENSITY',7000,28000,'lx'),(3,'BASE','SOIL_PH',5.5,7.2,'pH'),
    (1,'SEEDLING','AIR_TEMPERATURE',20,30,'°C'),(1,'HARVEST','AIR_TEMPERATURE',19,31,'°C'),
    (2,'FLOWERING','LIGHT_INTENSITY',9000,32000,'lx'),(2,'FLOWERING','AIR_HUMIDITY',50,78,'%RH'),
    (3,'BUD_DIFFERENTIATION','SOIL_MOISTURE',45,70,'%');

  CREATE TEMPORARY TABLE dfg_seed_stage_ranges (
    cultivar_id INT NOT NULL, stage_scope VARCHAR(24) NOT NULL, ranges_json JSON NOT NULL,
    PRIMARY KEY (cultivar_id,stage_scope)
  );
  INSERT INTO dfg_seed_stage_ranges
  SELECT cultivar_id, stage_scope, JSON_OBJECTAGG(metric_code, JSON_OBJECT(
    'lower',lower_bound,'upper',upper_bound,'unit',unit_label,'ruleVersion',1,'source',IF(stage_scope='BASE','BASE','STAGE')))
  FROM dfg_seed_rules GROUP BY cultivar_id,stage_scope;

  CREATE TEMPORARY TABLE dfg_seed_overrides (cultivar_id INT PRIMARY KEY, overrides_json JSON NOT NULL);
  INSERT INTO dfg_seed_overrides
  SELECT cultivar_id, JSON_OBJECTAGG(stage_scope,ranges_json)
  FROM dfg_seed_stage_ranges WHERE stage_scope <> 'BASE' GROUP BY cultivar_id;

  INSERT INTO threshold_config (cultivar_id,config_version,base_ranges,stage_overrides,effective_ranges,demo_data,change_note,created_by,created_at)
  SELECT base.cultivar_id,1,base.ranges_json,COALESCE(ov.overrides_json,JSON_OBJECT()),JSON_OBJECT(
    'SEEDLING',JSON_MERGE_PATCH(base.ranges_json,COALESCE(JSON_EXTRACT(ov.overrides_json,'$.SEEDLING'),JSON_OBJECT())),
    'VEGETATIVE',JSON_MERGE_PATCH(base.ranges_json,COALESCE(JSON_EXTRACT(ov.overrides_json,'$.VEGETATIVE'),JSON_OBJECT())),
    'BUD_DIFFERENTIATION',JSON_MERGE_PATCH(base.ranges_json,COALESCE(JSON_EXTRACT(ov.overrides_json,'$.BUD_DIFFERENTIATION'),JSON_OBJECT())),
    'FLOWERING',JSON_MERGE_PATCH(base.ranges_json,COALESCE(JSON_EXTRACT(ov.overrides_json,'$.FLOWERING'),JSON_OBJECT())),
    'FRUIT_SET',JSON_MERGE_PATCH(base.ranges_json,COALESCE(JSON_EXTRACT(ov.overrides_json,'$.FRUIT_SET'),JSON_OBJECT())),
    'HARVEST',JSON_MERGE_PATCH(base.ranges_json,COALESCE(JSON_EXTRACT(ov.overrides_json,'$.HARVEST'),JSON_OBJECT()))),
    1,'初始化演示区间',1,v_now-INTERVAL 155 DAY
  FROM dfg_seed_stage_ranges base LEFT JOIN dfg_seed_overrides ov ON ov.cultivar_id=base.cultivar_id
  WHERE base.stage_scope='BASE';

  SET v_new_moisture = JSON_OBJECT('lower',48.00,'upper',70.00,'unit','%','ruleVersion',2,'source','STAGE');
  INSERT INTO threshold_config (cultivar_id,config_version,base_ranges,stage_overrides,effective_ranges,demo_data,change_note,created_by,created_at)
  SELECT cultivar_id,2,base_ranges,JSON_SET(stage_overrides,'$.FRUIT_SET',JSON_OBJECT('SOIL_MOISTURE',v_new_moisture)),
         JSON_SET(effective_ranges,'$.FRUIT_SET.SOIL_MOISTURE',v_new_moisture),1,
         'V14 坐果期土壤湿度下限由 40% 调至 48%',1,v_now-INTERVAL 20 MINUTE
  FROM threshold_config WHERE cultivar_id=1 AND config_version=1;

  INSERT INTO plot (id,plot_code,name,public_name,plot_type,location_description,owner_id,enabled,row_version,created_by,created_at,updated_at) VALUES
    (11,'A01','监测一号棚','一号棚','GREENHOUSE','示例棚区东侧',2,1,1,1,v_now-INTERVAL 150 DAY,v_now-INTERVAL 150 DAY),
    (12,'A02','花期二号棚','二号棚','GREENHOUSE','演示交接',3,1,2,1,v_now-INTERVAL 150 DAY,v_now-INTERVAL 8 MINUTE),
    (13,'A03','采收三号棚','三号棚','GREENHOUSE','演示分次采收',2,1,1,1,v_now-INTERVAL 150 DAY,v_now-INTERVAL 150 DAY),
    (14,'B01','复测田块一','一号露地','FIELD','演示阈值更新和复测',3,1,1,1,v_now-INTERVAL 150 DAY,v_now-INTERVAL 150 DAY),
    (15,'A04','育苗四号棚','育苗棚','GREENHOUSE','演示待采集和推进阶段',2,1,1,1,v_now-INTERVAL 150 DAY,v_now-INTERVAL 150 DAY),
    (16,'B02','历史档案田块',NULL,'FIELD','当前可开新批',3,1,1,1,v_now-INTERVAL 150 DAY,v_now-INTERVAL 150 DAY),
    (17,'B99','备用停用田块',NULL,'FIELD','停用示例',5,0,2,1,v_now-INTERVAL 150 DAY,v_now-INTERVAL 11 DAY),
    (18,'A05','花芽试验棚',NULL,'GREENHOUSE','演示模拟调控和终止',2,1,1,1,v_now-INTERVAL 150 DAY,v_now-INTERVAL 150 DAY),
    (19,'B03','已撤下田块',NULL,'FIELD','演示发布再撤下',3,1,1,1,v_now-INTERVAL 150 DAY,v_now-INTERVAL 150 DAY);

  INSERT INTO planting_batch (id,batch_code,plot_id,cultivar_id,planting_date,batch_status,note,public_summary,is_published,
                              published_at,published_by,ended_at,ended_by,end_reason,row_version,created_by,created_at,updated_at) VALUES
    (101,'DFG-A01-01',11,1,v_local_day-INTERVAL 98 DAY,'ACTIVE','跨月曲线示例','正在营养生长期，展示不同日期的监测变化。',1,v_now-INTERVAL 1 DAY,1,NULL,NULL,NULL,2,1,v_local_midnight_utc-INTERVAL 98 DAY,v_now-INTERVAL 1 DAY),
    (102,'DFG-A02-01',12,2,v_local_day-INTERVAL 90 DAY,'ACTIVE','交接与更正示例','处于开花期，正在观察光照变化。',1,v_now-INTERVAL 1 DAY,1,NULL,NULL,NULL,2,1,v_local_midnight_utc-INTERVAL 90 DAY,v_now-INTERVAL 1 DAY),
    (103,'DFG-A03-01',13,1,v_local_day-INTERVAL 96 DAY,'ACTIVE','分次采收，可归档','本批次已进入采收期。',1,v_now-INTERVAL 1 DAY,1,NULL,NULL,NULL,2,1,v_local_midnight_utc-INTERVAL 96 DAY,v_now-INTERVAL 1 DAY),
    (104,'DFG-B01-01',14,1,v_local_day-INTERVAL 110 DAY,'ACTIVE','阈值版本变更示例','处于坐果期，正在观察土壤湿度。',1,v_now-INTERVAL 1 DAY,1,NULL,NULL,NULL,2,1,v_local_midnight_utc-INTERVAL 110 DAY,v_now-INTERVAL 1 DAY),
    (105,'DFG-A04-01',15,1,v_local_day-INTERVAL 2 DAY,'ACTIVE','尚未采样，可推进阶段','新批次正在育苗，等待首笔观测。',1,v_now-INTERVAL 1 HOUR,1,NULL,NULL,NULL,2,1,v_local_midnight_utc-INTERVAL 2 DAY,v_now-INTERVAL 1 HOUR),
    (106,'DFG-B02-01',16,3,v_local_day-INTERVAL 140 DAY,'ARCHIVED','已归档示例','上一轮种植已完成采收。',0,NULL,NULL,v_now-INTERVAL 29 DAY,1,NULL,3,1,v_local_midnight_utc-INTERVAL 140 DAY,v_now-INTERVAL 29 DAY),
    (107,'DFG-B02-02',16,3,v_local_day-INTERVAL 28 DAY,'TERMINATED','终止结案示例','种植计划调整。',0,NULL,NULL,v_now-INTERVAL 4 DAY,1,'演示调整种植计划，提前结束批次',3,1,v_local_midnight_utc-INTERVAL 28 DAY,v_now-INTERVAL 4 DAY),
    (108,'DFG-A05-01',18,3,v_local_day-INTERVAL 64 DAY,'ACTIVE','可执行模拟操作或终止',NULL,0,NULL,NULL,NULL,NULL,NULL,1,1,v_local_midnight_utc-INTERVAL 64 DAY,v_local_midnight_utc-INTERVAL 64 DAY),
    (109,'DFG-B03-01',19,2,v_local_day-INTERVAL 31 DAY,'ACTIVE','已撤下公开展示','该批次曾公开展示。',0,NULL,NULL,NULL,NULL,NULL,3,1,v_local_midnight_utc-INTERVAL 31 DAY,v_now-INTERVAL 2 HOUR);

  CREATE TEMPORARY TABLE dfg_seed_stages (
    stage_id INT PRIMARY KEY, batch_id INT NOT NULL, stage_code VARCHAR(24) NOT NULL, days_ago INT NOT NULL
  );
  INSERT INTO dfg_seed_stages VALUES
    (1011,101,'SEEDLING',98),(1012,101,'VEGETATIVE',72),
    (1021,102,'SEEDLING',90),(1022,102,'VEGETATIVE',69),(1023,102,'BUD_DIFFERENTIATION',36),(1024,102,'FLOWERING',12),
    (1031,103,'SEEDLING',96),(1032,103,'VEGETATIVE',75),(1033,103,'BUD_DIFFERENTIATION',55),
    (1034,103,'FLOWERING',33),(1035,103,'FRUIT_SET',21),(1036,103,'HARVEST',9),
    (1041,104,'SEEDLING',110),(1042,104,'VEGETATIVE',83),(1043,104,'BUD_DIFFERENTIATION',61),
    (1044,104,'FLOWERING',30),(1045,104,'FRUIT_SET',10),
    (1051,105,'SEEDLING',2),
    (1061,106,'SEEDLING',140),(1062,106,'VEGETATIVE',120),(1063,106,'BUD_DIFFERENTIATION',100),
    (1064,106,'FLOWERING',80),(1065,106,'FRUIT_SET',60),(1066,106,'HARVEST',43),
    (1071,107,'SEEDLING',28),(1072,107,'VEGETATIVE',16),
    (1081,108,'SEEDLING',64),(1082,108,'VEGETATIVE',47),(1083,108,'BUD_DIFFERENTIATION',5),
    (1091,109,'SEEDLING',31),(1092,109,'VEGETATIVE',10);
  INSERT INTO batch_stage (id,batch_id,stage_code,started_at,created_by,created_at,change_note)
  SELECT stage_id,batch_id,stage_code,v_local_midnight_utc-INTERVAL days_ago DAY,1,
         v_local_midnight_utc-INTERVAL days_ago DAY,IF(stage_code='SEEDLING','初始建档','阶段推进')
  FROM dfg_seed_stages;

  CREATE TEMPORARY TABLE dfg_seed_readings (
    id INT PRIMARY KEY, batch_id INT NOT NULL, stage_id INT NOT NULL, config_version INT NOT NULL,
    sample_no INT NOT NULL, revision_no INT NOT NULL, replaces_id INT NULL, obs_status VARCHAR(10) NOT NULL,
    source_code VARCHAR(6) NOT NULL, observed_at DATETIME(6) NOT NULL, created_at DATETIME(6) NOT NULL,
    air_t DECIMAL(12,2) NOT NULL, air_h DECIMAL(12,2) NOT NULL, soil_t DECIMAL(12,2) NOT NULL,
    soil_h DECIMAL(12,2) NOT NULL, light_lx DECIMAL(12,2) NOT NULL, ph DECIMAL(12,2) NOT NULL,
    actor_id INT NOT NULL, note VARCHAR(120) NULL, correction_reason VARCHAR(120) NULL
  );
  INSERT INTO dfg_seed_readings VALUES
    (10101,101,1011,1,1,1,NULL,'VALID','DEMO',v_now-INTERVAL 80 DAY,v_now-INTERVAL 80 DAY,24,66,22,53,17500,6.2,2,'苗期观测',NULL),
    (10133,101,1012,2,33,1,NULL,'VALID','DEMO',v_now-INTERVAL 15 MINUTE,v_now-INTERVAL 15 MINUTE,26,67,23,56,18200,6.3,2,'今天正常样例',NULL),
    (10134,101,1012,2,34,1,NULL,'VALID','MANUAL',v_now,v_now,27,68,24,57,18600,6.4,2,'最近观测',NULL),
    (10201,102,1024,1,1,1,NULL,'VALID','DEMO',v_now-INTERVAL 140 MINUTE,v_now-INTERVAL 140 MINUTE,26,65,23,54,3600,6.4,2,'光照不足首次触发',NULL),
    (10202,102,1024,1,2,1,NULL,'SUPERSEDED','MANUAL',v_now-INTERVAL 95 MINUTE,v_now-INTERVAL 95 MINUTE,7,65,23,54,3500,6.4,2,'空气温度误录',NULL),
    (10203,102,1024,1,2,2,10202,'VALID','MANUAL',v_now-INTERVAL 95 MINUTE,v_now-INTERVAL 94 MINUTE,26,65,23,54,3500,6.4,2,'保留原采样顺序','温度录入时遗漏十位，核对原记录后更正'),
    (10301,103,1036,2,1,1,NULL,'VALID','DEMO',v_now-INTERVAL 5 MINUTE,v_now-INTERVAL 5 MINUTE,19,60,23,55,19500,7,2,'空气温度及 pH 恰好处于边界',NULL),
    (10401,104,1045,1,1,1,NULL,'VALID','DEMO',v_now-INTERVAL 110 MINUTE,v_now-INTERVAL 110 MINUTE,35,65,24,26,18000,6.2,3,'同一采样触发温度偏高与土壤偏干',NULL),
    (10402,104,1045,1,2,1,NULL,'VALID','MANUAL',v_now-INTERVAL 50 MINUTE,v_now-INTERVAL 50 MINUTE,28,65,24,44,18000,6.2,3,'旧阈值下复测达标，土壤湿度随后更新阈值',NULL),
    (10601,106,1066,1,1,1,NULL,'VALID','DEMO',v_now-INTERVAL 37 DAY,v_now-INTERVAL 37 DAY,26,65,23,56,4800,6.1,3,'历史光照不足',NULL),
    (10602,106,1066,1,2,1,NULL,'VALID','DEMO',v_now-INTERVAL 36 DAY,v_now-INTERVAL 36 DAY,26,65,23,56,13000,6.1,3,'补光后复测',NULL),
    (10701,107,1072,1,1,1,NULL,'VALID','DEMO',v_now-INTERVAL 5 DAY,v_now-INTERVAL 5 DAY,26,89,23,55,17000,6.3,3,'历史空气湿度偏高',NULL),
    (10801,108,1083,1,1,1,NULL,'VALID','DEMO',v_now-INTERVAL 135 MINUTE,v_now-INTERVAL 135 MINUTE,27,65,24,31,15500,6.2,2,'土壤偏干首次触发',NULL),
    (10802,108,1083,1,2,1,NULL,'VALID','MANUAL',v_now-INTERVAL 25 MINUTE,v_now-INTERVAL 25 MINUTE,27,65,24,33,15500,6.2,2,'仍偏干，沿用已有预警',NULL),
    (10901,109,1092,1,1,1,NULL,'VALID','DEMO',v_now-INTERVAL 3 HOUR,v_now-INTERVAL 3 HOUR,27,65,24,54,15500,6.2,3,'内部查看样例',NULL);

  WHILE v_seq <= 32 DO
    SET v_days = 66 - 2*v_seq;
    INSERT INTO dfg_seed_readings VALUES
      (10100+v_seq,101,1012,1,v_seq,1,NULL,'VALID','DEMO',v_local_midnight_utc-INTERVAL v_days DAY+INTERVAL 9 HOUR,
       v_local_midnight_utc-INTERVAL v_days DAY+INTERVAL 9 HOUR,22+MOD(v_seq,7),56+MOD(v_seq,12),
       20+MOD(v_seq,5),47+MOD(v_seq,10),14000+MOD(v_seq,9)*700,6+MOD(v_seq,7)/10,2,'跨日周月历史观测',NULL);
    SET v_seq = v_seq+1;
  END WHILE;

  INSERT INTO observation (id,batch_id,stage_id,cultivar_id,config_version,sample_no,revision_no,replaces_observation_id,
                           observation_status,observation_source,observed_at,air_temperature,air_humidity,soil_temperature,soil_moisture,
                           light_intensity,soil_ph,threshold_snapshot,judgments,note,correction_reason,created_by,created_at)
  SELECT r.id,r.batch_id,r.stage_id,r.cultivar_id,r.config_version,r.sample_no,r.revision_no,r.replaces_id,
         r.obs_status,r.source_code,r.observed_at,r.air_t,r.air_h,r.soil_t,r.soil_h,r.light_lx,r.ph,r.snapshot,
         JSON_OBJECT(
           'AIR_TEMPERATURE',CASE WHEN r.air_t < JSON_EXTRACT(r.snapshot,'$.AIR_TEMPERATURE.lower') THEN 'LOW' WHEN r.air_t > JSON_EXTRACT(r.snapshot,'$.AIR_TEMPERATURE.upper') THEN 'HIGH' ELSE 'NORMAL' END,
           'AIR_HUMIDITY',CASE WHEN r.air_h < JSON_EXTRACT(r.snapshot,'$.AIR_HUMIDITY.lower') THEN 'LOW' WHEN r.air_h > JSON_EXTRACT(r.snapshot,'$.AIR_HUMIDITY.upper') THEN 'HIGH' ELSE 'NORMAL' END,
           'SOIL_TEMPERATURE',CASE WHEN r.soil_t < JSON_EXTRACT(r.snapshot,'$.SOIL_TEMPERATURE.lower') THEN 'LOW' WHEN r.soil_t > JSON_EXTRACT(r.snapshot,'$.SOIL_TEMPERATURE.upper') THEN 'HIGH' ELSE 'NORMAL' END,
           'SOIL_MOISTURE',CASE WHEN r.soil_h < JSON_EXTRACT(r.snapshot,'$.SOIL_MOISTURE.lower') THEN 'LOW' WHEN r.soil_h > JSON_EXTRACT(r.snapshot,'$.SOIL_MOISTURE.upper') THEN 'HIGH' ELSE 'NORMAL' END,
           'LIGHT_INTENSITY',CASE WHEN r.light_lx < JSON_EXTRACT(r.snapshot,'$.LIGHT_INTENSITY.lower') THEN 'LOW' WHEN r.light_lx > JSON_EXTRACT(r.snapshot,'$.LIGHT_INTENSITY.upper') THEN 'HIGH' ELSE 'NORMAL' END,
           'SOIL_PH',CASE WHEN r.ph < JSON_EXTRACT(r.snapshot,'$.SOIL_PH.lower') THEN 'LOW' WHEN r.ph > JSON_EXTRACT(r.snapshot,'$.SOIL_PH.upper') THEN 'HIGH' ELSE 'NORMAL' END
         ),r.note,r.correction_reason,r.actor_id,r.created_at
  FROM (
    SELECT sr.*,b.cultivar_id,JSON_EXTRACT(t.effective_ranges,CONCAT('$.',s.stage_code)) AS snapshot
    FROM dfg_seed_readings sr JOIN planting_batch b ON b.id=sr.batch_id JOIN batch_stage s ON s.id=sr.stage_id
    JOIN threshold_config t ON t.cultivar_id=b.cultivar_id AND t.config_version=sr.config_version
  ) r ORDER BY r.id;

  INSERT INTO alert (id,batch_id,stage_id,metric_code,alert_status,assignee_id,first_observation_id,latest_observation_id,
                     triggered_at,treatment_sample_no,treatment_submitted_at,close_reason,close_observation_id,close_conclusion,closed_by,closed_at,row_version,updated_at) VALUES
    (201,102,1024,'LIGHT_INTENSITY','PENDING',3,10201,10203,v_now-INTERVAL 140 MINUTE,NULL,NULL,NULL,NULL,NULL,NULL,NULL,3,v_now-INTERVAL 8 MINUTE),
    (202,102,1024,'AIR_TEMPERATURE','CLOSED',2,10202,10203,v_now-INTERVAL 95 MINUTE,NULL,NULL,'INPUT_CORRECTED',10203,'更正后温度处于首次观测区间',2,v_now-INTERVAL 93 MINUTE,3,v_now-INTERVAL 93 MINUTE),
    (203,104,1045,'SOIL_MOISTURE','WAITING_RETEST',3,10401,10402,v_now-INTERVAL 110 MINUTE,1,v_now-INTERVAL 75 MINUTE,NULL,NULL,NULL,NULL,NULL,4,v_now-INTERVAL 50 MINUTE),
    (204,104,1045,'AIR_TEMPERATURE','CLOSED',3,10401,10402,v_now-INTERVAL 110 MINUTE,1,v_now-INTERVAL 74 MINUTE,'RETEST_PASSED',10402,'新采样确认空气温度恢复',3,v_now-INTERVAL 48 MINUTE,4,v_now-INTERVAL 48 MINUTE),
    (205,108,1083,'SOIL_MOISTURE','PROCESSING',2,10801,10802,v_now-INTERVAL 135 MINUTE,NULL,NULL,NULL,NULL,NULL,NULL,NULL,3,v_now-INTERVAL 25 MINUTE),
    (206,107,1072,'AIR_HUMIDITY','CLOSED',3,10701,10701,v_now-INTERVAL 5 DAY,NULL,NULL,'BATCH_TERMINATED',NULL,'种植计划调整，随批次终止结案',1,v_now-INTERVAL 4 DAY,2,v_now-INTERVAL 4 DAY),
    (207,106,1066,'LIGHT_INTENSITY','CLOSED',3,10601,10602,v_now-INTERVAL 37 DAY,1,v_now-INTERVAL 37 DAY+INTERVAL 45 MINUTE,'RETEST_PASSED',10602,'模拟补光后复测达标',3,v_now-INTERVAL 36 DAY+INTERVAL 5 MINUTE,4,v_now-INTERVAL 36 DAY+INTERVAL 5 MINUTE);

  INSERT INTO in_app_message (id,alert_id,recipient_id,delivery_no,message_type,title,content,created_at,read_at) VALUES
    (301,201,2,1,'ALERT_TRIGGERED','二号棚光照不足','开花期光照低于阈值，请核查。',v_now-INTERVAL 140 MINUTE,v_now-INTERVAL 130 MINUTE),
    (302,201,3,2,'ALERT_HANDOVER','二号棚有待接办预警','地块已转派给您，请查看光照预警。',v_now-INTERVAL 8 MINUTE,NULL),
    (303,202,2,1,'ALERT_TRIGGERED','二号棚空气温度偏低','请复核测值和当前阈值。',v_now-INTERVAL 95 MINUTE,v_now-INTERVAL 94 MINUTE),
    (304,203,3,1,'ALERT_TRIGGERED','一号露地土壤偏干','坐果期土壤湿度低于阈值。',v_now-INTERVAL 110 MINUTE,v_now-INTERVAL 106 MINUTE),
    (305,204,3,1,'ALERT_TRIGGERED','一号露地空气温度偏高','坐果期空气温度高于阈值。',v_now-INTERVAL 110 MINUTE,v_now-INTERVAL 106 MINUTE),
    (306,205,2,1,'ALERT_TRIGGERED','花芽试验棚土壤偏干','请登记处理措施并复测。',v_now-INTERVAL 135 MINUTE,v_now-INTERVAL 131 MINUTE),
    (307,206,3,1,'ALERT_TRIGGERED','历史档案田块空气湿度偏高','请检查田间环境。',v_now-INTERVAL 5 DAY,NULL),
    (308,207,3,1,'ALERT_TRIGGERED','历史档案田块光照不足','请查看历史补光处置。',v_now-INTERVAL 37 DAY,v_now-INTERVAL 37 DAY+INTERVAL 10 MINUTE);

  INSERT INTO growth_record (id,batch_id,stage_id,alert_id,record_kind,activity_code,occurred_at,description,quantity,quantity_unit,
                             weight_kg,quality_grade,fruit_count,note,created_by,created_at,row_version,voided_by,voided_at,void_reason) VALUES
    (401,101,1011,NULL,'FARM','INSPECT',v_now-INTERVAL 85 DAY,'记录苗期发芽情况',NULL,NULL,NULL,NULL,NULL,NULL,2,v_now-INTERVAL 85 DAY,1,NULL,NULL,NULL),
    (402,101,1012,NULL,'FARM','FERTILIZE',v_now-INTERVAL 6 DAY,'登记施肥',2,'kg',NULL,NULL,NULL,'操作记录示例',2,v_now-INTERVAL 6 DAY,1,NULL,NULL,NULL),
    (403,101,1012,NULL,'FARM','PRUNE',v_now-INTERVAL 3 DAY,'维护整枝',NULL,NULL,NULL,NULL,NULL,NULL,2,v_now-INTERVAL 3 DAY,1,NULL,NULL,NULL),
    (404,103,1035,NULL,'FARM','BAG',v_now-INTERVAL 15 DAY,'记录套袋进度',80,'个',NULL,NULL,NULL,NULL,2,v_now-INTERVAL 15 DAY,1,NULL,NULL,NULL),
    (405,103,1036,NULL,'HARVEST','HARVEST',v_now-INTERVAL 5 DAY,'第一次分批采收',NULL,NULL,120.50,'一级',420,NULL,2,v_now-INTERVAL 5 DAY,1,NULL,NULL,NULL),
    (406,103,1036,NULL,'HARVEST','HARVEST',v_now-INTERVAL 1 HOUR,'第二次采收误录',NULL,NULL,999.95,'一级',300,NULL,2,v_now-INTERVAL 59 MINUTE,2,2,v_now-INTERVAL 58 MINUTE,'小数点录入错误，重新登记'),
    (407,103,1036,NULL,'HARVEST','HARVEST',v_now-INTERVAL 1 HOUR,'第二次采收更正登记',NULL,NULL,85.25,'二级',300,NULL,2,v_now-INTERVAL 57 MINUTE,1,NULL,NULL,NULL),
    (408,106,1066,NULL,'HARVEST','HARVEST',v_now-INTERVAL 35 DAY,'历史第一批采收',NULL,NULL,71.25,'一级',185,NULL,3,v_now-INTERVAL 35 DAY,1,NULL,NULL,NULL),
    (409,106,1066,NULL,'HARVEST','HARVEST',v_now-INTERVAL 32 DAY,'历史第二批采收',NULL,NULL,44.75,'二级',125,NULL,1,v_now-INTERVAL 32 DAY,1,NULL,NULL,NULL),
    (410,104,1045,203,'SIMULATED_CONTROL','IRRIGATE',v_now-INTERVAL 81 MINUTE,'模拟灌溉执行成功',NULL,NULL,NULL,NULL,NULL,'复测需技术员另行提交',3,v_now-INTERVAL 81 MINUTE,1,NULL,NULL,NULL),
    (411,104,1045,204,'SIMULATED_CONTROL','VENTILATE',v_now-INTERVAL 80 MINUTE,'模拟通风执行成功',NULL,NULL,NULL,NULL,NULL,NULL,3,v_now-INTERVAL 80 MINUTE,1,NULL,NULL,NULL),
    (412,106,1066,207,'SIMULATED_CONTROL','SUPPLEMENT_LIGHT',v_now-INTERVAL 37 DAY+INTERVAL 30 MINUTE,'模拟补光执行成功',NULL,NULL,NULL,NULL,NULL,NULL,3,v_now-INTERVAL 37 DAY+INTERVAL 30 MINUTE,1,NULL,NULL,NULL),
    (413,108,1083,NULL,'FARM','INSPECT',v_now-INTERVAL 2 HOUR,'巡查根区，待补录处置内容',NULL,NULL,NULL,NULL,NULL,NULL,2,v_now-INTERVAL 2 HOUR,1,NULL,NULL,NULL);

  INSERT INTO operation_log (actor_id,action_code,target_type,target_id,alert_id,result_id,detail,acted_at) VALUES
    (NULL,'ALERT_TRIGGERED','ALERT',201,201,10201,JSON_OBJECT('metric','LIGHT_INTENSITY','recipientId',2),v_now-INTERVAL 140 MINUTE),
    (NULL,'ALERT_TRIGGERED','ALERT',202,202,10202,JSON_OBJECT('metric','AIR_TEMPERATURE','recipientId',2),v_now-INTERVAL 95 MINUTE),
    (2,'CORRECT_OBSERVATION','OBSERVATION',10202,202,10203,JSON_OBJECT('reason','原始空气温度误录','sampleNo',2),v_now-INTERVAL 94 MINUTE),
    (2,'CLOSE_ALERT','ALERT',202,202,10203,JSON_OBJECT('reason','INPUT_CORRECTED','sourceObservationId',10202),v_now-INTERVAL 93 MINUTE),
    (1,'REASSIGN_PLOT','PLOT',12,NULL,3,JSON_OBJECT('fromOwnerId',2,'toOwnerId',3,'reason','轮班交接'),v_now-INTERVAL 8 MINUTE),
    (1,'HANDOVER_ALERT','ALERT',201,201,302,JSON_OBJECT('fromOwnerId',2,'toOwnerId',3,'status','PENDING'),v_now-INTERVAL 8 MINUTE),
    (NULL,'ALERT_TRIGGERED','ALERT',203,203,10401,JSON_OBJECT('metric','SOIL_MOISTURE','recipientId',3),v_now-INTERVAL 110 MINUTE),
    (NULL,'ALERT_TRIGGERED','ALERT',204,204,10401,JSON_OBJECT('metric','AIR_TEMPERATURE','recipientId',3),v_now-INTERVAL 110 MINUTE),
    (3,'START_ALERT','ALERT',203,203,NULL,JSON_OBJECT('status','PROCESSING'),v_now-INTERVAL 91 MINUTE),
    (3,'START_ALERT','ALERT',204,204,NULL,JSON_OBJECT('status','PROCESSING'),v_now-INTERVAL 90 MINUTE),
    (3,'SIMULATE_ACTION','ALERT',204,204,411,JSON_OBJECT('activityCode','VENTILATE'),v_now-INTERVAL 80 MINUTE),
    (3,'SUBMIT_TREATMENT','ALERT',203,203,410,JSON_OBJECT('measure','模拟灌溉','note','采集新观测核实湿度','baselineSampleNo',1),v_now-INTERVAL 75 MINUTE),
    (3,'SUBMIT_TREATMENT','ALERT',204,204,411,JSON_OBJECT('measure','模拟通风','baselineSampleNo',1),v_now-INTERVAL 74 MINUTE),
    (3,'CLOSE_ALERT','ALERT',204,204,10402,JSON_OBJECT('reason','RETEST_PASSED'),v_now-INTERVAL 48 MINUTE),
    (1,'PUBLISH_THRESHOLDS','CULTIVAR',1,NULL,2,JSON_OBJECT('stage','FRUIT_SET','metric','SOIL_MOISTURE','prior',40,'current',48),v_now-INTERVAL 20 MINUTE),
    (NULL,'ALERT_TRIGGERED','ALERT',205,205,10801,JSON_OBJECT('metric','SOIL_MOISTURE','recipientId',2),v_now-INTERVAL 135 MINUTE),
    (2,'START_ALERT','ALERT',205,205,NULL,JSON_OBJECT('status','PROCESSING'),v_now-INTERVAL 2 HOUR),
    (NULL,'ALERT_TRIGGERED','ALERT',206,206,10701,JSON_OBJECT('metric','AIR_HUMIDITY','recipientId',3),v_now-INTERVAL 5 DAY),
    (1,'TERMINATE_BATCH','BATCH',107,NULL,107,JSON_OBJECT('reason','调整种植计划','priorStatus','ACTIVE','status','TERMINATED'),v_now-INTERVAL 4 DAY),
    (1,'CLOSE_ALERT','ALERT',206,206,NULL,JSON_OBJECT('reason','BATCH_TERMINATED','batchId',107),v_now-INTERVAL 4 DAY),
    (NULL,'ALERT_TRIGGERED','ALERT',207,207,10601,JSON_OBJECT('metric','LIGHT_INTENSITY','recipientId',3),v_now-INTERVAL 37 DAY),
    (3,'START_ALERT','ALERT',207,207,NULL,JSON_OBJECT('status','PROCESSING'),v_now-INTERVAL 37 DAY+INTERVAL 20 MINUTE),
    (3,'SIMULATE_ACTION','ALERT',207,207,412,JSON_OBJECT('activityCode','SUPPLEMENT_LIGHT'),v_now-INTERVAL 37 DAY+INTERVAL 30 MINUTE),
    (3,'SUBMIT_TREATMENT','ALERT',207,207,412,JSON_OBJECT('measure','模拟补光','baselineSampleNo',1),v_now-INTERVAL 37 DAY+INTERVAL 45 MINUTE),
    (3,'CLOSE_ALERT','ALERT',207,207,10602,JSON_OBJECT('reason','RETEST_PASSED'),v_now-INTERVAL 36 DAY+INTERVAL 5 MINUTE),
    (1,'ARCHIVE_BATCH','BATCH',106,NULL,106,JSON_OBJECT('harvestKg',116.00,'status','ARCHIVED'),v_now-INTERVAL 29 DAY),
    (2,'VOID_GROWTH_RECORD','GROWTH_RECORD',406,NULL,406,JSON_OBJECT('reason','小数点录入错误'),v_now-INTERVAL 58 MINUTE),
    (1,'PUBLISH_BATCH','BATCH',109,NULL,109,JSON_OBJECT('published',1),v_now-INTERVAL 1 DAY),
    (1,'UNPUBLISH_BATCH','BATCH',109,NULL,109,JSON_OBJECT('published',0),v_now-INTERVAL 2 HOUR);

  -- 用同一键重放时，权限重新检查后返回原记录 410。不同请求体按摘要冲突处理。
  INSERT INTO operation_log (actor_id,action_code,target_type,target_id,alert_id,idempotency_key,request_hash,
                             result_id,result_snapshot,detail,acted_at) VALUES
    (3,'SIMULATE_ACTION','ALERT',203,203,'2f4c47f0-c626-46a1-9430-ca6408500203',
     UNHEX(SHA2('{"actionCode":"IRRIGATE","note":"复测需技术员另行提交"}',256)),
     410,JSON_OBJECT('recordId','410','simulated',TRUE,'actionCode','IRRIGATE','result','模拟灌溉已登记',
       'executedAt',DATE_FORMAT(v_now-INTERVAL 81 MINUTE,'%Y-%m-%dT%H:%i:%s.%fZ')),JSON_OBJECT('activityCode','IRRIGATE'),v_now-INTERVAL 81 MINUTE),
    (1,'DEMO_SEED_V1','SYSTEM',0,NULL,NULL,NULL,NULL,NULL,JSON_OBJECT('version',1,'fixtureClockUtc',v_now),v_now);

  COMMIT;
END$$
DELIMITER ;

CALL dfg_seed_demo_v1();
DROP PROCEDURE dfg_seed_demo_v1;

-- 快速核对。A03 有效采收 205.75 kg，B02 历史批次 DFG-B02-01 有效采收 116.00 kg。
SELECT role_code, COUNT(*) AS demo_accounts FROM app_user GROUP BY role_code ORDER BY role_code;
SELECT batch_id, SUM(weight_kg) AS valid_harvest_kg FROM v_valid_harvest GROUP BY batch_id ORDER BY batch_id;
SELECT plot_name,stage_code,growth_status FROM v_public_growth ORDER BY batch_id;
