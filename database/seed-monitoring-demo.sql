-- 连续观测用例。先导入 seed-demo.sql；只追加专用演示批次，不改动已有观测、复测证据或预警。
USE dragon_fruit_growth;
SET NAMES utf8mb4;
SET time_zone = '+00:00';

DROP PROCEDURE IF EXISTS dfg_seed_monitoring_v1;
DELIMITER $$
CREATE PROCEDURE dfg_seed_monitoring_v1() SQL SECURITY INVOKER
seed: BEGIN
  DECLARE now_utc DATETIME(6) DEFAULT UTC_TIMESTAMP(6);
  DECLARE first_utc DATETIME;
  DECLARE guard_id BIGINT UNSIGNED;
  DECLARE admin_id BIGINT UNSIGNED;
  DECLARE tech_a BIGINT UNSIGNED;
  DECLARE tech_b BIGINT UNSIGNED;
  DECLARE n INT DEFAULT 0;
  DECLARE samples INT;
  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  START TRANSACTION;
  SELECT id INTO guard_id FROM operation_log WHERE id=1 AND action_code='ADMIN_ROSTER_GUARD' FOR UPDATE;
  IF guard_id IS NULL OR NOT EXISTS (SELECT 1 FROM operation_log WHERE action_code='DEMO_SEED_V1' AND target_type='SYSTEM') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Import the original demo seed first';
  END IF;
  IF EXISTS (SELECT 1 FROM operation_log WHERE action_code='DEMO_MONITORING_V1' AND target_type='SYSTEM') THEN
    COMMIT;
    LEAVE seed;
  END IF;
  SELECT id INTO admin_id FROM app_user WHERE email='admin@example.test' AND role_code='ADMIN' AND enabled=1;
  SELECT id INTO tech_a FROM app_user WHERE email='tech-a@example.test' AND role_code='TECHNICIAN' AND enabled=1;
  SELECT id INTO tech_b FROM app_user WHERE email='tech-b@example.test' AND role_code='TECHNICIAN' AND enabled=1;
  IF admin_id IS NULL OR tech_a IS NULL OR tech_b IS NULL
      OR (SELECT COUNT(*) FROM cultivar WHERE id IN (1,2,3) AND enabled=1)<>3 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Expected demo accounts and cultivars are unavailable';
  END IF;

  SET first_utc=CAST(DATE(now_utc+INTERVAL 8 HOUR)-INTERVAL 62 DAY AS DATETIME)-INTERVAL 8 HOUR;
  CREATE TEMPORARY TABLE dfg_monitor_site (
    code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    label VARCHAR(80) NOT NULL, category VARCHAR(12) NOT NULL,
    cultivar_id BIGINT UNSIGNED NOT NULL, phase INT NOT NULL, owner_id BIGINT UNSIGNED NOT NULL
  );
  INSERT INTO dfg_monitor_site VALUES
    ('DEMO-M01','红心连续观测棚','GREENHOUSE',1,2,tech_a),
    ('DEMO-M02','白心连续观测棚','GREENHOUSE',2,4,tech_b),
    ('DEMO-M03','黄皮连续观测田','FIELD',3,5,tech_a);

  INSERT INTO plot(plot_code,name,public_name,plot_type,location_description,owner_id,created_by,created_at,updated_at)
  SELECT code,label,label,category,'连续环境监测演示地块',owner_id,admin_id,now_utc-INTERVAL 155 DAY,now_utc
  FROM dfg_monitor_site;
  INSERT INTO planting_batch(batch_code,plot_id,cultivar_id,planting_date,note,public_summary,is_published,published_at,published_by,created_by,created_at,updated_at)
  SELECT CONCAT(d.code,'-01'),p.id,d.cultivar_id,DATE(now_utc+INTERVAL 8 HOUR)-INTERVAL 150 DAY,
    '连续观测演示，六项指标每小时两笔模拟样本',
    '连续环境监测演示批次。可比较六项环境指标在日、周、月尺度下的变化。',1,
    first_utc,admin_id,admin_id,now_utc,now_utc
  FROM dfg_monitor_site d JOIN plot p ON p.plot_code=d.code ORDER BY d.code;

  CREATE TEMPORARY TABLE dfg_monitor_day(n INT NOT NULL PRIMARY KEY);
  CREATE TEMPORARY TABLE dfg_monitor_slot(n INT NOT NULL PRIMARY KEY);
  WHILE n<=62 DO
    INSERT INTO dfg_monitor_day VALUES (n);
    IF n<48 THEN INSERT INTO dfg_monitor_slot VALUES (n); END IF;
    SET n=n+1;
  END WHILE;

  INSERT INTO batch_stage(batch_id,stage_code,started_at,created_by,created_at,change_note)
  SELECT b.id,ELT(day.n+1,'SEEDLING','VEGETATIVE','BUD_DIFFERENTIATION','FLOWERING','FRUIT_SET'),
    now_utc-INTERVAL (150-day.n*15) DAY,admin_id,now_utc-INTERVAL (150-day.n*15) DAY,'演示阶段记录'
  FROM dfg_monitor_site d JOIN planting_batch b ON b.batch_code=CONCAT(d.code,'-01')
  JOIN dfg_monitor_day day ON day.n<d.phase;

  INSERT INTO observation(batch_id,stage_id,cultivar_id,config_version,sample_no,observation_source,observed_at,
    air_temperature,air_humidity,soil_temperature,soil_moisture,light_intensity,soil_ph,threshold_snapshot,judgments,note,created_by,created_at)
  SELECT batch_id,stage_id,cultivar_id,config_version,sample_no,'DEMO',measured_at,
    ROUND(JSON_EXTRACT(ranges_json,'$.AIR_TEMPERATURE.lower')*(1-f)+JSON_EXTRACT(ranges_json,'$.AIR_TEMPERATURE.upper')*f,2),
    ROUND(JSON_EXTRACT(ranges_json,'$.AIR_HUMIDITY.lower')*f+JSON_EXTRACT(ranges_json,'$.AIR_HUMIDITY.upper')*(1-f),2),
    ROUND(JSON_EXTRACT(ranges_json,'$.SOIL_TEMPERATURE.lower')*(1-soil_f)+JSON_EXTRACT(ranges_json,'$.SOIL_TEMPERATURE.upper')*soil_f,2),
    ROUND(JSON_EXTRACT(ranges_json,'$.SOIL_MOISTURE.lower')*(1-water_f)+JSON_EXTRACT(ranges_json,'$.SOIL_MOISTURE.upper')*water_f,2),
    ROUND(JSON_EXTRACT(ranges_json,'$.LIGHT_INTENSITY.lower')*(1-light_f)+JSON_EXTRACT(ranges_json,'$.LIGHT_INTENSITY.upper')*light_f,2),
    ROUND(JSON_EXTRACT(ranges_json,'$.SOIL_PH.lower')*ph_f+JSON_EXTRACT(ranges_json,'$.SOIL_PH.upper')*(1-ph_f),2),
    ranges_json,JSON_OBJECT('AIR_TEMPERATURE','NORMAL','AIR_HUMIDITY','NORMAL','SOIL_TEMPERATURE','NORMAL',
      'SOIL_MOISTURE','NORMAL','LIGHT_INTENSITY','NORMAL','SOIL_PH','NORMAL'),'连续采样演示数据',owner_id,measured_at
  FROM (
    SELECT b.id AS batch_id,s.id AS stage_id,b.cultivar_id,t.config_version,d.owner_id,
      day.n*48+slot.n+1 AS sample_no,
      first_utc+INTERVAL day.n DAY+INTERVAL (slot.n*30+10) MINUTE AS measured_at,
      JSON_EXTRACT(t.effective_ranges,CONCAT('$.',s.stage_code)) AS ranges_json,
      .52+.22*COS((slot.n-28)*PI()/24)+.07*SIN(day.n*.53+d.phase) AS f,
      .50+.15*COS((slot.n-33)*PI()/24)+.07*SIN(day.n*.48+d.phase) AS soil_f,
      .65-.028*MOD(day.n,9)-.09*COS((slot.n-28)*PI()/24) AS water_f,
      .23+.45*GREATEST(0,SIN((slot.n-12)*PI()/27))+.07*SIN(day.n*.73+d.phase) AS light_f,
      .50+.13*SIN(day.n*.26+slot.n*.055+d.phase) AS ph_f
    FROM dfg_monitor_site d JOIN planting_batch b ON b.batch_code=CONCAT(d.code,'-01')
    JOIN batch_stage s ON s.batch_id=b.id AND s.stage_code=ELT(d.phase,'SEEDLING','VEGETATIVE','BUD_DIFFERENTIATION','FLOWERING','FRUIT_SET')
    JOIN threshold_config t ON t.cultivar_id=b.cultivar_id
      AND t.config_version=(SELECT MAX(x.config_version) FROM threshold_config x WHERE x.cultivar_id=b.cultivar_id)
    CROSS JOIN dfg_monitor_day day CROSS JOIN dfg_monitor_slot slot
  ) samples_by_time
  WHERE measured_at<=now_utc ORDER BY batch_id,sample_no;

  SET samples=ROW_COUNT();
  IF samples<3*62*48 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Continuous monitoring cases are missing a full historical series';
  END IF;
  INSERT INTO operation_log(action_code,target_type,target_id,detail)
  VALUES ('DEMO_MONITORING_V1','SYSTEM',0,JSON_OBJECT('observations',samples,'startsUtc',first_utc,'endsUtc',now_utc));
  DROP TEMPORARY TABLE dfg_monitor_site,dfg_monitor_day,dfg_monitor_slot;
  COMMIT;
END$$
DELIMITER ;
CALL dfg_seed_monitoring_v1();
DROP PROCEDURE dfg_seed_monitoring_v1;
