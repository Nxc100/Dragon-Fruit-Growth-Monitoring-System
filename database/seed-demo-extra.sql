-- 保留原始演示用例。先导入 schema.sql、migrations/001-growth-favorites.sql 和 seed-demo.sql。
-- 在含 DEMO_SEED_V1 标记的演示库运行；成功后重复导入不再写入。
USE dragon_fruit_growth;
SET NAMES utf8mb4;
SET time_zone = '+00:00';

DROP PROCEDURE IF EXISTS dfg_seed_demo_extra_v1;
DELIMITER $$
CREATE PROCEDURE dfg_seed_demo_extra_v1() SQL SECURITY INVOKER
seed: BEGIN
  DECLARE now_utc DATETIME(6) DEFAULT UTC_TIMESTAMP(6);
  DECLARE legacy_picture VARCHAR(255) DEFAULT 'assets/seed/测试图片.jpg';
  DECLARE guard_id BIGINT UNSIGNED;
  DECLARE admin_id BIGINT UNSIGNED;
  DECLARE tech_a BIGINT UNSIGNED;
  DECLARE tech_b BIGINT UNSIGNED;
  DECLARE viewer_id BIGINT UNSIGNED;
  DECLARE pending_id BIGINT UNSIGNED;
  DECLARE retest_id BIGINT UNSIGNED;
  DECLARE simulated_id BIGINT UNSIGNED;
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
  IF EXISTS (SELECT 1 FROM operation_log WHERE action_code='DEMO_SEED_EXTRA_V1' AND target_type='SYSTEM') THEN
    COMMIT;
    LEAVE seed;
  END IF;
  SELECT id INTO admin_id FROM app_user WHERE email='admin@example.test' AND role_code='ADMIN' AND enabled=1;
  SELECT id INTO tech_a FROM app_user WHERE email='tech-a@example.test' AND role_code='TECHNICIAN' AND enabled=1;
  SELECT id INTO tech_b FROM app_user WHERE email='tech-b@example.test' AND role_code='TECHNICIAN' AND enabled=1;
  SELECT id INTO viewer_id FROM app_user WHERE email='viewer@example.test' AND role_code='USER' AND enabled=1;
  IF admin_id IS NULL OR tech_a IS NULL OR tech_b IS NULL OR viewer_id IS NULL
      OR (SELECT COUNT(*) FROM cultivar WHERE id IN (1,2,3) AND enabled=1)<>3 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Expected demo accounts and cultivars are unavailable';
  END IF;

  UPDATE app_user SET avatar_path=CASE email
      WHEN 'admin@example.test' THEN 'assets/seed/portraits/stefan-stefancik.jpg'
      WHEN 'tech-a@example.test' THEN 'assets/seed/portraits/jake-nackos.jpg'
      WHEN 'tech-b@example.test' THEN 'assets/seed/portraits/pixabay.jpg'
      WHEN 'viewer@example.test' THEN 'assets/seed/portraits/andrea-piacquadio.jpg'
      ELSE 'assets/seed/portraits/jake-nackos.jpg' END,
      avatar_version=avatar_version+1,row_version=row_version+1
  WHERE avatar_path=legacy_picture AND email IN
    ('admin@example.test','tech-a@example.test','tech-b@example.test','viewer@example.test','reviewer@example.test');

  UPDATE cultivar SET cover_image_path=CASE name
    WHEN '红心火龙果' THEN 'assets/seed/varieties/red-flesh.jpg'
    WHEN '白心火龙果' THEN 'assets/seed/varieties/white-flesh.jpg'
    ELSE 'assets/seed/varieties/yellow-pitaya.jpg' END,
    row_version=row_version+1
  WHERE cover_image_path=legacy_picture AND id IN (1,2,3) AND name IN ('红心火龙果','白心火龙果','黄皮火龙果');

  INSERT INTO plot(plot_code,name,public_name,plot_type,location_description,owner_id,created_by,created_at,updated_at) VALUES
    ('DEMO-D01','红心丰收棚','红心丰收棚','GREENHOUSE','北区演示棚 · 分批采收与产量趋势',tech_a,admin_id,now_utc-INTERVAL 160 DAY,now_utc),
    ('DEMO-D02','白心授粉棚','白心授粉棚','GREENHOUSE','南区演示棚 · 开花、光照不足与预警接办',tech_b,admin_id,now_utc-INTERVAL 160 DAY,now_utc),
    ('DEMO-D03','黄皮坐果田','黄皮坐果田','FIELD','东侧示范田 · 根区过湿、模拟处置与复测结案',tech_b,admin_id,now_utc-INTERVAL 160 DAY,now_utc),
    ('DEMO-D04','新苗观察棚','新苗观察棚','GREENHOUSE','育苗区 · 首次采样、阶段推进和发布',tech_a,admin_id,now_utc-INTERVAL 18 DAY,now_utc),
    ('DEMO-D05','备用试种地',NULL,'FIELD','空闲地块 · 可演示创建批次',tech_a,admin_id,now_utc-INTERVAL 5 DAY,now_utc);

  CREATE TEMPORARY TABLE dfg_extra_case (
    plot_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    cultivar_id TINYINT NOT NULL, phase TINYINT NOT NULL, sample_count TINYINT NOT NULL, summary VARCHAR(300) NOT NULL
  );
  INSERT INTO dfg_extra_case VALUES
    ('DEMO-D01',1,6,24,'红心品种已进入采收期，按成熟度分批采摘。可查看近一个月的阶段记录和采收进展。'),
    ('DEMO-D02',2,4,10,'白心品种处于开花期，连续记录棚内光照与湿度，观察花朵及授粉情况。'),
    ('DEMO-D03',3,5,12,'黄皮品种处于坐果期，持续记录土壤水分与幼果发育。'),
    ('DEMO-D04',1,1,0,'新苗批次，待完成首次观测后发布。');

  INSERT INTO planting_batch(batch_code,plot_id,cultivar_id,planting_date,note,public_summary,is_published,published_at,published_by,created_by,created_at,updated_at)
  SELECT CONCAT(d.plot_code,'-01'),p.id,d.cultivar_id,DATE(DATE_ADD(now_utc,INTERVAL 8 HOUR))-INTERVAL IF(d.phase=1,8,150) DAY,
    '补充演示批次',d.summary,d.phase<>1,IF(d.phase=1,NULL,now_utc-INTERVAL 1 DAY),IF(d.phase=1,NULL,admin_id),admin_id,
    now_utc-INTERVAL IF(d.phase=1,8,150) DAY,now_utc
  FROM dfg_extra_case d JOIN plot p ON p.plot_code=d.plot_code;

  CREATE TEMPORARY TABLE dfg_extra_seq(n INT NOT NULL PRIMARY KEY);
  INSERT INTO dfg_extra_seq VALUES (1),(2),(3),(4),(5),(6),(7),(8),(9),(10),(11),(12),(13),(14),(15),(16),(17),(18),(19),(20),(21),(22),(23),(24);
  INSERT INTO batch_stage(batch_id,stage_code,started_at,created_by,created_at,change_note)
  SELECT b.id,ELT(q.n,'SEEDLING','VEGETATIVE','BUD_DIFFERENTIATION','FLOWERING','FRUIT_SET','HARVEST'),
    now_utc-INTERVAL IF(d.phase=1,8,(150-(q.n-1)*22)) DAY,admin_id,
    now_utc-INTERVAL IF(d.phase=1,8,(150-(q.n-1)*22)) DAY,'演示生长阶段记录'
  FROM dfg_extra_case d JOIN planting_batch b ON b.batch_code=CONCAT(d.plot_code,'-01')
  JOIN dfg_extra_seq q ON q.n<=d.phase;

  CREATE TEMPORARY TABLE dfg_extra_reading (
    batch_id BIGINT UNSIGNED NOT NULL, stage_id BIGINT UNSIGNED NOT NULL, cultivar_id BIGINT UNSIGNED NOT NULL,
    config_version BIGINT UNSIGNED NOT NULL, n INT NOT NULL, owner_id BIGINT UNSIGNED NOT NULL,
    observed_at DATETIME(6) NOT NULL, ranges_json JSON NOT NULL, anomaly VARCHAR(20) NULL,
    PRIMARY KEY(batch_id,n)
  );
  INSERT INTO dfg_extra_reading
  SELECT b.id,s.id,b.cultivar_id,t.config_version,q.n,p.owner_id,
    CASE WHEN d.phase=5 AND q.n=11 THEN now_utc-INTERVAL 100 MINUTE
         ELSE now_utc-INTERVAL (d.sample_count-q.n) DAY-INTERVAL 20 MINUTE END,
    JSON_EXTRACT(t.effective_ranges,CONCAT('$.',s.stage_code)),
    CASE WHEN d.phase=4 AND q.n=10 THEN 'LIGHT_INTENSITY' WHEN d.phase=5 AND q.n=11 THEN 'SOIL_MOISTURE' END
  FROM dfg_extra_case d JOIN plot p ON p.plot_code=d.plot_code
  JOIN planting_batch b ON b.batch_code=CONCAT(d.plot_code,'-01')
  JOIN batch_stage s ON s.batch_id=b.id AND s.stage_code=ELT(d.phase,'SEEDLING','VEGETATIVE','BUD_DIFFERENTIATION','FLOWERING','FRUIT_SET','HARVEST')
  JOIN threshold_config t ON t.cultivar_id=b.cultivar_id AND t.config_version=(SELECT MAX(x.config_version) FROM threshold_config x WHERE x.cultivar_id=b.cultivar_id)
  JOIN dfg_extra_seq q ON q.n<=d.sample_count;

  -- 正常样本在各自区间内浮动，异常观测使用当前快照边界生成。
  INSERT INTO observation(batch_id,stage_id,cultivar_id,config_version,sample_no,observation_source,observed_at,
    air_temperature,air_humidity,soil_temperature,soil_moisture,light_intensity,soil_ph,threshold_snapshot,judgments,note,created_by,created_at)
  SELECT batch_id,stage_id,cultivar_id,config_version,n,'DEMO',observed_at,
    ROUND(JSON_EXTRACT(ranges_json,'$.AIR_TEMPERATURE.lower')*(1-f)+JSON_EXTRACT(ranges_json,'$.AIR_TEMPERATURE.upper')*f,2),
    ROUND(JSON_EXTRACT(ranges_json,'$.AIR_HUMIDITY.lower')*f+JSON_EXTRACT(ranges_json,'$.AIR_HUMIDITY.upper')*(1-f),2),
    ROUND(JSON_EXTRACT(ranges_json,'$.SOIL_TEMPERATURE.lower')*(1-f)+JSON_EXTRACT(ranges_json,'$.SOIL_TEMPERATURE.upper')*f,2),
    CASE WHEN anomaly='SOIL_MOISTURE' AND soil_max<100 THEN LEAST(100,soil_max+8)
         WHEN anomaly='SOIL_MOISTURE' THEN GREATEST(0,soil_min-8) ELSE ROUND(soil_min*f+soil_max*(1-f),2) END,
    CASE WHEN anomaly='LIGHT_INTENSITY' AND light_min>0 THEN GREATEST(0,light_min-2100)
         WHEN anomaly='LIGHT_INTENSITY' THEN light_max+2100 ELSE ROUND(light_min*(1-f)+light_max*f,2) END,
    ROUND((JSON_EXTRACT(ranges_json,'$.SOIL_PH.lower')+JSON_EXTRACT(ranges_json,'$.SOIL_PH.upper'))/2,2),
    ranges_json,JSON_OBJECT('AIR_TEMPERATURE','NORMAL','AIR_HUMIDITY','NORMAL','SOIL_TEMPERATURE','NORMAL',
      'SOIL_MOISTURE',IF(anomaly='SOIL_MOISTURE',IF(soil_max<100,'HIGH','LOW'),'NORMAL'),
      'LIGHT_INTENSITY',IF(anomaly='LIGHT_INTENSITY',IF(light_min>0,'LOW','HIGH'),'NORMAL'),'SOIL_PH','NORMAL'),
    IF(anomaly IS NULL,'演示定点观测','演示异常样本'),owner_id,observed_at
  FROM (
    SELECT r.*,0.4+MOD(n*7,11)*0.022 AS f,
      JSON_EXTRACT(ranges_json,'$.SOIL_MOISTURE.lower')+0 AS soil_min, JSON_EXTRACT(ranges_json,'$.SOIL_MOISTURE.upper')+0 AS soil_max,
      JSON_EXTRACT(ranges_json,'$.LIGHT_INTENSITY.lower')+0 AS light_min, JSON_EXTRACT(ranges_json,'$.LIGHT_INTENSITY.upper')+0 AS light_max
    FROM dfg_extra_reading r
  ) samples;
  IF ROW_COUNT()<>46 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Unexpected demo observation count';
  END IF;

  INSERT INTO alert(batch_id,stage_id,metric_code,alert_status,assignee_id,first_observation_id,latest_observation_id,triggered_at,updated_at)
  SELECT o.batch_id,o.stage_id,'LIGHT_INTENSITY','PENDING',tech_b,o.id,o.id,o.observed_at,o.observed_at
  FROM observation o JOIN planting_batch b ON b.id=o.batch_id WHERE b.batch_code='DEMO-D02-01' AND o.sample_no=10;
  SET pending_id=LAST_INSERT_ID();

  INSERT INTO alert(batch_id,stage_id,metric_code,alert_status,assignee_id,first_observation_id,latest_observation_id,
    triggered_at,treatment_sample_no,treatment_submitted_at,row_version,updated_at)
  SELECT o.batch_id,o.stage_id,'SOIL_MOISTURE','WAITING_RETEST',tech_b,o.id,r.id,o.observed_at,11,
    now_utc-INTERVAL 65 MINUTE,4,r.observed_at
  FROM observation o JOIN planting_batch b ON b.id=o.batch_id
  JOIN observation r ON r.batch_id=o.batch_id AND r.sample_no=12
  WHERE b.batch_code='DEMO-D03-01' AND o.sample_no=11;
  SET retest_id=LAST_INSERT_ID();

  INSERT INTO in_app_message(alert_id,recipient_id,delivery_no,message_type,title,content,created_at,read_at)
  VALUES (pending_id,tech_b,1,'ALERT_TRIGGERED','白心授粉棚光照异常','核对开花期的光照读数后开始处置。',now_utc-INTERVAL 20 MINUTE,NULL),
         (retest_id,tech_b,1,'ALERT_TRIGGERED','黄皮坐果田土壤湿度异常','复测已录入，可在预警详情核对结案。',now_utc-INTERVAL 100 MINUTE,now_utc-INTERVAL 94 MINUTE);

  INSERT INTO growth_record(batch_id,stage_id,alert_id,record_kind,activity_code,occurred_at,description,note,created_by,created_at)
  SELECT batch_id,stage_id,id,'SIMULATED_CONTROL','VENTILATE',now_utc-INTERVAL 75 MINUTE,
    '模拟通风，观察根区恢复','演示处置流程，不记录设备实际执行',tech_b,now_utc-INTERVAL 75 MINUTE
  FROM alert WHERE id=retest_id;
  SET simulated_id=LAST_INSERT_ID();
  INSERT INTO operation_log(actor_id,action_code,target_type,target_id,alert_id,result_id,detail,acted_at)
  SELECT NULL,'ALERT_TRIGGERED','ALERT',id,id,first_observation_id,JSON_OBJECT('metric',metric_code,'recipientId',assignee_id),triggered_at
  FROM alert WHERE id IN (pending_id,retest_id);
  INSERT INTO operation_log(actor_id,action_code,target_type,target_id,alert_id,result_id,detail,acted_at) VALUES
    (tech_b,'START_ALERT','ALERT',retest_id,retest_id,NULL,JSON_OBJECT('status','PROCESSING'),now_utc-INTERVAL 90 MINUTE),
    (tech_b,'SIMULATE_ACTION','ALERT',retest_id,retest_id,simulated_id,JSON_OBJECT('activityCode','VENTILATE'),now_utc-INTERVAL 75 MINUTE),
    (tech_b,'SUBMIT_TREATMENT','ALERT',retest_id,retest_id,simulated_id,JSON_OBJECT('measure','模拟通风','note','按最新阈值检查复测','baselineSampleNo',11),now_utc-INTERVAL 65 MINUTE);

  INSERT INTO growth_record(batch_id,stage_id,record_kind,activity_code,occurred_at,description,weight_kg,quality_grade,fruit_count,note,created_by,created_at)
  SELECT b.id,s.id,'HARVEST','HARVEST',now_utc-INTERVAL (q.n-1) DAY-INTERVAL 3 HOUR,
    '分批采收并称重',ROUND(19.40+MOD(q.n*13,23)+q.n*0.57,2),ELT(1+MOD(q.n,3),'A','B','A'),39+MOD(q.n*11,45),
    '演示分日采收统计',tech_a,now_utc-INTERVAL (q.n-1) DAY-INTERVAL 3 HOUR
  FROM planting_batch b JOIN batch_stage s ON s.batch_id=b.id AND s.stage_code='HARVEST'
  JOIN dfg_extra_seq q ON q.n<=9 WHERE b.batch_code='DEMO-D01-01';

  INSERT INTO growth_record(batch_id,stage_id,record_kind,activity_code,occurred_at,description,created_by,created_at)
  SELECT b.id,s.id,'FARM',IF(d.phase=4,'INSPECT','PRUNE'),now_utc-INTERVAL 3 DAY,
    IF(d.phase=4,'逐行查看花蕾和遮光情况，核对授粉时段','整理支架一侧的过密枝条，核查挂果位置'),
    p.owner_id,now_utc-INTERVAL 3 DAY
  FROM dfg_extra_case d JOIN plot p ON p.plot_code=d.plot_code
  JOIN planting_batch b ON b.batch_code=CONCAT(d.plot_code,'-01')
  JOIN batch_stage s ON s.batch_id=b.id AND s.stage_code=ELT(d.phase,'SEEDLING','VEGETATIVE','BUD_DIFFERENTIATION','FLOWERING','FRUIT_SET','HARVEST')
  WHERE d.phase IN (4,5,6);

  INSERT INTO growth_favorite(user_id,batch_id,note,updated_at)
  SELECT viewer_id,id,IF(batch_code='DEMO-D01-01','观察采收阶段的变化','下次回来查看开花后的进展'),now_utc
  FROM planting_batch WHERE batch_code IN ('DEMO-D01-01','DEMO-D02-01');

  INSERT INTO operation_log(action_code,target_type,target_id,detail)
  VALUES ('DEMO_SEED_EXTRA_V1','SYSTEM',0,JSON_OBJECT('purpose','专用演示地块与照片','observations',46,'harvests',9));
  DROP TEMPORARY TABLE dfg_extra_reading,dfg_extra_seq,dfg_extra_case;
  COMMIT;
END$$
DELIMITER ;
CALL dfg_seed_demo_extra_v1();
DROP PROCEDURE dfg_seed_demo_extra_v1;
