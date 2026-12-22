USE dragon_fruit_growth;

CREATE TABLE IF NOT EXISTS growth_favorite (
  user_id BIGINT UNSIGNED NOT NULL,
  batch_id BIGINT UNSIGNED NOT NULL,
  note VARCHAR(300) NOT NULL DEFAULT '',
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  removed_at DATETIME(6) NULL,
  PRIMARY KEY (user_id, batch_id),
  KEY idx_favorite_batch (batch_id),
  CONSTRAINT fk_favorite_user FOREIGN KEY (user_id) REFERENCES app_user(id),
  CONSTRAINT fk_favorite_batch FOREIGN KEY (batch_id) REFERENCES planting_batch(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
