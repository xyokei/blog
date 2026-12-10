# Implementation Plan: Life_Record_Site

## Overview

本计划把 `design.md` 转换为一系列可由编码代理逐个执行的任务,实现语言固定为设计中已选定的技术栈:后端 Java 21 + Spring Boot 3(MyBatis-Plus、Flyway、Caffeine、springdoc)、CLI 使用 Java 21 + picocli、前端 Vue 3 + TypeScript + Vite。实施顺序遵循 design 第 13.5 节:

骨架 → 核心库(纯函数)→ 数据库与可见性 → 认证 → 发布 API → 读取 API → OpenAPI/ArchUnit → Publish_CLI → 前端 → Gateway 与本地 compose → CI/CD 与部署脚本 → 备份恢复脚本 → Runbook、hook 与文档。

工作区根目录为 `d:\02_dev programs\JetBrains\IdeaPrograms\blog`(全新 monorepo,顶层目录 `backend/`、`frontend/`、`cli/`、`deploy/`、`.github/`)。下文路径均相对该根目录;Java 包根为 `app.liferecord`。

约定:

- 依赖在骨架任务(1.2-1.5)中一次性声明(JUnit 5、jqwik、AssertJ、ArchUnit、Testcontainers MySQL、MockWebServer、Vitest、fast-check、msw 等),后续任务不再修改 `pom.xml` / `package.json`,避免并行任务冲突。
- 所有配置键(`site.*`、`jwt.*`、`media.*`、`cache.*`、`ratelimit.*`)在任务 5.1 中一次性定义,后续任务只读取不新增;前端界面文案键在任务 13.3 中一次性定义。
- 属性测试均为 **可选子任务**(复选框后带 `*`),每条属性一个子任务,至少 100 次迭代,标签格式 `Feature: life-record-site, Property N: <名称>`;Java 使用 jqwik,前端纯函数使用 fast-check。
- ArchUnit 规则(A1-A8)与冒烟检查(S1-S12)是 CI 守卫,**不标记为可选**。
- 数据库相关测试使用 Testcontainers MySQL 8,时间相关断言使用可注入的固定 `Clock`。

## Tasks

- [ ] 1. 仓库骨架与构建基础
  - [x] 1.1 创建根 Maven 聚合与顶层文件
    - 创建 `pom.xml`(packaging `pom`,modules:`backend/core`、`backend/app`、`cli`;统一 Java 21、依赖版本管理、surefire/failsafe、`maven-enforcer`)
    - 创建顶层目录占位:`backend/`、`frontend/`、`cli/`、`deploy/`、`.github/workflows/`、`.kiro/steering/`、`.kiro/hooks/`;根目录除这些目录外只允许 `pom.xml`、`README.md`、`.gitignore`、`.editorconfig`
    - 创建 `.gitignore`(`target/`、`node_modules/`、`deploy/state/`、`deploy/.env`、`*.env` 但保留 `.env.example`)、`.editorconfig`、仅含一行标题的 `README.md` 占位
    - _Requirements: 26.1, 26.3, 31.1_

  - [x] 1.2 创建 `backend/core` 模块骨架
    - `backend/core/pom.xml`:纯 Java 库,**不依赖** Spring、MyBatis-Plus、servlet;测试依赖 JUnit 5、jqwik、AssertJ;运行时仅允许 Jackson、SnakeYAML(供 Frontmatter 解析)
    - 创建包 `app.liferecord.core` 及 `package-info.java`,放置一个可通过的冒烟测试
    - _Requirements: 24.1, 24.2, 31.1_

  - [x] 1.3 创建 `backend/app` 模块骨架
    - `backend/app/pom.xml`:Spring Boot 3、Web、Validation、Security(仅 crypto + 最小 filter chain)、MyBatis-Plus、Flyway(含 mysql 模块)、MySQL 驱动、Caffeine、springdoc-openapi、logstash-logback-encoder、argon2 依赖;测试依赖 Spring Boot Test、Testcontainers(MySQL)、jqwik、ArchUnit、Mockito;依赖 `backend/core`;最终产物 `target/app.jar`
    - 创建 `app.liferecord.Application` 与各功能包占位 `package-info.java`:`auth`、`content.visibility`、`content.query`、`content.write`、`tag`、`search`、`feed`、`preview`、`media`、`usercli`、`health`、`common`
    - 创建 `src/main/resources/application.yml` 骨架(`spring.flyway.clean-disabled=true`、`validate-on-migrate=true`、`connectionTimeZone=UTC`),不含任何默认密码或默认密钥
    - _Requirements: 24.1, 24.2, 24.3, 27.14, 31.1_

  - [x] 1.4 创建 `cli` 模块骨架(Publish_CLI)
    - `cli/pom.xml`:依赖 `backend/core`、picocli、metadata-extractor、阿里云 OSS SDK(仅用于上传与列举)、Jackson;测试依赖 JUnit 5、jqwik、MockWebServer;**不依赖** `backend/app`
    - 创建主类 `app.liferecord.cli.Lr`(picocli 根命令,暂无子命令)与一个可通过的冒烟测试
    - _Requirements: 24.1, 26.1, 31.1_

  - [x] 1.5 创建 `frontend` 骨架
    - `frontend/package.json`、`vite.config.ts`、`tsconfig.json`、`tailwind.config.ts`、`postcss.config.js`、`eslint.config.js`、`index.html`、`src/main.ts`、`src/App.vue`
    - 依赖:vue、vue-router、pinia、vue-i18n、markdown-it、dompurify、highlight.js、openapi-fetch;开发依赖:typescript、vue-tsc、vite、tailwindcss、vitest、`@vue/test-utils`、jsdom、fast-check、msw、eslint、openapi-typescript
    - 目录:`src/{api,stores,composables,components,views,router,i18n,styles}`;脚本:`dev`、`build`(`vue-tsc` + `vite build`)、`lint`、`test`(`vitest --run`)、`gen:api`
    - 不得引入重型 UI 组件库;不创建 admin、chat、notification、settings、upload 模块
    - _Requirements: 1.4, 21.1, 21.2, 21.4, 31.1_

  - [ ] 1.6 建立 CI `test` job 初版
    - 创建 `.github/workflows/ci.yml`:触发 `push` 到 `main` 与 `pull_request`;`permissions: contents read`;`test` job 运行 `mvn -B verify`(Java 21)与前端 `npm ci && npm run lint && npm run test && npm run build`
    - 第三方 Action 以提交 SHA 固定(占位 `<pinned-sha>` 注释说明由 Owner 在首次合并前替换)
    - _Requirements: 26.9, 31.1_

- [ ] 2. 核心库(一):标识、时间、可见性、游标(`backend/core`)
  - [x] 2.1 实现 `Slug` 与 `TagKey` 校验
    - `app.liferecord.core.Slug`:正则 `^[a-z0-9]+(-[a-z0-9]+)*$`,最大长度可配置(默认 100);`TagKey` 复用同一规则;校验失败返回带字段名的错误对象而非抛出未检查异常
    - _Requirements: 5.2, 5.4, 8.2_

  - [ ]* 2.2 Property 1: Slug 与 Tag_Key 校验
    - 测试文件 `backend/core/src/test/java/app/liferecord/core/SlugPropertyTest.java`(jqwik,≥100 次迭代);生成器含空串、大写、连续连字符、首尾连字符、超长、合法串
    - **Property 1: Slug 与 Tag_Key 校验**
    - _Validates: Requirements 5.2, 5.4, 8.2_

  - [x] 2.3 实现 `DatePrecision` 与 `OccurredAt`
    - 精度仅 `day|month|year`,默认 `day`;解析 `YYYY-MM-DD`/`YYYY-MM`/`YYYY` 并规范化为 UTC 零点;拒绝格式不匹配、不存在的日期(如 `2023-02-30`)、非法精度;提供按精度输出字符串的方法与"时间段开区间上界"方法(供 `from` 参数使用)
    - _Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.6, 18.5_

  - [ ]* 2.4 Property 3: Occurred_At 规范化
    - 测试文件 `OccurredAtPropertyTest.java`(`backend/core`);断言规范化结果与幂等性
    - **Property 3: Occurred_At 规范化**
    - _Validates: Requirements 6.1, 6.2, 6.3, 6.4_

  - [ ]* 2.5 Property 4: Occurred_At 拒绝非法输入
    - 在同一个 `OccurredAtPropertyTest.java` 中追加该属性(core 层断言解析被拒绝并给出字段名;"写入返回 400 且数据不变"部分由任务 7.9 的示例测试补充)
    - **Property 4: Occurred_At 拒绝非法输入**
    - _Validates: Requirements 6.5_

  - [x] 2.6 实现媒体标识纯函数
    - `Ulid`(可由给定 `Instant` 生成;校验 26 字符 Crockford 格式)、`UploadedAt`(截断到秒,UTC)、`MediaIdentity.generate(Instant)`(同一时刻生成 Media_ID 与 Uploaded_At)、一致性检查(ULID 毫秒时间戳截断到秒必须等于 `uploadedAt`,ND1)
    - `StorageKey.of(mediaId, uploadedAt, ext)` → `yyyy/MM/<ULID>.<小写ext>`,不含原始文件名;`StorageKey.parse` 逆向解析出 ULID;`MediaUrl.compose(domain, storageKey)` → `domain + "/" + key`
    - `AllowedExtensions`:默认 jpg、jpeg、png、webp、gif、mp4、mov、webm,可由配置覆盖
    - 不使用文件内容、文件名或哈希推导 Media_ID
    - _Requirements: 10.1, 10.2, 10.3, 10.4, 10.5, 10.6, 10.8, 10.9, 10.10, 10.16_

  - [ ]* 2.7 Property 6: ULID 与 Uploaded_At 一致性
    - 测试文件 `backend/core/src/test/java/app/liferecord/core/MediaIdentityPropertyTest.java`;含"相同内容两次生成得到不同 Media_ID"、非法 ULID/Uploaded_At 被拒绝("写入返回 400"由任务 7.9 补充)
    - **Property 6: ULID 与 Uploaded_At 一致性**
    - _Validates: Requirements 10.1, 10.2, 10.5, 10.10_

  - [ ]* 2.8 Property 7: Storage_Key 构造
    - 在 `MediaIdentityPropertyTest.java` 中追加;断言格式、无原始文件名、`parse` 往返得到同一 Media_ID
    - **Property 7: Storage_Key 构造**
    - _Validates: Requirements 10.3, 10.4, 10.6_

  - [ ]* 2.9 Property 8: 媒体 URL 组合与域名变更
    - 在 `MediaIdentityPropertyTest.java` 中追加;断言 URL = Media_Domain + "/" + Storage_Key,更换域名只改变域名部分
    - **Property 8: 媒体 URL 组合与域名变更**
    - _Validates: Requirements 10.8, 10.9, 11.1_

  - [x] 2.10 实现 `Visibility` 纯判定函数
    - `PrincipalKind`(VISITOR/MEMBER/OWNER)、`EntryStatus`、`Visibility.decide(kind, status, visibility)`:`draft` 仅 OWNER;`public` 全部可见;`members` 为 MEMBER/OWNER;`owner` 仅 OWNER;**未识别值按 `members` 处理**
    - `Visibility` 取值以字符串保存,新增 `owner` 不需要改表
    - _Requirements: 7.1, 7.2, 7.3, 7.4, 7.6, 7.11, 13.8_

  - [ ]* 2.11 Property 15: Visibility 真值表
    - 测试文件 `VisibilityPolicyPropertyTest.java`(`backend/core`);与参考真值表逐项对照,覆盖未识别值
    - **Property 15: Visibility 真值表**
    - _Validates: Requirements 7.5, 7.6, 7.7, 7.8, 7.9, 13.8_

  - [x] 2.12 实现 `Cursor`、`CursorCodec` 与 Timeline 查询参数
    - `CursorCodec`:`base64url(JSON {"v":1,"t":<epoch秒>,"s":"<slug>"})`;解码失败、版本不支持、字段缺失或类型错误 → 返回校验错误(供上层映射 400)
    - `TimelineQuery`:`from`(`YYYY`/`YYYY-MM`/`YYYY-MM-DD` → 开区间上界,复用 2.3)、`limit`(默认 20、最大 50、超过截断、非正整数 → 错误)、`cursor`;默认值可由配置注入
    - _Requirements: 18.3, 18.4, 18.5, 18.6, 18.7, 18.8, 20.11_

- [ ] 3. 核心库(二):载荷、Markdown、媒体写回、批量发布(`backend/core`)
  - [x] 3.1 实现 `EntryPayload`、`EntryValidator` 与规范化哈希
    - `EntryPayload`(PUT 请求体的不可变模型):slug、type、occurredAt、precision、status(缺省 `draft`)、visibility(缺省 `public`)、originalLanguage、translations(zh/ja/en 的 title/summary/body)、tags(key + 各语言 label)、media(含 bucket、ext、mime、type、width、height、bytes、originalName、uploadedAt、各语言 caption、role)、demo.url、cover
    - `EntryValidator`:校验 Slug/Tag_Key、Entry_Type(五种)、Visibility、语言码(`zh|ja|en`)、Original_Language 必须为 `zh` 且必须含 zh 版本、`demo` 必须有标题/描述/URL 且 URL 为绝对 `http(s)`、Occurred_At/精度、Media_ID/Uploaded_At/扩展名/bucket;错误列表使用 JSON 路径字段名
    - `EntryCanonicalizer`:字段固定顺序、集合排序、去除空白差异,输出 SHA-256 `content_hash`(不含时间戳)
    - _Requirements: 5.1, 5.3, 5.4, 5.5, 5.6, 5.7, 5.8, 5.9, 7.3, 8.2, 9.1, 9.2, 9.3, 9.4, 9.5, 9.12, 10.10, 13.3_

  - [x] 3.2 实现 `EntryDocument`、`FrontmatterParser` 与 `PrettyPrinter`
    - 按 design 3.5 的 Frontmatter 字段表(OQ-3 默认方案)解析:`type`、`occurredAt`、`precision`、`status`、`private`(→ Visibility `members`)、`title`、`summary`、`tags[{key,label}]`、`cover`、`demo{url,screenshot}`、`media[]`(含 `uploadedAt`、`caption`)
    - 正文中的 `media:<ULID>` 与 `entry:<slug>` 引用提取;本地路径引用(`![x](../../media-src/a.jpg)`)识别为"未上传引用"
    - `.ja.md`/`.en.md` 只承载翻译字段,出现与 zh 不一致的非语言字段时产生警告并忽略
    - 解析错误携带文件名、行号、字段名(Frontmatter 非法 YAML 或缺少必填字段);`PrettyPrinter` 输出规范化 Markdown(仅用于 round-trip 测试与可选 `lr fmt`,不参与写回)
    - _Requirements: 7.12, 15.2, 16.1, 16.2, 16.3, 16.8_

  - [ ]* 3.3 Property 10: Markdown round-trip
    - 测试文件 `backend/core/src/test/java/app/liferecord/core/MarkdownRoundTripPropertyTest.java`;生成器含多语言、媒体引用、含 YAML/Markdown 特殊字符的正文
    - **Property 10: Markdown round-trip**
    - _Validates: Requirements 16.1, 16.3, 16.4_

  - [x] 3.4 实现 `MediaRefRewriter`(最小文本编辑)
    - 把本地路径引用替换为 `media:<ULID>`,并在 Frontmatter 的 `media:` 区块追加条目(含 Media_ID、bucket、ext、mime、type、width、height、bytes、originalName、uploadedAt);除被替换的引用与追加的条目外,其余内容逐字节不变;已含 Media_ID 的引用不处理
    - _Requirements: 15.2, 15.4, 16.7_

  - [x] 3.5 实现 `BulkPublisher` 与 `PublishTransport`
    - `PublishTransport` 函数式接口(`put(EntryPayload)` → 结果/错误);`BulkPublisher.publishAll(files, transport)`:逐个处理,单个失败不中止,结束时汇总全部失败文件与原因,存在失败项时返回非零退出码;不读取本地媒体文件,不上传任何媒体
    - 该类供 CLI(`lr publish --all`)与后端重建等价测试(Property 31)共用
    - _Requirements: 14.2, 14.3, 14.5, 14.6_

  - [ ]* 3.6 为 core 补充单元测试(示例)
    - `EntryValidatorTest`(`2023-02-30`、`2024-02-29`、demo URL、缺少 zh 版本等固定样例)、`MediaRefRewriterTest`(黄金样例)、`FrontmatterParserTest`(错误信息含文件名/行号/字段名)、`CursorCodecTest`(固定样例)
    - _Requirements: 5.7, 6.5, 9.3, 15.2, 16.2, 18.4_

- [ ] 4. Checkpoint - 核心库
  - 确保所有测试通过(`mvn -B -pl backend/core,cli test`),如有疑问请询问用户。

- [ ] 5. 后端基础设施、数据库与可见性(`backend/app`)
  - [x] 5.1 实现 `SiteProperties` 与配置校验
    - `@Validated @ConfigurationProperties`:`site.base-url`、`site.https`(缺省 `false`)、`site.trusted-proxy-cidr`(默认 `172.28.0.0/24`)、`jwt.secret`(≥32 字节)、`jwt.ttl`(默认 2h)、`publish-token.sha256`(逗号分隔,支持轮换)、`media.public-domain`、`media.private-domain`、`media.allowed-extensions`、`media.signed-url-ttl`(固定 1h)、`oss.signer.*`、`ratelimit.login-per-minute`(默认 10)、`cache.max-size`(1000)、`cache.ttl`(5m)、`limits.put-body-bytes`(默认 2MB)、`timeline.default-limit/max-limit`(20/50)、`user.min-password-length`(12)
    - 必需变量缺失时启动失败,错误信息只列变量名,不含任何值;`toString()` 对敏感字段输出 `****`;不存在默认密码或默认密钥
    - 在 `application.yml` 中绑定上述键到环境变量名(`JWT_SECRET`、`PUBLISH_TOKEN_SHA256`、`SITE_BASE_URL`、`SITE_HTTPS`、`MEDIA_PUBLIC_DOMAIN`、`MEDIA_PRIVATE_DOMAIN`、`OSS_SIGNER_*`、`MYSQL_*`)
    - _Requirements: 3.6, 4.1, 10.16, 11.3, 18.7, 24.4, 24.7, 27.14_

  - [ ]* 5.2 Property 37: 环境变量校验
    - 测试文件 `backend/app/src/test/java/app/liferecord/common/EnvValidationPropertyTest.java`;用 `ApplicationContextRunner` 对必需变量缺失子集断言启动失败、错误信息只含变量名
    - **Property 37: 环境变量校验**
    - _Validates: Requirements 27.14_

  - [x] 5.3 编写 Flyway `V1__baseline.sql`、实体与 Mapper、测试基础设施
    - `backend/app/src/main/resources/db/migration/V1__baseline.sql`:严格按 design 4.1 创建 `users`、`entries`、`entry_translations`、`tags`、`tag_labels`、`entry_tags`、`media`、`entry_media`、`entry_media_captions`(`utf8mb4`;标识符列 `ascii_bin`;`visibility` 为 VARCHAR;`media` 无 `storage_key` 列;无邀请/评论表)
    - MyBatis-Plus 实体与 Mapper(仅使用 `#{}` 参数化)、`MybatisPlusConfig`
    - 测试基础设施:`MySqlTestBase`(Testcontainers 单例 MySQL 8,复用,`@BeforeTry`/`@BeforeEach` 清表)、`FixedClockConfig`(可注入固定 `Clock`)
    - _Requirements: 2.1, 2.2, 5.1, 5.2, 7.4, 10.5, 10.6, 10.8, 10.11, 31.3_

  - [ ]* 5.4 Flyway 迁移集成测试
    - `FlywayBaselineIT`:空库迁移成功;所有表与列存在;`media` 表没有 `storage_key` 列;`slug` 排序规则为 `ascii_bin`;无注册/邀请/评论相关表
    - _Requirements: 10.6, 31.3_

  - [x] 5.5 实现 `common` Web 基础:RFC 7807、统一 404、请求 id、真实 IP、日志
    - `ProblemFactory`/`GlobalExceptionHandler`:按 design 11.1 状态码映射表(400、401、403、404、405、409、413、429、503、500);`ProblemFactory.notFound()` 生成固定 404 体(`Content-Type: application/problem+json`、`Cache-Control: no-store`,不回显 slug)
    - `RequestIdFilter`(采用 `X-Request-Id`,格式 `[A-Za-z0-9-]{8,64}`,否则重新生成 ULID,写入 MDC 与响应头);`ClientIpFilter`(仅当 `remoteAddr` 属于可信 CIDR 才采用 `X-Real-IP`)
    - Logback JSON 单行日志配置(`logstash-logback-encoder`)与兜底 `MaskingConverter`(屏蔽 `lrs_…`、JWT、`Signature=`、`password=`);访问日志只记 `path` 不记查询串,不记 `Authorization`/`Cookie`
    - 未定义端点返回 404;不提供任何注册端点
    - _Requirements: 1.2, 1.3, 2.9, 3.5, 7.7, 13.11, 24.2_

  - [ ]* 5.6 `common` 切片测试
    - `GlobalExceptionHandlerTest`(design 11.1 表逐行一个示例)、`UnifiedNotFoundTest`(去除 `requestId` 后逐字节比较)、`ClientIpFilterTest`(可信/不可信对端、伪造 `X-Real-IP`)、`MaskingConverterTest`
    - _Requirements: 3.5, 7.7, 2.9_

  - [x] 5.7 实现 `/health`
    - `HealthController`:仅检查数据库连通(`SELECT 1`,2 秒超时,独立短超时连接);200 `{"status":"UP"}` / 503 `{"status":"DOWN"}`;响应体只有该字段,`Cache-Control: no-store`;不检查对象存储
    - _Requirements: 24.8, 24.9, 31.6_

  - [x] 5.8 实现 `Principal` 类型与 `VisibilityPolicy`
    - `auth.Principal`(sealed:`Visitor`、`Member`、`Owner`、`PublishClient`,仅类型定义)
    - `content.visibility`:`Scope`(VISITOR/MEMBER/OWNER)、`EntryFilter`(构造函数包私有,只有 `VisibilityPolicy` 实现可创建,并生成 SQL 谓词)、`VisibilityPolicy`(`canView`、`filterFor`、`visitorFilter()`),判定委托 core 的 `Visibility`;Visitor 谓词为白名单 `status='published' AND visibility='public'`,Member 为 `status='published' AND visibility <> 'owner'`,Owner 无限制
    - `PublishClient` 的读取与 Visitor 同等处理
    - _Requirements: 7.5, 7.6, 7.7, 7.8, 7.9, 7.10, 7.11, 13.8_

  - [x] 5.9 实现进程内缓存与失效接口
    - `common.cache.ScopedCache`(Caffeine,最多 1000 条、写后 5 分钟,均可配置);缓存键 = `scope` + 端点 + 规范化参数;含 Signed_URL 的响应不入缓存
    - `CacheInvalidator`:按"Entry、Timeline、Tag 计数"三类前缀整类失效,供写服务调用;`IndexHtmlProvider` 的独立 60 秒缓存留给任务 8.15
    - _Requirements: 7.13, 24.4, 24.5_

  - [x] 5.10 实现只读查询仓库(Keyset 分页、Tag、搜索)
    - `content.query.EntryQueryRepository`(`findBySlug`、`timeline`、`byTag`、`tagCounts`,每个方法第一个参数为 `EntryFilter`)与 `search.SearchRepository` 接口、默认 `LikeSearchRepository`(仅 `zh`,`% _ \` 转义)
    - 排序键 `(occurred_at DESC, slug DESC)`,展开形式的游标条件、`from` 开区间上界、取 `limit+1` 行判断下一页并用第 `limit` 行生成 `nextCursor`
    - Tag 计数只统计该 Principal 可见且已发布的 Entry,计数为 0 的 Tag 不返回(ND2);未知 Tag 返回空列表
    - _Requirements: 8.6, 8.7, 18.1, 18.2, 18.3, 18.5, 18.7, 18.9, 18.11, 20.9, 20.11_

  - [ ]* 5.11 查询与健康检查集成测试
    - `KeysetSqlIT`(相同 `occurred_at` 的分页、`ascii_bin` 排序)、`LikeEscapeIT`(`% _ \` 转义)、`HealthControllerTest`(DB 可连 200、不可连 503、响应体仅含 `status`)
    - _Requirements: 18.2, 20.9, 24.8, 24.9_

- [ ] 6. 认证、登录限速与 User_CLI(`backend/app`)
  - [ ] 6.1 实现 JWT、Publish_Token 与 `PrincipalResolver`
    - 基于 `jwt.secret` 的 HS256 JWT(含 `exp`,可注入 `Clock`);`PublishTokenVerifier`(前缀 `lrs_`,仅对比 `.env` 中 SHA-256 列表,常量时间比较,范围 `content:write`、`media:read`);`PrincipalResolver`/过滤器:读取端点遇到过期或无效 JWT 按 Visitor 处理,写入与登录相关端点缺失/无效令牌 → 401,有效但权限不足(Member 写入、Publish_Token 调用 `/api/auth/*`)→ 403
    - 配置 Argon2id `PasswordEncoder` Bean(参数按 4G 服务器调到单次约 100 ms)
    - 最小 `SecurityFilterChain`:无会话、无注册端点、未定义端点 404;不提供邀请、会员管理功能
    - _Requirements: 1.3, 2.8, 3.1, 3.6, 3.7, 3.8, 3.9, 3.10, 13.9, 13.10, 13.11_

  - [ ]* 6.2 认证规则集成测试
    - `AuthRulesTest`:过期/无效 JWT 读取按 Visitor、写入 401;Member 写入 403;Publish_Token 访问 `/api/auth/*` 403;Publish_Token 仅 `content:write`/`media:read`;未定义端点 404
    - _Requirements: 3.7, 3.8, 3.9, 13.9, 13.10, 13.11_

  - [ ] 6.3 实现登录端点与登录限速
    - `LoginRateLimiter`(按来源 IP 每分钟 10 次,可配置,可注入 `Clock`,使用 `ClientIpFilter` 解析的 IP)
    - `AuthController` `POST /api/auth/login`:先判 `site.https`(未声明 → 403),再判限速(超限 → 429 并带 `Retry-After`,凭据正确也拒绝),最后校验凭据;用户不存在时也执行一次假哈希;"用户不存在"与"密码错误"返回逐字节相同的 401;成功返回 `200 {token, expiresAt}`;不记录请求体
    - _Requirements: 3.1, 3.2, 3.3, 3.4, 3.5, 4.1, 4.2, 4.5, 2.9_

  - [ ]* 6.4 Property 35: 登录统一失败与限速
    - 测试文件 `backend/app/src/test/java/app/liferecord/auth/LoginPropertyTest.java`(jqwik + MockMvc + 固定 `Clock`)
    - **Property 35: 登录统一失败与限速**
    - _Validates: Requirements 3.2, 3.3, 3.4_

  - [ ] 6.5 实现 User_CLI(`usercli` profile)
    - `UserCliRunner`(`ApplicationRunner`,仅在 profile `usercli` 装配,`spring.main.web-application-type=none`):`create-user --username --role` 与 `change-password --username`;密码从 stdin 或交互提示读取,**不接受命令行参数传入密码**
    - 用户名已存在(创建)/不存在(改密)、角色不是 `owner|member`、密码短于最小长度 → `users` 表不变、非零退出码并输出原因;成功退出码 0;不打印明文或哈希;不提供密码找回邮件或重置流程
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 2.5, 2.6, 2.7, 2.8, 2.9, 2.10, 31.5_

  - [ ]* 6.6 Property 36: 密码策略与哈希
    - 测试文件 `backend/app/src/test/java/app/liferecord/usercli/UserCliPasswordPropertyTest.java`(jqwik + DB);捕获 stdout/stderr 与日志追加器,断言无明文与哈希
    - **Property 36: 密码策略与哈希**
    - _Validates: Requirements 2.5, 2.6, 2.8, 2.9_

- [ ] 7. 内容发布 API:`PUT/DELETE /api/entries/{slug}`(`backend/app`)
  - [ ] 7.1 实现写仓库与媒体写入
    - `content.write.EntryWriteRepository`(**唯一无过滤的写仓库**)与 `media` 包的 `MediaWriteRepository`:Entry/Translation 整体替换;Tag 与 Tag_Label upsert(创建不存在的 Tag,更新变化的 Label);`entry_media`、`entry_media_captions` 关联替换(请求中未包含的 Language_Version、Tag 关联、媒体关联被移除)
    - 媒体不可变字段:同一 `media_id` 的 `bucket`、`ext`、`uploaded_at` 与既有记录不同 → 抛出 `MediaImmutableConflictException`(映射 409);宽高、字节数、原始文件名、MIME 允许更新
    - `DELETE` 只删 `entry_*` 关联,**不删除 `media` 行,也不调用任何对象存储删除**
    - _Requirements: 8.3, 10.6, 10.14, 13.1, 13.4, 13.12, 13.13_

  - [ ] 7.2 实现 `EntryWriteService`
    - 在单个事务中:调用 core `EntryValidator`;HTTPS 未声明时 `members` 写入 → 400;公开 Entry 引用 `private` bucket 媒体 → 400 并指出 Media_ID;校验 ULID 时间戳与 `uploadedAt` 一致(ND1)、扩展名在允许列表内
    - 计算 `content_hash`:相同则 no-op(返回 200,不改 `updated_at`、不失效缓存);Published_At 状态机(`draft/无 → published` 写当前时间,保持 `published` 不变,`published → draft` 置 NULL);未指定状态按 `draft`;Occurred_At 早于 Created_At 照常接受
    - 校验失败或处理中异常整体回滚;成功(非 no-op)后调用 `CacheInvalidator`;`DELETE` 不存在的 Slug 抛出 404
    - _Requirements: 4.2, 4.3, 5.9, 5.10, 7.3, 12.3, 13.2, 13.3, 13.5, 13.6, 13.7, 13.8, 24.5_

  - [ ] 7.3 实现写入控制器与测试支撑
    - `EntryWriteController`:`PUT /api/entries/{slug}`(创建 201 / 替换或 no-op 200;路径 Slug 与请求体不一致 → 400;请求体上限默认 2 MB → 413)、`DELETE /api/entries/{slug}`(204,不存在 404);仅接受 Owner JWT 或 Publish_Token(`content:write`),其余 401/403;不提供 Tag 创建/重命名/删除端点,不提供批量导出端点
    - 测试支撑(后续属性测试共用):`EntryArbitraries`(jqwik 生成合法/非法 `EntryPayload`)、`ReferenceModel`(内存参考模型)、测试用 `FailingMapperDecorator`(事务中途抛错)
    - _Requirements: 1.5, 1.6, 13.1, 13.2, 13.9, 13.10, 13.11, 13.12_

  - [ ]* 7.4 Property 9: Payload 校验
    - 测试文件 `backend/app/src/test/java/app/liferecord/content/write/EntryPayloadValidationPropertyTest.java`(jqwik + DB);断言 400、错误含出错字段名、已有数据不变
    - **Property 9: Payload 校验**
    - _Validates: Requirements 5.5, 5.6, 5.7, 5.8, 7.3, 9.2, 9.3, 9.5_

  - [ ]* 7.5 Property 27: PUT/DELETE 模型测试
    - 测试文件 `EntryModelBasedTest.java`(jqwik 有状态测试,Action 序列对照 `ReferenceModel` + DB);断言 201/200/404、替换时移除未包含的关联、`media` 行与对象存储不被删除
    - **Property 27: PUT/DELETE 模型测试**
    - _Validates: Requirements 13.1, 13.2, 13.4, 13.12, 13.13_

  - [ ]* 7.6 Property 28: PUT 幂等
    - 测试文件 `EntryIdempotencePropertyTest.java`;连续提交 k 次与 1 次最终状态相同,Created_At/Published_At 不变
    - **Property 28: PUT 幂等**
    - _Validates: Requirements 13.3_

  - [ ]* 7.7 Property 29: Published_At 状态机
    - 测试文件 `PublishedAtStateMachineTest.java`(jqwik + DB + 固定 `Clock`)
    - **Property 29: Published_At 状态机**
    - _Validates: Requirements 5.9, 13.6, 13.7_

  - [ ]* 7.8 Property 30: PUT 原子性与 409
    - 测试文件 `PutAtomicityPropertyTest.java`;用 `FailingMapperDecorator` 注入故障断言整体不变;同一 `media_id` 的 `bucket`/`ext`/`uploaded_at` 变化 → 409 并整体回滚,宽高/字节数/原始文件名变化被接受
    - **Property 30: PUT 原子性与 409**
    - _Validates: Requirements 13.5, 10.6_

  - [ ]* 7.9 写入端点示例测试(补充 P1/P4/P6/P13 的后端部分)
    - `EntryPutValidationExamplesTest`:Slug 与路径不一致 → 400 且数据不变;非法 Occurred_At/精度 → 400;非法 Media_ID/Uploaded_At → 400;公开 Entry 引用私有媒体 → 400 并指出 Media_ID;`SITE_HTTPS` 未声明时 `members` 写入 → 400;请求体超 2 MB → 413
    - _Requirements: 4.2, 5.4, 6.5, 10.10, 12.3_

  - [ ]* 7.10 Property 31: 重建等价
    - 测试文件 `RebuildEquivalencePropertyTest.java`;先发布,清库,再用 core `BulkPublisher` 以进程内 `PublishTransport` 重发布;断言 Entry 字段、Language_Version、Tag 与 Tag_Label、Media_Reference 关联等价,Created_At 为重建时刻
    - **Property 31: 重建等价**
    - _Validates: Requirements 14.2, 14.3, 14.4_

- [ ] 8. 读取 API:媒体、Timeline、Tag、搜索、RSS/sitemap、预览(`backend/app`)
  - [ ] 8.1 实现 `media` 包:`MediaStorage`、URL 计算与签名端点
    - `MediaStorage` 接口只有 `publicUrl`、`signedUrl(key, ttl)`,**没有任何 delete/remove/put/list 方法**;`OssMediaStorage`(本地计算 V4 签名,不发网络请求)与测试用 `InMemoryMediaStorage`
    - `MediaUrlResolver`:完整 URL = 配置的 Media_Domain + "/" + Storage_Key;公开媒体返回 CDN URL;私有媒体仅对通过 `canView` 的已登录 Principal 签发有效期 1 小时的 Signed_URL;Media_Domain 变化无需改库
    - `MediaController`:`GET /api/media?cursor&limit`(Owner JWT 或 Publish_Token `media:read`,返回 `{mediaId,bucket,storageKey}`,`storageKey` 为计算值)、`GET /api/media/{mediaId}/url`(Visitor、不存在、无权限均返回相同 404;`Cache-Control: private, no-store`,不入缓存)
    - 原始文件名仅用于显示,输出前转义
    - _Requirements: 10.7, 10.8, 10.9, 10.11, 10.12, 10.13, 10.14, 11.1, 11.2, 11.3, 11.4, 11.5, 15.10_

  - [ ]* 8.2 Property 20: Signed_URL 签发与有效期
    - 测试文件 `backend/app/src/test/java/app/liferecord/media/SignedUrlPropertyTest.java`(jqwik,固定 `Clock`,假 `MediaStorage`);有效期恰为 1 小时,未通过判定的 Principal(含 Visitor)不签发
    - **Property 20: Signed_URL 签发与有效期**
    - _Validates: Requirements 11.2, 11.3, 11.4_

  - [ ] 8.3 实现 Timeline、列表与详情
    - `TimelineService`/`EntryService`/`TimelineController`/`EntryController`:`GET /api/timeline?lang&from&cursor&limit`、`GET /api/entries?lang&type&tag&cursor&limit`、`GET /api/entries/{slug}?lang`;非法 `lang`/cursor/from/limit → 400;语言版本缺失时回退原文并在响应中带 `lang` 与 `fallback:true`;响应中 Occurred_At 按精度输出并带 Date_Precision;详情含 Signed_URL 时 `Cache-Control: private, no-store`
    - 读取经 `ScopedCache`(键含 `scope`);Visitor 请求 `members`/`draft` 详情返回统一 404;Owner 可见 `draft`
    - _Requirements: 6.6, 7.5, 7.7, 7.8, 7.9, 7.13, 9.2, 9.6, 9.7, 13.8, 18.1, 18.2, 18.3, 18.4, 18.5, 18.6, 18.7, 18.8, 18.9, 18.10, 18.11_

  - [ ]* 8.4 Property 22: Timeline 完整性
    - 测试文件 `backend/app/src/test/java/app/liferecord/content/query/TimelinePagingPropertyTest.java`(jqwik + DB);生成器包含大量相同 `occurred_at` 的数据集
    - **Property 22: Timeline 完整性**
    - _Validates: Requirements 18.1, 18.2, 18.3, 18.9_

  - [ ]* 8.5 Property 23: 全序与稳定性
    - 在 `TimelinePagingPropertyTest.java` 中追加;断言 `(occurred_at DESC, slug DESC)` 全序,清库后用 core `BulkPublisher` 重发布顺序不变
    - **Property 23: 全序与稳定性**
    - _Validates: Requirements 14.4, 18.2, 18.9_

  - [ ]* 8.6 Property 24: Cursor 往返与非法拒绝
    - 测试文件 `backend/core/src/test/java/app/liferecord/core/CursorCodecPropertyTest.java`(往返)与 `backend/app/src/test/java/app/liferecord/content/query/TimelineParamValidationTest.java`(非法 Cursor、`from`、非正整数 `limit` → 400)
    - **Property 24: Cursor 往返与非法拒绝**
    - _Validates: Requirements 18.4, 18.6, 18.8_

  - [ ]* 8.7 Property 25: 起始日期上界
    - 测试文件 `backend/app/src/test/java/app/liferecord/content/query/TimelineFromLimitPropertyTest.java`(jqwik + DB);开区间上界与翻页完整性,`from` 重新请求丢弃旧 Cursor
    - **Property 25: 起始日期上界**
    - _Validates: Requirements 18.5, 19.7_

  - [ ]* 8.8 Property 26: limit 截断
    - 在 `TimelineFromLimitPropertyTest.java` 中追加;默认 20、超过 50 截断、非正整数 400;搜索端点共用同一规则
    - **Property 26: limit 截断**
    - _Validates: Requirements 18.7, 18.8, 20.11_

  - [ ]* 8.9 读取端点示例测试
    - `LanguageFallbackExamplesTest`(缺失语言回退原文并标注 `fallback:true`、非法 `lang` 400)、`ApiResponseFormatTest`(Occurred_At 字符串格式与 Date_Precision 一致:`YYYY`/`YYYY-MM`/`YYYY-MM-DD`)
    - _Requirements: 6.6, 9.2, 9.6, 9.7_

  - [ ] 8.10 实现 Tag 列表与搜索端点
    - `tag.TagController`/`TagService`:`GET /api/tags?lang`(只统计当前 Principal 可见且已发布的 Entry,计数为 0 不返回);`search.SearchController`:`GET /api/search?q&lang&cursor&limit`(关键词为空或仅空白 → 400;仅匹配 `zh`;与 Timeline 同序同游标与数量上限;不缓存)
    - 不提供任何 Tag 写入端点
    - _Requirements: 1.6, 7.8, 7.9, 8.1, 8.4, 8.6, 8.7, 20.1, 20.9, 20.10, 20.11_

  - [ ]* 8.11 Property 33: 搜索可见性
    - 测试文件 `backend/app/src/test/java/app/liferecord/search/SearchVisibilityPropertyTest.java`(jqwik + DB);仅 `zh` 匹配、空白关键词 400
    - **Property 33: 搜索可见性**
    - _Validates: Requirements 20.9, 20.10, 7.8, 7.9_

  - [ ]* 8.12 Property 16: 过滤查询
    - 测试文件 `backend/app/src/test/java/app/liferecord/content/query/VisibilityQueryPropertyTest.java`(jqwik + DB);Visitor 列表/Timeline/搜索/Tag 计数不含 `members`/`draft`,已登录 Principal 含其可见内容,不存在的 Tag 返回空
    - **Property 16: 过滤查询**
    - _Validates: Requirements 7.8, 7.9, 8.6, 8.7, 18.11_

  - [ ] 8.13 实现 RSS 与 sitemap
    - `feed.FeedController`:`GET /rss.xml?lang`(默认 `zh`,非法 400)、`GET /sitemap.xml`(每个 Entry 的各语言 URL 并带 `xhtml:link` alternates);**强制 `visitorFilter()`,忽略任何凭据**;绝对 URL 只取 `site.base-url`;单一缓存键
    - _Requirements: 7.10, 20.8, 23.9_

  - [ ]* 8.14 Property 17: RSS 与 sitemap 强制 Visitor
    - 在 `VisibilityQueryPropertyTest.java` 中追加;带/不带凭据、凭据有效或无效时内容完全相同,且仅含 `public` 且 `published`
    - **Property 17: RSS 与 sitemap 强制 Visitor**
    - _Validates: Requirements 7.10, 20.8, 23.9_

  - [ ] 8.15 实现分享预览注入
    - `preview.IndexHtmlProvider`(经内部网络 `http://172.28.0.30/index.html` 读取,60 秒缓存并保留最后一次成功副本,从未成功则 502)、`PreviewInjector`(替换 `<!--LR_HEAD-->`:`<title>`、description、`og:title|description|type|url|locale`、公开封面的 `og:image`;不注入正文;`& < > " '` 转义,控制字符与换行替换为空格,标题截 120、描述截 200;描述为空取正文前 160 字符)、`PreviewController` `GET /preview/{lang}/{slug}`
    - `members`、`draft`、不存在、非法 Slug 返回同一状态码 404、同一通用 `index.html`、同一组头,且不回显 Slug;只使用 `visitorFilter()`;不使用 Node SSR
    - _Requirements: 22.1, 22.2, 22.3, 22.4, 22.5_

  - [ ]* 8.16 Property 34: 预览转义与通用响应
    - 测试文件 `backend/app/src/test/java/app/liferecord/preview/PreviewInjectorPropertyTest.java`(jqwik;`IndexHtmlProvider` 用固定字符串替身)
    - **Property 34: 预览转义与通用响应**
    - _Validates: Requirements 22.1, 22.3, 22.4_

  - [ ]* 8.17 Property 21: 缓存隔离与失效
    - 测试文件 `backend/app/src/test/java/app/liferecord/common/cache/CacheIsolationPropertyTest.java`(jqwik 操作序列 + DB);Visitor 与登录缓存键隔离,成功的 PUT/DELETE 后读取立即反映新状态
    - **Property 21: 缓存隔离与失效**
    - _Validates: Requirements 7.13, 24.5_

  - [ ]* 8.18 Property 18: 不可见等同不存在
    - 测试文件 `backend/app/src/test/java/app/liferecord/content/NotFoundIndistinguishableTest.java`(jqwik + DB);去除 `requestId` 后 `members`/`draft` 详情、私有媒体 Signed_URL 请求与不存在的资源逐字节相同
    - **Property 18: 不可见等同不存在**
    - _Validates: Requirements 7.7, 11.4, 13.8_

  - [ ]* 8.19 Property 19: 私有媒体不泄露
    - 测试文件 `backend/app/src/test/java/app/liferecord/media/PrivateMediaLeakPropertyTest.java`(jqwik + DB);Visitor 可读的详情、列表、Timeline、搜索、RSS、sitemap、预览注入内容、缓存条目均不含私有媒体 URL 或 Storage_Key
    - **Property 19: 私有媒体不泄露**
    - _Validates: Requirements 11.2, 11.5, 22.3_

- [ ] 9. OpenAPI 契约与 ArchUnit 守卫(`backend/app`)
  - [ ] 9.1 配置 springdoc 并导出 `backend/openapi.json`
    - springdoc 在 `test`/`local` profile 启用 `/v3/api-docs`(生产不对外);实现 `OpenApiContractTest`:启动上下文,规范化(键排序、固定缩进)后与仓库内 `backend/openapi.json` 逐字节比较;提供导出命令(如 `mvn -pl backend/app -Popenapi-export verify`)并提交生成的 `backend/openapi.json`
    - 同一测试断言路径集合恰为 design 3.3 的 REST API 表(无注册端点、无 Tag 写入端点、无批量导出端点)
    - _Requirements: 1.3, 1.5, 1.6, 21.10, 24.6_

  - [ ] 9.2 ArchUnit 规则 A1、A2、A5
    - `backend/app/src/test/java/app/liferecord/arch/DataAccessArchTest.java`
    - A1:只有 `content.query`、`search`、`feed`、`preview`、`media`(读)与 `content.write`(写)包内的类可依赖读取 `entries` 的 Mapper,其余包(含各 Controller)不得直接依赖
    - A2:上述读取包中的查询类必须依赖 `VisibilityPolicy`(`visitorFilter()`/`canView()`)
    - A5:Controller 只依赖 Service,不依赖 Mapper;`common` 不依赖任何功能包;`EntryWriteRepository` 只被 `..content.write..` 引用
    - _Requirements: 7.5_

  - [ ] 9.3 ArchUnit 规则 A3、A4、A6、A7、A8
    - `backend/app/src/test/java/app/liferecord/arch/ModuleArchTest.java`(A3 在 `backend/core` 的 `CoreArchTest.java` 中)
    - A3:`backend/core` 不得依赖 `org.springframework..`、`com.baomidou..`、`javax/jakarta.servlet..`
    - A4:`MediaStorage` 接口及全部实现不得声明名称含 `delete`/`remove` 的公共方法,后端不得依赖云 SDK 的删除类
    - A6:功能包(`auth`、`content`、`media`、`search`、`feed`、`preview`、`health`、`usercli`)之间无循环依赖
    - A7:除 `usercli` 自身外没有类依赖 `usercli`,且 `usercli` 仅在 profile `usercli` 下装配
    - A8:`app` 不依赖 `cli` 模块
    - _Requirements: 1.3, 2.3, 10.14_

- [ ] 10. Checkpoint - 后端
  - 确保所有测试通过(`mvn -B verify`,含 Testcontainers MySQL、ArchUnit、jqwik),如有疑问请询问用户。
