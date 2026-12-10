-- 基线:全部数据表。字符集 utf8mb4;标识符列使用 ascii_bin 保证大小写与字节序确定。
-- visibility 使用 VARCHAR 而不是 ENUM,新增 'owner' 取值不需要改表。
-- media 表没有 storage_key 列:由 (uploaded_at, media_id, ext) 计算。
-- 没有邀请、评论相关的表。

CREATE TABLE users (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  password_hash VARCHAR(255) NOT NULL,
  role          VARCHAR(16)  NOT NULL,
  created_at    DATETIME(0)  NOT NULL,
  updated_at    DATETIME(0)  NOT NULL,
  UNIQUE KEY uk_users_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE entries (
  id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  slug              VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  entry_type        VARCHAR(16)  NOT NULL,
  occurred_at       DATETIME(0)  NOT NULL,
  date_precision    VARCHAR(8)   NOT NULL DEFAULT 'day',
  status            VARCHAR(16)  NOT NULL DEFAULT 'draft',
  visibility        VARCHAR(16)  NOT NULL DEFAULT 'public',
  original_language CHAR(2)      NOT NULL DEFAULT 'zh',
  demo_url          VARCHAR(2048) NULL,
  cover_media_id    CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NULL,
  content_hash      CHAR(64)     NOT NULL,
  created_at        DATETIME(0)  NOT NULL,
  published_at      DATETIME(0)  NULL,
  updated_at        DATETIME(0)  NOT NULL,
  UNIQUE KEY uk_entries_slug (slug),
  KEY idx_entries_timeline (status, visibility, occurred_at DESC, slug DESC),
  KEY idx_entries_type_timeline (entry_type, status, occurred_at DESC, slug DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE entry_translations (
  entry_id BIGINT UNSIGNED NOT NULL,
  lang     CHAR(2)       NOT NULL,
  title    VARCHAR(255)  NOT NULL,
  summary  VARCHAR(1000) NULL,
  body_md  MEDIUMTEXT    NOT NULL,
  PRIMARY KEY (entry_id, lang),
  CONSTRAINT fk_tr_entry FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE tags (
  tag_key    VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
  created_at DATETIME(0) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE tag_labels (
  tag_key VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  lang    CHAR(2)      NOT NULL,
  label   VARCHAR(100) NOT NULL,
  PRIMARY KEY (tag_key, lang),
  CONSTRAINT fk_tl_tag FOREIGN KEY (tag_key) REFERENCES tags(tag_key) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE entry_tags (
  entry_id BIGINT UNSIGNED NOT NULL,
  tag_key  VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PRIMARY KEY (entry_id, tag_key),
  KEY idx_entry_tags_tag (tag_key, entry_id),
  CONSTRAINT fk_et_entry FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE,
  CONSTRAINT fk_et_tag   FOREIGN KEY (tag_key)  REFERENCES tags(tag_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE media (
  media_id          CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
  bucket            VARCHAR(8)   NOT NULL,
  ext               VARCHAR(8)   NOT NULL,
  mime_type         VARCHAR(64)  NOT NULL,
  media_type        VARCHAR(8)   NOT NULL,
  width             INT UNSIGNED NULL,
  height            INT UNSIGNED NULL,
  bytes             BIGINT UNSIGNED NOT NULL,
  original_filename VARCHAR(255) NOT NULL,
  uploaded_at       DATETIME(0)  NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE entry_media (
  entry_id BIGINT UNSIGNED NOT NULL,
  media_id CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  position SMALLINT UNSIGNED NOT NULL,
  role     VARCHAR(12) NOT NULL DEFAULT 'item',
  PRIMARY KEY (entry_id, media_id),
  KEY idx_em_media (media_id),
  CONSTRAINT fk_em_entry FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE,
  CONSTRAINT fk_em_media FOREIGN KEY (media_id) REFERENCES media(media_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE entry_media_captions (
  entry_id BIGINT UNSIGNED NOT NULL,
  media_id CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  lang     CHAR(2)       NOT NULL,
  caption  VARCHAR(500)  NOT NULL,
  PRIMARY KEY (entry_id, media_id, lang),
  CONSTRAINT fk_emc FOREIGN KEY (entry_id, media_id) REFERENCES entry_media(entry_id, media_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
