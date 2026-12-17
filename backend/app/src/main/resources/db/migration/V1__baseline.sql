-- 基线:全部数据表。字符集 utf8mb4;标识符列使用 ascii_bin 保证大小写与字节序确定。
-- visibility 使用 VARCHAR 而不是 ENUM,新增 'owner' 取值不需要改表。
-- media 表没有 storage_key 列:由 (uploaded_at, media_id, ext) 计算。
-- 没有邀请、评论相关的表。
-- 所有 DATETIME 均为 UTC。

CREATE TABLE users (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  username      VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '登录用户名,区分大小写,全局唯一',
  password_hash VARCHAR(255) NOT NULL COMMENT '密码的 Argon2id 哈希,不保存明文',
  role          VARCHAR(16)  NOT NULL COMMENT '角色:owner 站长 / member 受邀成员',
  created_at    DATETIME(0)  NOT NULL COMMENT '创建时间(UTC)',
  updated_at    DATETIME(0)  NOT NULL COMMENT '最后更新时间(UTC),修改密码时更新',
  PRIMARY KEY (id),
  UNIQUE KEY uk_users_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户。只有站长和站长手动创建的成员,没有注册功能';

CREATE TABLE entries (
  id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键。重建索引后会变,所以排序和游标不使用它',
  uid               CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '条目的固定标识(ULID),写在中文版 Markdown 的 Frontmatter 里,永远不变、不展示。发布时据此找到已有条目,所以改 slug 不会产生新条目',
  slug              VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '网址里的标识,小写字母、数字和连字符;对应 Markdown 文件名里的基础名,可以修改,全局唯一',
  entry_type        VARCHAR(16)  NOT NULL COMMENT '类型:article 长文 / note 短笔记 / gallery 相册 / milestone 里程碑 / demo 演示链接',
  occurred_at       DATETIME(0)  NOT NULL COMMENT '事件实际发生的时间(UTC),已按精度规范化为零点;时间线按它倒序排序',
  date_precision    VARCHAR(8)   NOT NULL DEFAULT 'day' COMMENT 'occurred_at 的精度:day / month / year,决定页面显示到年、月还是日',
  status            VARCHAR(16)  NOT NULL DEFAULT 'draft' COMMENT '发布状态:draft 草稿(仅站长可见)/ published 已发布',
  visibility        VARCHAR(16)  NOT NULL DEFAULT 'public' COMMENT '可见性:public 公开 / members 登录后可见 / owner 仅站长;未识别的取值按 members 处理。用 VARCHAR 以便新增取值不改表',
  original_language CHAR(2)      NOT NULL DEFAULT 'zh' COMMENT '原文语言,目前固定为 zh',
  demo_url          VARCHAR(2048) NULL COMMENT 'demo 类型的外链地址,必须是 http(s) 绝对地址;其他类型为空',
  cover_media_id    CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '封面媒体的 ID(ULID),必须同时出现在 entry_media 中;无封面为空',
  content_hash      CHAR(64)     NOT NULL COMMENT '规范化后请求内容的 SHA-256(不含时间戳);相同则重复发布不产生任何变更',
  created_at        DATETIME(0)  NOT NULL COMMENT '记录创建时间(UTC);重复发布不会改变',
  published_at      DATETIME(0)  NULL COMMENT '发布时间(UTC):草稿变为已发布时写入,保持已发布期间不变,改回草稿时清空',
  updated_at        DATETIME(0)  NOT NULL COMMENT '最后一次内容变更的时间(UTC)',
  PRIMARY KEY (id),
  UNIQUE KEY uk_entries_uid (uid),
  UNIQUE KEY uk_entries_slug (slug),
  KEY idx_entries_timeline (status, visibility, occurred_at DESC, slug DESC),
  KEY idx_entries_type_timeline (entry_type, status, occurred_at DESC, slug DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='内容条目。数据来源是 Markdown 文件,本表是可重建的索引';

CREATE TABLE entry_translations (
  entry_id BIGINT UNSIGNED NOT NULL COMMENT '所属条目,删除条目时级联删除',
  lang     CHAR(2)       NOT NULL COMMENT '语言:zh / ja / en',
  title    VARCHAR(255)  NOT NULL COMMENT '该语言的标题',
  summary  VARCHAR(1000) NULL COMMENT '该语言的摘要,用作列表描述和分享预览',
  body_md  MEDIUMTEXT    NOT NULL COMMENT '该语言的 Markdown 正文',
  PRIMARY KEY (entry_id, lang),
  CONSTRAINT fk_tr_entry FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='条目的各语言版本。同一条目每种语言一行,必须包含 zh';

CREATE TABLE tags (
  tag_key    VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Tag 的稳定标识,小写字母、数字和连字符;重命名显示名不影响链接',
  created_at DATETIME(0) NOT NULL COMMENT '创建时间(UTC);发布条目时自动创建不存在的 Tag',
  PRIMARY KEY (tag_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='标签。只存稳定标识,显示名在 tag_labels';

CREATE TABLE tag_labels (
  tag_key VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '所属标签,删除标签时级联删除',
  lang    CHAR(2)      NOT NULL COMMENT '语言:zh / ja / en',
  label   VARCHAR(100) NOT NULL COMMENT '该语言的显示名;缺失时前端回退原文语言,再回退 tag_key',
  PRIMARY KEY (tag_key, lang),
  CONSTRAINT fk_tl_tag FOREIGN KEY (tag_key) REFERENCES tags(tag_key) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='标签的各语言显示名';

CREATE TABLE entry_tags (
  entry_id BIGINT UNSIGNED NOT NULL COMMENT '条目,删除条目时级联删除',
  tag_key  VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '标签',
  PRIMARY KEY (entry_id, tag_key),
  KEY idx_entry_tags_tag (tag_key, entry_id),
  CONSTRAINT fk_et_entry FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE,
  CONSTRAINT fk_et_tag   FOREIGN KEY (tag_key)  REFERENCES tags(tag_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='条目与标签的多对多关联';

CREATE TABLE media (
  media_id          CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '媒体 ID(ULID),上传时随机生成,不由文件内容或文件名推导;同时是对象存储 key 的一部分',
  bucket            VARCHAR(8)   NOT NULL COMMENT '所在存储桶:public 公开 / private 私有。与 ext、uploaded_at 一起决定存储 key,不可变',
  ext               VARCHAR(8)   NOT NULL COMMENT '小写扩展名,不含点;不可变',
  mime_type         VARCHAR(64)  NOT NULL COMMENT 'MIME 类型,如 image/jpeg',
  media_type        VARCHAR(8)   NOT NULL COMMENT '媒体类型:image 图片 / video 视频',
  width             INT UNSIGNED NULL COMMENT '宽度(像素),未知为空',
  height            INT UNSIGNED NULL COMMENT '高度(像素),未知为空',
  bytes             BIGINT UNSIGNED NOT NULL COMMENT '文件大小(字节)',
  original_filename VARCHAR(255) NOT NULL COMMENT '上传时的原始文件名,仅用于显示,输出到 HTML 前必须转义',
  uploaded_at       DATETIME(0)  NOT NULL COMMENT '上传时间(UTC,精确到秒),与 media_id 内嵌的时间戳互为冗余;不可变',
  PRIMARY KEY (media_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='媒体记录。不保存文件内容、域名或完整 URL;存储 key 由 uploaded_at、media_id、ext 计算。删除条目不会删除本表记录';

CREATE TABLE entry_media (
  entry_id BIGINT UNSIGNED NOT NULL COMMENT '条目,删除条目时级联删除',
  media_id CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '媒体',
  position SMALLINT UNSIGNED NOT NULL COMMENT '在条目中的展示顺序,从 0 开始',
  role     VARCHAR(12) NOT NULL DEFAULT 'item' COMMENT '用途:item 普通媒体 / cover 封面 / screenshot demo 截图',
  PRIMARY KEY (entry_id, media_id),
  KEY idx_em_media (media_id),
  CONSTRAINT fk_em_entry FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE,
  CONSTRAINT fk_em_media FOREIGN KEY (media_id) REFERENCES media(media_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='条目与媒体的多对多关联';

CREATE TABLE entry_media_captions (
  entry_id BIGINT UNSIGNED NOT NULL COMMENT '条目',
  media_id CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '媒体',
  lang     CHAR(2)       NOT NULL COMMENT '语言:zh / ja / en',
  caption  VARCHAR(500)  NOT NULL COMMENT '该语言的图片说明',
  PRIMARY KEY (entry_id, media_id, lang),
  CONSTRAINT fk_emc FOREIGN KEY (entry_id, media_id) REFERENCES entry_media(entry_id, media_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='媒体在某个条目中的多语言说明,随关联一起删除';
