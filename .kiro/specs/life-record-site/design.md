# Design Document

> 状态:**初稿(待评审)**。本文基于 `requirements.md`(31 条需求、OQ-3/5/6/8/9 开放问题)。标注 **[默认]** 的条目是设计阶段选定的默认方案,Owner 可随时推翻;标注 **[未核实]** 的条目是对服务器现状的推测,实施前必须用只读命令核实(见 2.3)。
>
> 文档结构:第 1 节 Overview → 第 2 节 Architecture → 第 3 节 Components and Interfaces → 第 4 节 Data Models → 5 媒体设计 → 6 分享预览与爬虫 → 7 部署与 CI/CD → 8 AI 助手边界 → 9 安全威胁表 → 第 10 节 Correctness Properties → 第 11 节 Error Handling(Error Handling and Observability) → 第 12 节 Testing Strategy → 13 开放项与推荐默认值。

---

## Overview

> 本文第 1 节

Life_Record_Site 是单一 Owner 的个人"人生记录"站点,以 Timeline 为主视图,内容基本单位是 Entry。设计目标按优先级排序:

1. **十年以上可维护**:一人、一台 4C4G 服务器、尽量少的活动部件(无 Redis、无微服务、无 SSR、无编辑器)。
2. **Markdown 是唯一事实来源**:数据库(除 `users`)可以丢弃并通过批量 `publish` 重建;因此 Media_ID、Storage_Key 所需的全部元数据都写在 Markdown 中。
3. **访问控制只有一个出口**:所有"谁能看什么"的判定集中在 `Visibility_Policy`,并用类型系统和 ArchUnit 规则使"忘记过滤"在编译期/CI 期失败。
4. **服务器不碰源码、不碰原始媒体**:镜像由 CI 构建,媒体由 CLI 直传云存储,浏览器直连云存储/CDN。

### 1.1 关键设计决策摘要

| # | 决策 | 理由 | 状态 |
|---|------|------|------|
| D1 | 宿主机现有 Nginx 继续持有 80/443、TLS、证书续期、HTTP→HTTPS 301;容器内 Nginx_Gateway 仅发布到 `127.0.0.1:8080` | 不动已工作的 TLS;避免证书/端口迁移风险 | [默认][未核实] |
| D2 | 后端为 Spring Boot 单体,按功能包划分,`core` 纯函数模块与 CLI 共享 | 解析/打印/校验只写一份,可做属性测试 | [默认] |
| D3 | Entry 排序键 `(occurred_at DESC, slug DESC)`,`slug` 使用 `ascii_bin` | 重建后顺序不变;不依赖自增 id | [默认] |
| D4 | `media` 表不存 `storage_key`,由 `(uploaded_at, media_id, ext)` 计算 | 避免第二份 ID 与对象 key 不一致(Req 10.6) | [默认] |
| D5 | `entries.content_hash` 使重复 PUT 成为真正的 no-op | Req 13.3 幂等,且不触发缓存失效 | [默认] |
| D6 | 搜索用 `LIKE`(仅 zh),隔着 `SearchRepository` 接口;`FULLTEXT ngram` 为升级路径 | 数据量小;关闭 OQ-9 的实现部分 | [默认] |
| D7 | JWT HS256 + `Authorization` 头 + localStorage;Publish_Token 为不透明令牌,服务器只存 SHA-256 | 无会话状态;令牌泄露面小 | [默认] |
| D8 | 媒体默认提供者阿里云 OSS,封装在无 delete 方法的 `MediaStorage` 接口之后 | Req 10.14;OQ-6 仍开放 | [默认] |
| D9 | 内容发布 CLI 为 Java 21,与后端共享 `core` 模块 | 同一份 parser/printer,round-trip 属性可测 | [默认] |
| D10 | 前端用 `openapi-typescript` + `openapi-fetch`,类型来自提交进仓库的 `backend/openapi.json`,CI 检查漂移 | 契约漂移在 CI 失败 | [默认] |
| D11 | 部署用 `dorny/paths-filter`,Deploy_Script 以 state file 记录当前 tag | 满足 Req 26/27.3,回滚可重复 | [默认] |
| D12 | Flyway 只前进(forward-only),采用 expand/contract | 回滚镜像时数据库仍兼容 | [默认] |

### 1.2 研究结论(影响设计的要点)

- **Nginx 限速状态码**:`limit_req_status`/`limit_conn_status` 可将默认 503 改为 429(满足 Req 23.7)。`limit_req` 在某层出现任意一条时,不再继承外层的 `limit_req`,因此限速指令放在每个业务 `location` 里,`/robots.txt` 的 `location` 不写限速指令即可豁免(见 6.2)。
- **真实 IP**:`ngx_http_realip_module` 只信任 `set_real_ip_from` 列出的上游;宿主机 Nginx 将 `X-Forwarded-For` 覆盖为 `$remote_addr`(不追加),容器内 Gateway 再信任 compose 子网,链路上不存在客户端可伪造的 XFF 段。
- **Docker 发布端口**:`127.0.0.1:8080:80` 使端口不暴露到公网接口;但 Docker 默认通过 iptables 发布端口时会绕过 `ufw`,因此必须绑定到 `127.0.0.1` 而不是依赖 ufw(见 9 节威胁表)。
- **GitHub Actions 路径过滤**:原生 `on.push.paths` 是工作流级别的,不能让一个工作流内部按目录选择性构建,因此使用 `dorny/paths-filter` 在 `changes` job 输出每个目录的布尔值。
- **Problem Details**:RFC 7807(后继 RFC 9457)定义的 `application/problem+json`,Spring Boot 3 通过 `ProblemDetail` 原生支持。
- **Google-Extended** 只是 robots.txt 令牌(Req 23.5),不会出现在 UA 中,因此只在 robots.txt 里声明。

---

## Architecture

> 本文第 2 节

### 2.1 运行时拓扑

```mermaid
flowchart LR
  U["Browser / Crawler"] -->|"443 TLS"| HN["Host Nginx (existing, unverified)"]
  HN -->|"127.0.0.1:8080<br/>X-Forwarded-For = remote_addr"| GW["Nginx_Gateway container"]
  subgraph compose["docker compose network lr_net 172.28.0.0/24"]
    GW -->|"/api /rss.xml /sitemap.xml /health"| BE["Backend_API<br/>Spring Boot 3, Java 21"]
    GW -->|"/lang/posts/slug rewritten to /preview"| BE
    GW -->|"all other paths"| FE["Frontend_App<br/>static files in nginx:alpine"]
    BE -->|"GET index.html, 60s cache"| FE
    BE --> DB[("MySQL 8")]
  end
  U -. "media, direct" .-> OSS[("Object storage + CDN<br/>public / private bucket")]
  CLI["Publish_CLI (Owner laptop)"] -->|"PUT /api/entries/slug<br/>Publish_Token"| HN
  CLI -->|"upload and list<br/>no Delete permission"| OSS
  BE -. "sign URL only, never uploads" .-> OSS
```

要点:

- 公网只到达宿主机 Nginx;compose 内部只有 Gateway 发布端口,且仅绑定 `127.0.0.1`。
- Backend_API 不对宿主机发布任何端口;MySQL 也不发布(Req 25.5)。
- Frontend_App 容器只提供静态文件,没有业务逻辑;Backend 通过内部网络读取它的 `index.html` 做预览注入。
- 媒体流量(含视频)完全不经过服务器,3Mbps 带宽只承载 HTML/JSON/JS。

### 2.2 发布流程(Publish flow)

```mermaid
sequenceDiagram
  autonumber
  actor O as Owner
  participant CLI as Publish_CLI
  participant OSS as Media_Storage
  participant API as Backend_API
  participant DB as MySQL

  O->>CLI: lr media upload entries/2024/trip.zh.md
  CLI->>CLI: 找出本地路径引用, 生成 ULID + Uploaded_At
  CLI->>CLI: 公开图片剥离 EXIF, 复检, 失败则中止该文件
  CLI->>OSS: PUT yyyy/MM/ULID.ext (无 Delete 权限)
  OSS-->>CLI: 200
  CLI->>CLI: 最小文本编辑写回 media[] 与 media:ULID
  O->>CLI: lr publish entries/2024/trip.zh.md
  CLI->>CLI: 解析 zh/ja/en 文件, 校验内部链接 entry:slug
  CLI->>API: PUT /api/entries/trip (Bearer Publish_Token)
  API->>API: 鉴权 -> 校验 payload (Slug, 精度, 可见性, 媒体)
  API->>DB: BEGIN; SELECT .. FOR UPDATE; 比较 content_hash
  alt hash 相同
    API-->>CLI: 200 (no-op, 不失效缓存)
  else 新建
    API->>DB: INSERT entries/translations/tags/media/entry_media; COMMIT
    API->>API: 失效 Entry/Timeline/Tag 缓存
    API-->>CLI: 201
  else 替换
    API->>DB: 整体替换子表; COMMIT
    API->>API: 失效缓存
    API-->>CLI: 200
  end
  Note over API,DB: 任何错误 -> ROLLBACK, 该 Slug 数据保持不变
```

### 2.3 环境事实与 Gateway 共存

**已知事实**(Req 引言):服务器与域名已备案,HTTPS 已配置;**[未核实]** HTTPS 很可能由宿主机 Nginx 终止。

**默认方案 A(宿主机 Nginx 保留 80/443)**:

| 层 | 职责 |
|----|------|
| 宿主机 Nginx | 80/443、TLS 证书与续期、HTTP→HTTPS 301(Req 4.4)、`proxy_set_header X-Forwarded-For $remote_addr`(覆盖而非追加)、`X-Forwarded-Proto $scheme`、`client_max_body_size 5m`,反向代理到 `127.0.0.1:8080` |
| Nginx_Gateway(容器,`nginx:alpine`,配置从 `deploy/nginx` 挂载) | `real_ip`、`limit_req`/`limit_conn`(429)、AI UA 403、静态 `robots.txt`、路径路由、`/{lang}/posts/{slug}` 重写到预览端点、后端不可用时回退 SPA `index.html` |
| Backend_API | 仅信任 Gateway 子网内来源的 `X-Real-IP`(见 3.2 `ClientIpFilter`) |

宿主机 Nginx 反代片段(**[默认]**,仅示意,实施时按真实配置合并):

```nginx
server {
    listen 443 ssl;
    server_name example.com;               # 以真实域名为准
    # ssl_certificate ... 保持现状不动
    client_max_body_size 5m;

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host              $host;
        proxy_set_header X-Forwarded-For   $remote_addr;   # 覆盖, 不追加
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
server { listen 80; server_name example.com; return 301 https://$host$request_uri; }
```

compose 固定子网:`lr_net = 172.28.0.0/24`。从宿主机 `127.0.0.1:8080` 进入的连接,在 Gateway 看到的来源是该网桥地址(落在子网内),所以 Gateway 的 `set_real_ip_from 172.28.0.0/24; real_ip_header X-Forwarded-For;` 只会信任"从宿主机或同网络容器来的"XFF。上线前用冒烟测试验证:从外网带伪造 `X-Forwarded-For` 访问,限速与日志中的 IP 仍是真实 IP。

**备选方案 B(Gateway 接管 80/443)**:Gateway 挂载 `/etc/letsencrypt`(只读)并监听 80/443,宿主机 Nginx 停用;证书续期仍由宿主机 certbot 负责,续期后 `docker compose exec gateway nginx -s reload`。代价:要迁移现有 TLS 配置并有短暂中断,且真实 IP 直接来自 TCP 连接,不需要 `real_ip`。仅在核实后发现宿主机 Nginx 还承载其他站点之外的复杂配置时才不选 A(反之亦然)。

**Req 25.5 的解读**:"仅向公网发布 Nginx_Gateway 的 80/443 端口"在方案 A 下解读为"只有 Gateway 可从 compose 栈外部访问,且只经由宿主机 Nginx 到达",Gateway 自己只绑定 `127.0.0.1:8080`;MySQL 与 Backend 无任何 `ports:`。

**实施前必须运行的只读核查**(Owner 或 AI_Assistant 经确认后执行,不修改任何东西):

| 命令 | 要回答的问题 |
|------|-------------|
| `ss -ltnp` | 谁占用 80/443/8080/3306?是 nginx 还是别的进程? |
| `nginx -T` | 现有 server 块、证书路径、已有 `proxy_pass`/限速/`real_ip` 配置;`client_max_body_size` |
| `certbot certificates` 与 `systemctl list-timers \| grep certbot` | 证书归属、续期定时器是否存在、到期日 |
| `docker ps -a` 与 `docker network ls` | 现有容器、是否已有占用 172.28.0.0/24 的网络 |
| `ufw status verbose` 与腾讯云安全组规则 | 22/80/443 开放情况;确认 3306/8080 未对公网开放 |
| `free -m`、`df -h` | 内存与磁盘余量,验证 7.5 的内存预算 |
| 域名解析/响应头检查(`dig`、`curl -I`) | 前面是否有 CDN/WAF(有则真实 IP 需改用 CDN 传递的头,方案需调整) |

### 2.4 CI/CD 流程

```mermaid
flowchart TD
  P["push to main"] --> C["job changes<br/>dorny/paths-filter"]
  C -->|"backend or root pom"| BB["build backend image<br/>tags: SHA + latest"]
  C -->|"frontend"| BF["build frontend image<br/>tags: SHA + latest"]
  C -->|"deploy"| D0["deploy needed"]
  C -->|"only cli or docs"| X["no build, no deploy"]
  BB --> PUSH["push to ghcr.io"]
  BF --> PUSH
  PUSH --> D["job deploy"]
  D0 --> D
  BB -.->|"fail"| F["workflow failed<br/>server untouched"]
  BF -.->|"fail"| F
  D --> S1["rsync deploy/ over SSH<br/>pinned known_hosts"]
  S1 --> S2["docker login ghcr.io<br/>ephemeral GITHUB_TOKEN"]
  S2 --> S3["deploy.sh: read state file<br/>pull + up -d"]
  S3 --> H{"health: /health and /<br/>via Gateway within 60s"}
  H -->|"ok"| OK["prune old images<br/>keep current + previous<br/>update state file"]
  H -->|"timeout"| RB["rollback to previous tags<br/>re-check health, exit non-zero"]
  S3 --> LO["docker logout"]
```

### 2.5 单一代码仓库(Code_Repo)布局

顶层必须包含 `backend/ frontend/ cli/ deploy/ .github/`(Req 26.1)。除此之外只允许根 `pom.xml`、`README.md`、`.gitignore`、`.editorconfig`。**[默认]**

```
life-record-site/                 # Code_Repo
├─ pom.xml                        # Maven 聚合: modules backend/core, backend/app, cli
├─ backend/
│  ├─ core/                       # 纯 Java 库: Slug, OccurredAt, StorageKey, Cursor, Markdown parser/printer, EntryPayload, 校验器
│  ├─ app/                        # Spring Boot 应用 (含 User_CLI runner)
│  ├─ openapi.json                # 提交进仓库, CI 校验与生成结果一致
│  └─ Dockerfile
├─ frontend/
│  ├─ src/ (api, stores, composables, components, views, router, i18n, styles)
│  ├─ nginx.conf  Dockerfile  package.json  vite.config.ts  tailwind.config.ts
├─ cli/                           # Publish_CLI (picocli), 依赖 backend/core
│  ├─ src/  lr.ps1  lr.sh
├─ deploy/
│  ├─ docker-compose.local.yml    docker-compose.prod.yml
│  ├─ nginx/ (gateway.conf, ai-bots.conf, snippets/, robots.txt)
│  ├─ scripts/ (deploy.sh, rollback.sh, backup.sh, restore.sh, logs.sh, healthcheck.sh)
│  ├─ host-nginx/ (示例片段, 不自动安装)
│  ├─ .env.example
│  └─ state/ (服务器上生成, gitignored): current-tags.env, previous-tags.env
├─ .github/workflows/ (ci.yml)
└─ .kiro/ (steering/runbook.md, hooks/)
```

路径过滤映射(**[默认]**):`backend` = `backend/**`、`pom.xml`;`frontend` = `frontend/**`;`deploy` = `deploy/**`;`cli`/文档不触发任何构建与部署(Req 26.8)。注意 `backend/core` 属于 backend 过滤范围,CLI 改动不触发镜像构建,但 CI 的"测试 job"(不构建镜像、不部署)仍会在所有变更上运行。

### 2.6 Content_Repo 布局(独立私有仓库)

```
content/                          # Content_Repo, 本机 Git, 手动 push 到 Content_Repo_Remote
├─ entries/
│  └─ 2024/
│     ├─ trip-to-kyoto.zh.md      # 原文, 含全部非语言字段
│     ├─ trip-to-kyoto.ja.md      # 仅语言相关字段 + 正文
│     └─ trip-to-kyoto.en.md
├─ media-src/                     # 本地原件, .gitignore 忽略, 不入库
├─ .gitignore                     # *.jpg *.jpeg *.png *.webp *.gif *.mp4 *.mov *.webm media-src/
└─ README.md
```

`entries/<year>/` 的年份目录只是组织约定,不参与 Slug 与排序;Slug 全局唯一(Req 5.2)。文件名 `<slug>.<lang>.md` 中语言后缀只能是 `zh|ja|en`,基础名必须匹配 Slug 格式,否则跳过并报告(Req 16.5、16.6)。

---

## Components and Interfaces

> 本文第 3 节

### 3.1 后端模块(`backend/app`,包根 `app.liferecord`)

| 包 | 职责 | 对外接口 |
|----|------|----------|
| `auth` | 登录、JWT 签发/校验、Publish_Token 校验、`Principal` 解析、登录限速 | `AuthController`、`PrincipalResolver`、`LoginRateLimiter` |
| `content.visibility` | **唯一** 访问判定:`VisibilityPolicy`、`EntryFilter`、`Scope` | `canView`、`filterFor` |
| `content.query` | 只读查询(Timeline、列表、详情、Tag 过滤);所有方法的第一个参数是 `EntryFilter` | `EntryQueryRepository`、`TimelineService`、`EntryService` |
| `content.write` | PUT/DELETE,无过滤的写仓库,受 ArchUnit 约束 | `EntryWriteService`、`EntryWriteRepository` |
| `tag` | Tag 列表与计数(按 Principal) | `TagController` |
| `search` | 搜索(`SearchRepository` 接口,默认 `LikeSearchRepository`) | `SearchController` |
| `feed` | RSS、sitemap(强制 Visitor) | `FeedController` |
| `preview` | 向 `index.html` 注入标题/描述/OG | `PreviewController`、`IndexHtmlProvider`、`PreviewInjector` |
| `media` | Media_Reference 持久化、URL 计算、Signed_URL、`MediaStorage` 接口 | `MediaController`、`MediaUrlResolver`、`MediaStorage` |
| `usercli` | User_CLI(`ApplicationRunner`,仅在 profile `usercli`) | `UserCliRunner` |
| `health` | `/health` | `HealthController` |
| `common` | RFC 7807 异常映射、配置属性、`ClientIpFilter`、缓存 | `GlobalExceptionHandler`、`SiteProperties` |

`backend/core`(纯 Java,无 Spring 依赖,CLI 与后端共享):`Slug`、`OccurredAt`/`DatePrecision`、`Visibility`(纯判定函数)、`Ulid`、`StorageKey`、`Cursor`/`CursorCodec`、`EntryPayload`(PUT 请求体)、`EntryValidator`、`FrontmatterParser`、`EntryDocument`、`PrettyPrinter`、`MediaRefRewriter`(最小文本编辑)。

### 3.2 关键接口(Java 草图)

```java
// content.visibility -- 唯一判定入口
public interface VisibilityPolicy {
    boolean canView(Principal p, EntryAccessView e);       // 详情/预览/媒体签发
    EntryFilter filterFor(Principal p);                    // 列表/Timeline/搜索/Tag 计数
    EntryFilter visitorFilter();                           // RSS 与 sitemap 固定使用
}

// 构造函数包私有: 只有 VisibilityPolicy 实现能创建, 其余代码无法绕过
public final class EntryFilter {
    EntryFilter(Set<String> deniedVisibilities, boolean visitorOnlyPublic, boolean includeDrafts) {...}
    public Scope scope();    // VISITOR | MEMBER | OWNER, 同时用作缓存键前缀 (Req 7.13)
}

// content.query -- 每个方法都必须带 EntryFilter
public interface EntryQueryRepository {
    Optional<EntryRow> findBySlug(EntryFilter f, String slug);
    List<EntryRow> timeline(EntryFilter f, TimelineQuery q);       // q.limit() + 1 行
    List<EntryRow> byTag(EntryFilter f, String tagKey, TimelineQuery q);
    List<TagCount> tagCounts(EntryFilter f);
}
public interface SearchRepository {                                  // 可替换为 FULLTEXT
    List<EntryRow> search(EntryFilter f, String keywordZh, TimelineQuery q);
}

// media -- 刻意没有 delete / 任何写对象的方法
public interface MediaStorage {
    URI publicUrl(StorageKey key);
    URI signedUrl(StorageKey key, Duration ttl);       // 仅私有 bucket, 仅签名不访问网络
}

// auth
public sealed interface Principal permits Visitor, Member, Owner, PublishClient {}
```

**`ClientIpFilter`**:仅当 `request.getRemoteAddr()` 属于配置的可信 CIDR(默认 `172.28.0.0/24`)时才采用 `X-Real-IP`,否则忽略该头,使用 TCP 对端地址。登录限速、日志、审计都使用这个解析结果(Req 3.5)。

**绝对 URL**:RSS、sitemap、OG 的绝对地址全部取自配置 `site.base-url`,不使用 `Host` 或 `X-Forwarded-*`,避免 Host 头注入。

### 3.3 REST API 表

约定:语言参数 `lang` ∈ `zh|ja|en`,非法值 → 400;响应错误体为 RFC 7807 `application/problem+json`;不存在/不可见统一返回**同一个** 404 体(不回显 slug);未定义端点 404(已有路径方法不符时为 405,属可接受差异)。

| 方法 与 路径 | 认证 | 成功 | 错误状态码 | 说明 |
|-------------|------|------|-----------|------|
| `GET /health` | 无 | 200 | 503 | 仅检查 DB 连通;响应体只含 `{"status":"UP"}`,无版本/连接串(Req 24.8-9) |
| `POST /api/auth/login` | 无 | 200 `{token, expiresAt}` | 400、401(用户不存在/密码错误响应完全一致)、403(HTTPS 未声明)、429 | 先判 HTTPS 开关,再判限速,再校验凭据;凭据正确也不绕过 429 |
| `GET /api/timeline?lang&from&cursor&limit` | 可选 JWT | 200 `{items, nextCursor}` | 400(cursor/from/limit/lang 非法) | `from` 为 `YYYY`/`YYYY-MM`/`YYYY-MM-DD` |
| `GET /api/entries?lang&type&tag&cursor&limit` | 可选 JWT | 200 `{items, nextCursor}` | 400 | 列表与 Tag 筛选共用;未知 tag 返回空列表(Req 8.7) |
| `GET /api/entries/{slug}?lang` | 可选 JWT | 200 | 400(lang)、404 | 请求语言缺失时回退原文并带 `lang`/`fallback:true`;私有媒体 URL 为签名链接,响应 `Cache-Control: private, no-store` |
| `PUT /api/entries/{slug}` | Owner JWT 或 Publish_Token(`content:write`) | 201 创建 / 200 替换或 no-op | 400、401、403、409(媒体不可变字段冲突)、413 | 单事务;校验失败整体回滚 |
| `DELETE /api/entries/{slug}` | Owner JWT 或 Publish_Token(`content:write`) | 204 | 401、403、404 | 不删除任何对象存储文件 |
| `GET /api/tags?lang` | 可选 JWT | 200 `[ {key,label,count} ]` | 400 | 仅统计该 Principal 可见且已发布的条目;计数为 0 的 Tag 不返回 |
| `GET /api/search?q&lang&cursor&limit` | 可选 JWT | 200 `{items, nextCursor}` | 400(q 为空/空白、cursor、limit) | 仅匹配 `zh`;与 Timeline 同序同游标 |
| `GET /api/media?cursor&limit` | Owner JWT 或 Publish_Token(`media:read`) | 200 `[ {mediaId,bucket,storageKey} ]` | 401、403 | 供 `media verify` 使用;`storageKey` 是计算值 |
| `GET /api/media/{mediaId}/url` | 可选 JWT | 200 `{url, expiresAt}` | 404 | 公开媒体返回 CDN URL;私有媒体仅向可访问的已登录 Principal 签发,Visitor 与不存在一致返回 404(Req 11.4);`Cache-Control: private, no-store` |
| `GET /rss.xml?lang` | 忽略凭据(强制 Visitor) | 200 `application/rss+xml` | 400 | 默认 `lang=zh` |
| `GET /sitemap.xml` | 忽略凭据(强制 Visitor) | 200 | — | 每个 Entry 的各语言 URL 并带 `xhtml:link` alternates |
| `GET /preview/{lang}/{slug}` | 无(仅 Gateway 内部使用;不对外路由) | 200 HTML | 404(统一通用页) | 见 6.1 |
| `GET /api-docs`(springdoc) | 本地/CI 启用;**生产在 Gateway 屏蔽** | 200 | — | 契约文件 `backend/openapi.json` 提交入库 |

登录、写入端点要求 `Authorization: Bearer <JWT 或 Publish_Token>`:令牌缺失/无效 → 401;有效但角色/范围不足(Member 写入、Publish_Token 调用 `/api/auth/*`)→ 403(Req 13.11、3.9)。读取端点带过期/无效 JWT 时按 Visitor 处理(Req 3.7)。Publish_Token 前缀为 `lrs_`,服务器 `.env` 中只保存其 SHA-256(逗号分隔,支持轮换),常量时间比较。

### 3.4 Visibility_Policy 调用点表

所有"能否看到某内容"的路径必须经过下表之一,CI 的 ArchUnit 规则保证 `content.query`、`search`、`feed`、`preview`、`media` 之外没有代码读取 `entries` 表。

| 调用点 | 入口 | 使用的判定 | Principal | 缓存键范围 |
|--------|------|------------|-----------|-----------|
| Timeline | `TimelineService` | `filterFor(p)` | 请求者 | `scope` |
| 列表 / Tag 筛选 | `EntryService.list` | `filterFor(p)` | 请求者 | `scope` |
| 详情 | `EntryService.detail` | `canView(p, e)`(DB 查询已带 `EntryFilter`) | 请求者 | `scope` |
| 搜索 | `SearchRepository` | `filterFor(p)` | 请求者 | 不缓存 |
| Tag 计数 | `TagService` | `filterFor(p)` | 请求者 | `scope` |
| RSS | `FeedController` | `visitorFilter()` | **固定 Visitor** | 单一键 |
| sitemap | `FeedController` | `visitorFilter()` | **固定 Visitor** | 单一键 |
| 分享预览 | `PreviewController` | `visitorFilter()`(预览只给公开已发布内容) | **固定 Visitor** | 单一键 |
| 私有媒体签发 | `MediaController` | `canView(p, 引用该媒体的任一 Entry)` 且 bucket=private 且 Principal 已登录 | 请求者 | 不缓存(`no-store`) |
| 公开媒体 URL | `MediaUrlResolver` | 随所属 Entry 的响应一同判定 | 请求者 | 随 Entry |

`Visibility`(core 纯函数)的判定规则(Req 7、13.8):

```
decide(kind, status, visibility):
  if status == draft            -> kind == OWNER
  switch visibility:
    "public"                    -> true                       (Visitor/Member/Owner)
    "members"                   -> kind in {MEMBER, OWNER}
    "owner"                     -> kind == OWNER              (保留, 无需改表)
    other (未识别)              -> 按 "members" 处理 (Req 7.6)
```

SQL 侧对应:Visitor 过滤为白名单 `visibility='public' AND status='published'`;Member 为 `status='published' AND visibility <> 'owner'`(未识别值落入 members 语义,允许 Member 查看);Owner 无状态限制。`PublishClient` 与 Visitor 同等处理读取(它不读取内容)。

**编译期与 CI 约束**:

1. `EntryFilter` 构造函数包私有,只有 `VisibilityPolicy` 能创建;`EntryQueryRepository`、`SearchRepository` 的每个方法都要求它。
2. 唯一无过滤的 `EntryWriteRepository` 通过 ArchUnit 规则限制只能被 `..content.write..` 包引用。
3. ArchUnit 另有规则:`MediaStorage` 无名为 `delete*`/`remove*` 的方法;Controller 不直接依赖 Mapper。
4. 缓存键由 `scope` 前缀构成,Visitor 与登录响应相互隔离(Req 7.13)。

### 3.5 Publish_CLI 与 User_CLI

**Publish_CLI**(`cli/`,Java 21,picocli;共享 `backend/core`;`lr.ps1`/`lr.sh` 封装 `java -jar`):

| 命令 | 行为 | 退出码 |
|------|------|--------|
| `lr media upload <file.md>` | 上传无 Media_ID 的本地引用;公开图片先剥离 EXIF 并复检;写回 Markdown;已有 Media_ID 的引用跳过(Req 15.1-15.5) | 全部成功 0;任一失败非 0 并列出文件与原因 |
| `lr publish <file.md>` / `lr publish --all` | 解析、校验(内部链接、未上传引用、公开引用私有媒体)、调用 PUT;缺少语言文件只警告;`--all` 逐个处理并汇总失败;检测到未推送的 Content_Repo 提交时输出提示且不改变退出码 | 任一失败非 0 |
| `lr media verify` | 只读:列 bucket 对象与 `GET /api/media` 比对,报告"有对象无记录""有记录无对象" | 有差异也返回 0(只报告);出错非 0 |
| `lr check` | 扫描 `git ls-files` 中的图片/视频路径,发现 ≥1 个则非 0(Req 17.2) | 发现即非 0 |

**目标选择**:默认 `--target local`(本地 compose,Req 15.15);生产必须显式 `--prod`,并要求环境变量 `LR_PUBLISH_TOKEN_PROD`。变量清单:`LR_API_BASE_LOCAL`、`LR_API_BASE_PROD`、`LR_PUBLISH_TOKEN_LOCAL/PROD`、`OSS_ENDPOINT`、`OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET`、`OSS_BUCKET_PUBLIC`、`OSS_BUCKET_PRIVATE`。OSS 凭据对应的 RAM 子账号只授予 `PutObject`/`ListBucket`,**不授予** `DeleteObject`;这些变量只来自本地环境,不进入 Content_Repo(Req 15.13)。

**Frontmatter 字段表(提案,OQ-3,Owner 可调整)**:

```yaml
---
type: article                 # article|note|gallery|milestone|demo
occurredAt: "2009-07"         # 与 precision 对应: YYYY | YYYY-MM | YYYY-MM-DD
precision: month              # day(默认)|month|year
status: published             # draft|published; 缺省 draft (Req 5.9)
private: false                # true -> Visibility = members (便捷写法)
title: 夏天的海边
summary: 一句话摘要            # 用作 description / OG
tags:
  - { key: travel, label: 旅行 }
cover: 01J9Z3K4M5N6P7Q8R9S0T1V2W3     # 必须出现在 media[] 中
demo:                         # 仅 type=demo
  url: https://demo.example.com/app
  screenshot: 01J9Z3K4M5N6P7Q8R9S0T1V2W4
media:                        # media upload 写回, 含 Rebuild 所需全部元数据
  - id: 01J9Z3K4M5N6P7Q8R9S0T1V2W3
    bucket: public            # public|private
    ext: jpg
    mime: image/jpeg
    type: image               # image|video
    width: 4000
    height: 3000
    bytes: 3145728
    originalName: IMG_0001.jpg
    uploadedAt: "2024-05-01T08:30:15Z"
    caption: 海边日落
---
正文 ![日落](media:01J9Z3K4M5N6P7Q8R9S0T1V2W3),另见 [京都之行](entry:trip-to-kyoto)。
```

规则:`.zh.md`(Original_Language)承载全部非语言字段;`.ja.md`/`.en.md` 只承载 `title`、`summary`、`tags[].label`、`media[].{id,caption}` 与正文,出现与 zh 不一致的非语言字段时输出警告并忽略。正文中的媒体引用写 `media:<ULID>`,内部链接写 `entry:<slug>`。上传前的本地引用写作普通路径 `![x](../../media-src/a.jpg)`;`media upload` 通过 `MediaRefRewriter` 做**最小文本编辑**(替换该引用并在 `media:` 区块追加条目),不重新整体打印文件,以保证除媒体引用之外的内容逐字节不变(Req 16.7)。`PrettyPrinter` 仅用于测试 round-trip 与 `lr fmt`(可选工具),不参与写回。

**User_CLI**:Spring Boot `ApplicationRunner`,仅在 profile `usercli` 激活,设置 `spring.main.web-application-type=none`,与后端同一个 jar,经 `docker compose run --rm -T -e SPRING_PROFILES_ACTIVE=usercli backend create-user --username <u> --role owner`(密码从 stdin 或交互提示读取,不接受命令行参数)执行;`change-password --username <u>` 同理。校验失败(用户名已存在/不存在、角色非法、密码短于 12 位)不改动 `users` 并以非 0 退出,不打印明文密码或哈希(Req 2.5-2.9)。哈希使用 Argon2id(Spring Security `Argon2PasswordEncoder`,参数按 4G 服务器调到单次约 100 ms)。

### 3.6 前端结构(`frontend/`)

```
src/
├─ api/            # openapi-fetch 客户端 + 生成的 schema.d.ts (唯一允许发 HTTP 的目录)
├─ stores/         # Pinia: auth (token, role), theme, locale
├─ composables/    # useTimeline, useInfiniteScroll, useEntry, useSearch, useMarkdown
├─ components/     # 纯展示组件: EntryCard*, TimelineNode, Lightbox, TagChip, DateJump...
├─ views/          # TimelineView, EntryView, TagView, SearchView, LoginView, NotFoundView
├─ router/         # /:lang(zh|ja|en)/ ..., 根路径按存储偏好/navigator.language 重定向
├─ i18n/           # vue-i18n: zh.json ja.json en.json
└─ styles/tokens.css   # CSS 变量 Design_Tokens (亮/暗)
```

- **路由**:`/:lang(zh|ja|en)/`(Timeline)、`/:lang/posts/:slug`、`/:lang/tags/:key`、`/:lang/search`、`/:lang/login`、兜底 `NotFoundView`;`lang` 非法即"未找到"页(Req 9.10)。
- **契约**:`openapi-typescript backend/openapi.json -o src/api/schema.d.ts`;CI 重新生成并 `git diff --exit-code`,漂移则失败。`backend/openapi.json` 由后端 CI 步骤导出并校验同样不漂移。
- **渲染**:`markdown-it`(`html: false`)→ `DOMPurify` → `highlight.js`(按需注册语言);自定义规则把 `media:<ULID>` 解析为 `entry.media[]` 中的 URL,`entry:<slug>` 解析为 `/{lang}/posts/<slug>`。
- **分层守卫**:ESLint `no-restricted-imports` 禁止 `components/**` 引入 `@/api/**` 与 `@/stores/**`,并禁止其中使用 `fetch`/`axios`(Req 21.4)。
- **主题**:`tokens.css` 定义 `--color-*`、`--space-*`、`--font-*`,`:root` 与 `[data-theme=dark]` 两套;Tailwind 的 theme 只引用这些变量;首次访问按 `prefers-color-scheme` 初始化(Req 21.6-21.7)。
- **Timeline**:`IntersectionObserver` 监听列表末尾哨兵;加载失败保留已加载项并显示重试(重试只重发失败批次);`nextCursor` 为空时显示结束提示;日期跳转以 `from` 重新请求并丢弃旧游标(Req 19)。具体视觉与跳转控件形式见 OQ-5 的默认建议(13 节)。
- **Token 存储**:JWT 存 `localStorage`;风险是 XSS 窃取,缓解手段为 `html:false` + DOMPurify + 严格 CSP(`script-src 'self'`),并将 JWT 有效期限制为 2 小时。

---

## Data Models

> 本文第 4 节

### 4.1 MySQL 8 表结构(**[默认]**)

字符集 `utf8mb4`;连接时区固定 UTC(`connectionTimeZone=UTC`),所有 `DATETIME(0)` 按 UTC 解释。Slug、Tag_Key、Media_ID 等标识符列使用 `ascii_bin` 排序规则,保证大小写与字节序确定(重建后顺序不变)。

```sql
-- V1__baseline.sql

CREATE TABLE users (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  password_hash VARCHAR(255) NOT NULL,
  role          VARCHAR(16)  NOT NULL,                       -- 'owner' | 'member'
  created_at    DATETIME(0)  NOT NULL,
  updated_at    DATETIME(0)  NOT NULL,
  UNIQUE KEY uk_users_username (username)
) ENGINE=InnoDB;

CREATE TABLE entries (
  id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  slug             VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  entry_type       VARCHAR(16)  NOT NULL,                    -- article|note|gallery|milestone|demo
  occurred_at      DATETIME(0)  NOT NULL,                    -- 已按精度规范化为 UTC 零点
  date_precision   VARCHAR(8)   NOT NULL DEFAULT 'day',      -- day|month|year
  status           VARCHAR(16)  NOT NULL DEFAULT 'draft',    -- draft|published
  visibility       VARCHAR(16)  NOT NULL DEFAULT 'public',   -- VARCHAR: 新增 'owner' 不改表; 未识别值按 members 处理
  original_language CHAR(2)     NOT NULL DEFAULT 'zh',
  demo_url         VARCHAR(2048) NULL,
  cover_media_id   CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NULL,
  content_hash     CHAR(64)     NOT NULL,                    -- SHA-256(规范化 payload, 不含时间戳)
  created_at       DATETIME(0)  NOT NULL,
  published_at     DATETIME(0)  NULL,
  updated_at       DATETIME(0)  NOT NULL,
  UNIQUE KEY uk_entries_slug (slug),
  KEY idx_entries_timeline (status, visibility, occurred_at DESC, slug DESC),
  KEY idx_entries_type_timeline (entry_type, status, occurred_at DESC, slug DESC)
) ENGINE=InnoDB;

CREATE TABLE entry_translations (
  entry_id  BIGINT UNSIGNED NOT NULL,
  lang      CHAR(2)       NOT NULL,                          -- zh|ja|en
  title     VARCHAR(255)  NOT NULL,
  summary   VARCHAR(1000) NULL,
  body_md   MEDIUMTEXT    NOT NULL,
  PRIMARY KEY (entry_id, lang),
  CONSTRAINT fk_tr_entry FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE tags (
  tag_key    VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
  created_at DATETIME(0) NOT NULL
) ENGINE=InnoDB;

CREATE TABLE tag_labels (
  tag_key VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  lang    CHAR(2)      NOT NULL,
  label   VARCHAR(100) NOT NULL,
  PRIMARY KEY (tag_key, lang),
  CONSTRAINT fk_tl_tag FOREIGN KEY (tag_key) REFERENCES tags(tag_key) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE entry_tags (
  entry_id BIGINT UNSIGNED NOT NULL,
  tag_key  VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PRIMARY KEY (entry_id, tag_key),
  KEY idx_entry_tags_tag (tag_key, entry_id),
  CONSTRAINT fk_et_entry FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE,
  CONSTRAINT fk_et_tag   FOREIGN KEY (tag_key)  REFERENCES tags(tag_key)
) ENGINE=InnoDB;

-- 没有 storage_key 列: 由 (uploaded_at, media_id, ext) 计算 (Req 10.6)
CREATE TABLE media (
  media_id          CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,  -- ULID
  bucket            VARCHAR(8)   NOT NULL,                   -- public|private
  ext               VARCHAR(8)   NOT NULL,
  mime_type         VARCHAR(64)  NOT NULL,
  media_type        VARCHAR(8)   NOT NULL,                   -- image|video
  width             INT UNSIGNED NULL,
  height            INT UNSIGNED NULL,
  bytes             BIGINT UNSIGNED NOT NULL,
  original_filename VARCHAR(255) NOT NULL,                   -- 仅用于显示, 输出前转义
  uploaded_at       DATETIME(0)  NOT NULL                    -- UTC, 精确到秒, 与 ULID 时间戳冗余
) ENGINE=InnoDB;

CREATE TABLE entry_media (
  entry_id  BIGINT UNSIGNED NOT NULL,
  media_id  CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  position  SMALLINT UNSIGNED NOT NULL,
  role      VARCHAR(12) NOT NULL DEFAULT 'item',             -- item|cover|screenshot
  PRIMARY KEY (entry_id, media_id),
  KEY idx_em_media (media_id),
  CONSTRAINT fk_em_entry FOREIGN KEY (entry_id) REFERENCES entries(id) ON DELETE CASCADE,
  CONSTRAINT fk_em_media FOREIGN KEY (media_id) REFERENCES media(media_id)
) ENGINE=InnoDB;

CREATE TABLE entry_media_captions (
  entry_id BIGINT UNSIGNED NOT NULL,
  media_id CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  lang     CHAR(2)       NOT NULL,
  caption  VARCHAR(500)  NOT NULL,
  PRIMARY KEY (entry_id, media_id, lang),
  CONSTRAINT fk_emc FOREIGN KEY (entry_id, media_id) REFERENCES entry_media(entry_id, media_id) ON DELETE CASCADE
) ENGINE=InnoDB;
```

设计说明:

- **`media` 行永不被 Entry 删除级联删除**:`DELETE /api/entries/{slug}` 只删 `entry_*` 关联,不删 `media` 行,也不碰对象存储(Req 10.14、13.13)。`media verify` 因此能发现"有记录无对象"。
- **媒体不可变字段**:`bucket`、`ext`、`uploaded_at` 决定 Storage_Key。PUT 携带同一 `media_id` 但这三者之一不同 → **409**,整个请求回滚;其余元数据(宽高、字节数、原始文件名、MIME)允许更新。
- **`content_hash`**:对规范化后的 `EntryPayload`(字段按固定顺序、集合排序、去除空白差异)计算 SHA-256。相同则 PUT 为 no-op(返回 200,不改 `updated_at`、不失效缓存);Created_At 与 Published_At 永不因重复提交而改变(Req 13.3)。
- **Published_At 状态机**(Req 13.7):`draft/无 → published` 写当前时间;保持 `published` 不变;`published → draft` 置 NULL。重建空库时 `created_at = 重建时刻`,`published_at = 重建时刻`(状态为 published 时),Timeline 排序只用 `occurred_at` 所以不受影响(Req 14.4)。
- **Visibility 列为 VARCHAR**,不用 ENUM,避免新增 `owner` 取值时 `ALTER TABLE`(Req 7.4)。
- **没有"用户邀请""评论"相关表**(Req 1)。Publish_Token 不入库,在 `.env`。

### 4.2 索引与 Keyset 分页

排序键:`(occurred_at DESC, slug DESC)`。`slug` 采用 `ascii_bin`,使得同一内容集在重建前后得到完全相同的顺序;不使用自增 `id` 做 tie-break(重建后 `id` 会变)。

**游标**:`base64url(JSON {"v":1,"t":<occurred_at epoch秒>,"s":"<slug>"})`。解码失败、`v` 不支持、字段缺失/类型错误 → 400(Req 18.4)。Timeline、列表、搜索共用同一游标格式。

**起始日期** `from`:`YYYY` → 上界 `(year+1)-01-01`;`YYYY-MM` → 下个月 1 日;`YYYY-MM-DD` → 次日;统一使用**开区间上界** `occurred_at < :upper`,等价于"不晚于该时间段最后一刻"(Req 18.5),避免对最后一秒的闭区间歧义。`from` 与 `cursor` 同时存在时两个条件都应用(游标更严格)。

```sql
-- 第一页(无游标): 取 limit+1 行, 多出的一行只用来判断是否还有下一页
SELECT e.id, e.slug, e.entry_type, e.occurred_at, e.date_precision, e.status, e.visibility, ...
FROM entries e
WHERE <scope 谓词 来自 EntryFilter>              -- Visitor: e.status='published' AND e.visibility='public'
  AND (:upper IS NULL OR e.occurred_at < :upper)
ORDER BY e.occurred_at DESC, e.slug DESC
LIMIT :limit_plus_one;

-- 有游标: 展开形式(避免 MySQL 对行构造器比较的索引利用不稳定)
...
  AND ( e.occurred_at < :cur_t
        OR (e.occurred_at = :cur_t AND e.slug < :cur_s) )
ORDER BY e.occurred_at DESC, e.slug DESC
LIMIT :limit_plus_one;
```

规则:`limit` 默认 20、最大 50;超过最大值截断到 50;非正整数 → 400(Req 18.7-18.8)。取回 `limit+1` 行时,若行数 > `limit`,丢弃最后一行并用**第 limit 行**的 `(occurred_at, slug)` 生成 `nextCursor`;否则 `nextCursor = null`(Req 18.3)。Tag 筛选在 `WHERE` 追加 `EXISTS (SELECT 1 FROM entry_tags t WHERE t.entry_id = e.id AND t.tag_key = :tag)`。搜索同一排序与游标,追加 `JOIN entry_translations tr ON tr.entry_id=e.id AND tr.lang='zh' WHERE (tr.title LIKE :q OR tr.summary LIKE :q OR tr.body_md LIKE :q)`,`:q` 中 `% _ \` 转义后再包 `%…%`。个人站点数据量(预期数千条以内)下全表扫描 `LIKE` 可接受;规模或延迟不达标时换 `FULLTEXT ... WITH PARSER ngram` 的 `SearchRepository` 实现,API 不变。

### 4.3 缓存

进程内 Caffeine:最多 1000 条、写后 5 分钟过期(均可配置)。缓存键 = `scope`(VISITOR/MEMBER/OWNER)+ 端点 + 规范化参数。`PUT`(非 no-op)与 `DELETE` 成功后,按"Entry、Timeline、Tag 计数"三类前缀整类失效(Req 24.5)。含 Signed_URL 的响应不缓存。`IndexHtmlProvider` 另有独立的 60 秒缓存与"最后一次成功副本"。

### 4.4 Flyway 迁移计划

| 版本 | 内容 |
|------|------|
| `V1__baseline.sql` | 4.1 全部表(Req 31.3:首次连接空库创建全部数据表) |
| `V2+` | 之后每次迁移遵循 **expand/contract**:先新增可空列/新表(expand,与旧代码兼容),发布新代码,下个版本再清理旧列(contract) |

约束:迁移**只前进**,不写 `U` 回滚脚本;镜像回滚时数据库保持新结构,因此上一个版本的代码必须兼容当前结构(expand 阶段保证)。`spring.flyway.clean-disabled=true`、`validate-on-migrate=true`;破坏性迁移(contract)必须在发布说明中标明并要求先有 24 小时内的备份(见 8 节)。生产库使用具有 DDL 权限的 `lr_app` 用户,不使用 root。

---

## 5. 媒体设计

### 5.1 标识与 Storage_Key

- `lr media upload` 在**同一时刻** `t` 生成 `Media_ID = ULID(t)` 与 `Uploaded_At = floor_to_second(t)`(UTC)。后端校验两者一致(ULID 内嵌毫秒时间戳截断到秒后必须等于 `uploadedAt`),不一致 → 400(**[默认]**,使 Req 10.5 的"互为冗余记录"可被检查)。
- `Storage_Key = format("%04d/%02d/%s.%s", year(Uploaded_At), month(Uploaded_At), Media_ID, ext)`,`ext` 为小写、位于允许列表(默认 jpg、jpeg、png、webp、gif、mp4、mov、webm,配置项 `media.allowed-extensions`)。**不含原始文件名**;不使用文件内容哈希,内容相同的文件两次上传得到两个 ID(Req 10.2)。
- `StorageKey.of(mediaId, uploadedAt, ext)` 是 `core` 中的纯函数,CLI(上传时)、后端(URL 计算与 `GET /api/media`)和 `media verify` 共用同一实现。
- 完整 URL = `Media_Domain(bucket) + "/" + Storage_Key`。`Media_Domain` 来自配置(`media.public-domain`、`media.private-domain`),数据库不存域名,更换域名无需迁移(Req 10.8-10.9)。

### 5.2 Media_Storage 提供者

默认提供者:**阿里云 OSS**(**[默认]**,OQ-6 未关闭);备选七牛云。接口只暴露读/签名能力:

```java
public interface MediaStorage {
    URI publicUrl(StorageKey key);                       // 拼接 Media_Domain
    URI signedUrl(StorageKey key, Duration ttl);         // 私有 bucket, 本地计算 V4 签名, 不发网络请求
    // 刻意没有 put / delete / list: 上传与列举只在 Publish_CLI 中, 且凭据无 Delete 权限
}
```

| 角色 | 凭据 | 权限 |
|------|------|------|
| Backend_API(签名) | RAM 子账号 A,仅存于服务器 `.env` | 私有 bucket 的 `GetObject`(签名用),无任何 Put/Delete |
| Publish_CLI | RAM 子账号 B,仅存于 Owner 本机环境变量 | 两个 bucket 的 `PutObject`、`ListBucket`;**无 `DeleteObject`** |
| 备份上传(rclone) | RAM 子账号 C,仅存于服务器 `.env` 外的 rclone 配置 | 备份 bucket 的 `PutObject`;**无 Delete** |

清理对象存储是 Owner 在控制台的手动操作,且必须在原件备份(Req 12.4)存在之后(Req 10.15)。bucket 配置:公开 bucket 公共读 + Referer 白名单;私有 bucket 私有读写,只经 Signed_URL(有效期固定 1 小时)访问。

### 5.3 公开与私有

- **公开**:`bucket=public` 的媒体在 Entry 响应中携带完整 CDN URL。
- **私有**:详情响应对"已通过 `canView` 的已登录 Principal"内联签名 URL;Visitor 永远拿不到(私有媒体只可能被 `members` Entry 引用,Visitor 对其详情本来就是 404)。`GET /api/media/{id}/url` 对 Visitor、对不存在的媒体、对无权限者返回**相同**的 404。所有含 Signed_URL 的响应:`Cache-Control: private, no-store`,并且不写入 Caffeine(Req 11.5)。
- **公开 Entry 引用私有媒体** → 400 并指出该 `mediaId`(OQ-8 默认"报错中止");CLI 在发布前做同样检查并以非 0 退出(Req 12.3)。
- RSS、sitemap、预览注入内容中不得出现任何私有媒体 URL 或 Storage_Key(由 `visitorFilter()` 保证:引用私有媒体的 Entry 本身就不是 `public`)。

### 5.4 EXIF 剥离(CLI,公开图片,Req 12.1-12.2)

处理流程:读取 → 按格式剥离 → **复检** → 通过才上传。任何一步失败:不上传、不改 Markdown、输出文件路径并以非 0 结束。

| 格式 | 策略 |
|------|------|
| JPEG | 无损地丢弃 APP1(Exif/XMP)、APP13(IPTC/Photoshop)等元数据段,保留 APP0(JFIF)与 APP2(ICC 配置,颜色正确性所需)。若 `Orientation ≠ 1`,先按方向旋转像素并重新编码(质量 92),因为丢弃方向标记会让照片倒置 |
| PNG | 丢弃 `eXIf`、`tEXt`、`iTXt`、`zTXt`、`tIME` 块,保留关键块与 `iCCP/gAMA/cHRM/sRGB/pHYs/tRNS` |
| WebP | 丢弃 `EXIF` 与 `XMP ` 块,并更新 `VP8X` 标志位与 RIFF 大小 |
| GIF | 丢弃 Comment 与非动画 Application 扩展块 |

**复检**:对剥离后的字节流用 `metadata-extractor` 重新读取;只要存在 EXIF(`ExifIFD0`/`ExifSubIFD`)、GPS、XMP 或 IPTC 目录就判失败,中止该文件。复检用的是与剥离不同的实现,避免"自己检查自己"的盲区。属性测试对随机合成的带 EXIF/GPS 图片断言"剥离后复检通过且像素尺寸不变"(见 Property 14)。

**私有图片**:不剥离(Owner 自己与 members 看到的原图,保留拍摄信息)。**公开视频**:Req 未要求;**[默认]**检测到 `ffmpeg` 时用 `-c copy -map_metadata -1` 无损去除容器元数据(含 GPS 的 `©xyz`),未安装时输出警告但不阻断(见 13 节 N1)。

### 5.5 防盗链与 CDN

公开 bucket/CDN 启用 Referer 白名单(站点域名);**默认允许空 Referer**(OQ-8:否则直接打开图片链接、部分 App 内置浏览器会失败),代价是脚本可以无 Referer 抓取,这是可接受的剩余风险。Owner 实测后可收紧。视频播放使用原生 `<video preload="metadata">`,避免在页面加载时就拉取大文件。

### 5.6 `media verify`

只读:分页列出两个 bucket 的对象 → 逆向 `Storage_Key` 解析 ULID → 与 `GET /api/media` 的 `{mediaId,bucket,storageKey}` 做集合差,输出"有对象无记录"(可能是上传后尚未发布)与"有记录无对象"(严重)。差异不改变退出码(只报告),命令自身出错才返回非 0。

---

## 6. 分享预览与爬虫设计

### 6.1 Preview_Injector

```mermaid
sequenceDiagram
  participant C as Link_Preview_Bot / Browser
  participant G as Nginx_Gateway
  participant B as Backend_API
  participant F as Frontend container
  C->>G: GET /ja/posts/trip-to-kyoto
  G->>B: GET /preview/ja/trip-to-kyoto (rewrite)
  B->>B: visitorFilter 查询 (public AND published)
  alt 命中
    B->>B: IndexHtmlProvider.get() (60s 缓存, 保留最后一次成功副本)
    B->>B: 转义后替换 LR_HEAD 标记
    B-->>G: 200 index.html + title/description/OG
  else 不存在 / draft / members / 非法 slug
    B-->>G: 404 通用 index.html (与不存在的 slug 完全一致)
  end
  alt 后端 5xx/不可达
    G->>F: error_page -> GET /index.html (SPA 原样)
  end
  G-->>C: response
```

规则(**[默认]**):

1. Gateway 用 `^/(zh|ja|en)/posts/<slug-regex>$` 重写到后端 `/preview/{lang}/{slug}`;不匹配的路径(含非法语言)直接落到静态 SPA,由前端显示"未找到"页(Req 9.10)。
2. `index.html` 在构建时带一个单一标记 `<!--LR_HEAD-->`(`<head>` 内,且 `index.html` 没有静态 `<title>`)。后端用字符串替换该标记:命中时替换为 `<title>`、`<meta name="description">`、`og:title`、`og:description`、`og:type=article`、`og:url`、`og:locale` 及(封面属于 public bucket 时)`og:image`;其他情况替换为站点默认标题/描述。**只注入这几类标签,不注入正文**(Req 22.1)。`hreflang` 由 SPA 客户端输出,并同时出现在 sitemap 的 `xhtml:link` 中(爬虫可见)。
3. `description` = 该语言的 `summary`;若为空,取正文前 160 个字符(压缩空白、去除 Markdown 标记字符)。请求语言不存在时回退原文 `zh` 的标题与摘要。
4. **转义**:所有注入文本对 `& < > " '` 做 HTML 实体转义,控制字符与换行替换为空格,标题截断 120 字符、描述截断 200 字符;`og:url`、`og:image` 只取自 `site.base-url` 与计算出的 URL,不使用请求头。
5. **非公开统一响应**:`members`、`draft`、不存在、`slug` 非法,四种情形返回**同一个**状态码(404)、同一个响应体(通用 `index.html`)、同一组头(`Cache-Control: no-cache`、不含 `ETag`/`Last-Modified` 差异),且不回显 slug(Req 22.3)。SPA 在浏览器中加载后,若 JWT 有效仍可通过 API 渲染 members 内容,因为浏览器忽略 HTML 响应的 404 状态。
6. `IndexHtmlProvider` 通过内部网络 `http://172.28.0.30/index.html` 读取前端容器的文件,60 秒缓存,读取失败时继续使用最后一次成功副本;从未成功读取过则预览返回 502,由 Gateway 的 `error_page` 回退到 SPA 的 `index.html`(Req 5 对可用性的隐含要求:预览故障不应让整个站点不可读)。
7. 不使用 Node SSR(Req 22.5)。

### 6.2 Nginx_Gateway 配置

固定 IP:backend `172.28.0.20`、frontend `172.28.0.30`、mysql `172.28.0.40`、gateway `172.28.0.10`。Gateway 以固定 IP 作为 upstream,避免启动时 DNS 解析失败(`host not found in upstream`)导致 Gateway 起不来。

```nginx
# deploy/nginx/ai-bots.conf  (Owner 在此追加新的 AI_Crawler 名称)
map $http_user_agent $ua_ai {
    default 0;
    "~*(GPTBot|ClaudeBot|CCBot|Bytespider)" 1;
}
# 注意: Google-Extended 不会出现在 UA 中, 只能在 robots.txt 控制 (Req 23.5)
```

```nginx
# deploy/nginx/templates/gateway.conf.template  (envsubst 仅替换 SITE_* / MEDIA_* 变量)
include /etc/nginx/ai-bots.conf;

# /robots.txt 永远放行; 其余 AI UA -> 403 (Req 23.3-23.4); Search_Engine_Crawler 不受影响 (Req 23.8)
map "$ua_ai:$uri" $block_ai {
    default        0;
    "1:/robots.txt" 0;      # 精确匹配优先于正则
    "~^1:"         1;
}

limit_req_zone  $binary_remote_addr zone=req_general:10m rate=10r/s;
limit_req_zone  $binary_remote_addr zone=req_login:10m   rate=30r/m;   # 粗粒度前置线; 权威限速在后端 10/min
limit_conn_zone $binary_remote_addr zone=conn_ip:10m;
limit_req_status  429;
limit_conn_status 429;

set_real_ip_from 172.28.0.0/24;      # 宿主机 Nginx 经网桥进入, 以及 compose 内部
real_ip_header   X-Forwarded-For;    # 宿主机 Nginx 已用 $remote_addr 覆盖, 单值

upstream be { server 172.28.0.20:8080; keepalive 16; }
upstream fe { server 172.28.0.30:80;   keepalive 8;  }

server {
    listen 80 default_server;
    server_tokens off;
    client_max_body_size 5m;
    if ($block_ai) { return 403; }

    add_header X-Content-Type-Options nosniff always;
    add_header Referrer-Policy strict-origin-when-cross-origin always;
    add_header Content-Security-Policy "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: ${MEDIA_PUBLIC_DOMAIN} ${MEDIA_PRIVATE_DOMAIN}; media-src ${MEDIA_PUBLIC_DOMAIN} ${MEDIA_PRIVATE_DOMAIN}; frame-ancestors 'none'" always;

    # --- 不挂任何 limit_* : 不受限速影响 ---
    location = /robots.txt {
        root /usr/share/nginx/static;            # 部署时由 robots.txt.tmpl 渲染而来
        default_type text/plain;
        access_log off;
    }

    # --- 未对外的端点 ---
    location ~ ^/(preview/|api-docs|v3/api-docs|swagger-ui) { return 404; }

    location = /api/auth/login {
        limit_req  zone=req_login   burst=10 nodelay;
        limit_req  zone=req_general burst=20 nodelay;
        limit_conn conn_ip 20;
        include snippets/proxy.conf;  proxy_pass http://be;
    }
    location ~ ^/(api/|rss\.xml$|sitemap\.xml$|health$) {
        include snippets/limits.conf;            # limit_req general burst=20 nodelay; limit_conn conn_ip 20;
        include snippets/proxy.conf;  proxy_pass http://be;
    }
    # 分享预览: 重写到后端, 后端故障时回退 SPA
    location ~ "^/(zh|ja|en)/posts/([a-z0-9]+(-[a-z0-9]+)*)$" {
        include snippets/limits.conf;
        include snippets/proxy.conf;
        proxy_pass http://be/preview/$1/$2;
        error_page 502 503 504 = @spa;
    }
    location @spa { proxy_pass http://fe/index.html; }
    location / {
        include snippets/limits.conf;
        proxy_set_header Host $host;
        proxy_pass http://fe;
    }
}
```

```nginx
# snippets/proxy.conf
proxy_http_version 1.1;
proxy_set_header Connection "";
proxy_set_header Host              $host;
proxy_set_header X-Real-IP         $remote_addr;     # real_ip 之后即真实客户端
proxy_set_header X-Forwarded-For   $remote_addr;     # 覆盖而非追加
proxy_set_header X-Forwarded-Proto $http_x_forwarded_proto;
proxy_read_timeout 15s;
```

`robots.txt`(由 `robots.txt.tmpl` 经 `envsubst` 渲染,`${SITE_BASE_URL}` 取自 `.env`):

```
User-agent: Googlebot
User-agent: Baiduspider
User-agent: Bingbot
Disallow: /api/

User-agent: GPTBot
User-agent: ClaudeBot
User-agent: CCBot
User-agent: Google-Extended
User-agent: Bytespider
Disallow: /

User-agent: *
Disallow: /api/

Sitemap: ${SITE_BASE_URL}/sitemap.xml
```

说明:`limit_req` 在某层出现任何一条后不再继承外层,所以限速写在各业务 `location` 内并复用 `snippets/limits.conf`;`/robots.txt` 的 `location` 不写任何限速即可豁免。`if ($block_ai)` 位于 `server` 层(rewrite 阶段早于 location 匹配),靠 `map` 的精确键把 `/robots.txt` 排除。公开内容无法被完全保护,伪造 UA 的抓取只能被限速;不希望被抓取的内容应设为 `members`(Req 23.10,写入 README 与 runbook)。Baidu 对 SPA 的收录有限,迁移 Nuxt 是已接受的未来选项,本期不做(Req 23.11)。

---

## 7. 部署与 CI/CD

### 7.1 Dockerfile

```dockerfile
# backend/Dockerfile  (构建上下文: 仓库根)
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY backend/core/pom.xml backend/core/pom.xml
COPY backend/app/pom.xml  backend/app/pom.xml
COPY cli/pom.xml          cli/pom.xml
RUN mvn -q -B -pl backend/app -am dependency:go-offline
COPY backend backend
RUN mvn -q -B -pl backend/app -am -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd -r -u 10001 lr
USER 10001
WORKDIR /app
COPY --from=build /src/backend/app/target/app.jar app.jar
ENV JAVA_TOOL_OPTIONS="-Xms256m -Xmx1g -XX:+ExitOnOutOfMemoryError -XX:MaxMetaspaceSize=192m"
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/app.jar"]
```

```dockerfile
# frontend/Dockerfile
FROM node:22-alpine AS build
WORKDIR /src
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ .
RUN npm run build            # vue-tsc + vite build, 生成 dist/

FROM nginx:alpine
COPY frontend/nginx.conf /etc/nginx/conf.d/default.conf   # SPA fallback: try_files $uri /index.html; /assets/ immutable 1y
COPY --from=build /src/dist /usr/share/nginx/html
```

`frontend/nginx.conf` 对 `index.html` 设 `Cache-Control: no-cache`,对带哈希的 `/assets/` 设 `max-age=31536000, immutable`。镜像不含 `.env`、源码之外的任何密钥。

### 7.2 Compose

生产 `deploy/docker-compose.prod.yml`(只引用镜像,不 `build`;镜像标签来自 `state/current-tags.env`):

```yaml
name: lr
services:
  gateway:
    image: nginx:alpine
    ports: ["127.0.0.1:8080:80"]                  # 仅回环, 宿主机 Nginx 反代 (方案 A)
    environment: { NGINX_ENVSUBST_FILTER: "^(SITE|MEDIA)_", SITE_BASE_URL: "${SITE_BASE_URL:?}", MEDIA_PUBLIC_DOMAIN: "${MEDIA_PUBLIC_DOMAIN:?}", MEDIA_PRIVATE_DOMAIN: "${MEDIA_PRIVATE_DOMAIN:?}" }
    volumes:
      - ./nginx/templates:/etc/nginx/templates:ro
      - ./nginx/ai-bots.conf:/etc/nginx/ai-bots.conf:ro
      - ./nginx/snippets:/etc/nginx/snippets:ro
      - ./state/static:/usr/share/nginx/static:ro   # 渲染后的 robots.txt
    networks: { lr_net: { ipv4_address: 172.28.0.10 } }
    mem_limit: 64m
    depends_on: { backend: { condition: service_healthy }, frontend: { condition: service_started } }
    restart: unless-stopped
  backend:
    image: ghcr.io/${GH_OWNER}/lr-backend:${BACKEND_TAG:?}
    env_file: .env
    networks: { lr_net: { ipv4_address: 172.28.0.20 } }
    mem_limit: 1536m
    healthcheck: { test: ["CMD","curl","-fsS","http://127.0.0.1:8080/health"], interval: 10s, timeout: 3s, retries: 6, start_period: 40s }
    depends_on: { mysql: { condition: service_healthy } }
    restart: unless-stopped
  frontend:
    image: ghcr.io/${GH_OWNER}/lr-frontend:${FRONTEND_TAG:?}
    networks: { lr_net: { ipv4_address: 172.28.0.30 } }
    mem_limit: 32m
    restart: unless-stopped
  mysql:
    image: mysql:8.0
    command: ["--innodb-buffer-pool-size=1G","--max-connections=60","--character-set-server=utf8mb4","--collation-server=utf8mb4_0900_ai_ci","--default-time-zone=+00:00"]
    env_file: .env                                  # MYSQL_ROOT_PASSWORD / MYSQL_DATABASE / MYSQL_USER / MYSQL_PASSWORD, 缺失则启动失败
    volumes: ["mysql_data:/var/lib/mysql"]
    networks: { lr_net: { ipv4_address: 172.28.0.40 } }   # 无 ports:
    mem_limit: 1536m
    healthcheck: { test: ["CMD-SHELL","mysqladmin ping -h 127.0.0.1 -p$$MYSQL_ROOT_PASSWORD --silent"], interval: 10s, retries: 10 }
    restart: unless-stopped
networks:
  lr_net: { driver: bridge, ipam: { config: [ { subnet: 172.28.0.0/24 } ] } }
volumes: { mysql_data: {} }
```

所有服务统一 `logging: { driver: json-file, options: { max-size: "10m", max-file: "3" } }`(避免日志占满磁盘)。本地 `deploy/docker-compose.local.yml` 使用 `build:` 从源码构建、Gateway 发布 `127.0.0.1:8080`、`SITE_BASE_URL=http://localhost:8080`、**`SITE_HTTPS=true`**(文档化的例外:本地 `localhost` 是浏览器的安全上下文,且需要登录 Owner 才能预览草稿);生产 `.env.example` 中 `SITE_HTTPS=true` 同样显式声明,缺省为 `false` 使登录与 `members` 默认关闭(Req 4.1)。`.env.example` 只含占位符:`MYSQL_*`、`JWT_SECRET`(≥32 字节)、`PUBLISH_TOKEN_SHA256`、`SITE_BASE_URL`、`SITE_HTTPS`、`MEDIA_PUBLIC_DOMAIN`、`MEDIA_PRIVATE_DOMAIN`、`OSS_SIGNER_*`、`GH_OWNER`。必需变量缺失:compose 用 `${VAR:?}` 在启动前失败,Spring 的 `@Validated @ConfigurationProperties` 在应用内同样失败并列出变量名(Req 27.14);不存在默认密码/默认密钥。

### 7.3 GitHub Actions 工作流(`.github/workflows/ci.yml`)

```yaml
name: ci
on: { push: { branches: [main] }, pull_request: {} }
concurrency: { group: ci-${{ github.ref }}, cancel-in-progress: false }
permissions: { contents: read }

jobs:
  test:                              # 所有变更都跑 (不构建镜像, 不部署)
    runs-on: ubuntu-latest
    steps: [ checkout, setup-java 21, "mvn -B verify (含 Testcontainers MySQL, ArchUnit, jqwik)",
             setup-node, "npm ci && npm run lint && npm run test && npm run build",
             "导出 openapi.json 并 git diff --exit-code",
             "openapi-typescript 重新生成并 git diff --exit-code" ]

  changes:
    runs-on: ubuntu-latest
    outputs: { backend: ${{ steps.f.outputs.backend }}, frontend: ${{ steps.f.outputs.frontend }}, deploy: ${{ steps.f.outputs.deploy }} }
    steps:
      - uses: actions/checkout@<pinned-sha>
      - id: f
        uses: dorny/paths-filter@<pinned-sha>
        with:
          filters: |
            backend:  ['backend/**', 'pom.xml']
            frontend: ['frontend/**']
            deploy:   ['deploy/**']          # cli/** 与文档不在任何过滤器中 -> 不构建, 不部署

  build:
    needs: [test, changes]
    if: github.ref == 'refs/heads/main' && (needs.changes.outputs.backend == 'true' || needs.changes.outputs.frontend == 'true')
    runs-on: ubuntu-latest
    permissions: { contents: read, packages: write }
    strategy: { matrix: { image: [backend, frontend] } }   # 内部按 outputs 跳过未变更的镜像
    steps: [ "login ghcr.io (GITHUB_TOKEN)", "docker/build-push-action: tags = lr-<image>:${{ github.sha }} 与 :latest, cache=gha" ]

  deploy:
    needs: [changes, build]
    if: always() && github.ref == 'refs/heads/main' && !failure() && !cancelled() &&
        (needs.changes.outputs.backend == 'true' || needs.changes.outputs.frontend == 'true' || needs.changes.outputs.deploy == 'true')
    runs-on: ubuntu-latest
    environment: production
    steps:
      - uses: actions/checkout@<pinned-sha>
      - name: 安装专用 SSH 密钥并固定主机指纹
        run: |
          install -m 700 -d ~/.ssh
          printf '%s\n' "${{ secrets.CI_SSH_KEY }}" > ~/.ssh/id_ci && chmod 600 ~/.ssh/id_ci
          printf '%s\n' "${{ secrets.SSH_KNOWN_HOSTS }}" > ~/.ssh/known_hosts      # 固定指纹, 不用 ssh-keyscan
          printf 'Host yookeii-prod\n  HostName %s\n  User root\n  IdentityFile ~/.ssh/id_ci\n  StrictHostKeyChecking yes\n' "${{ secrets.PROD_HOST }}" > ~/.ssh/config
      - name: 同步 deploy/ (排除 .env 与 state/)
        run: rsync -az --delete --exclude '.env' --exclude 'state/' deploy/ yookeii-prod:/opt/lr/deploy/
      - name: 登录 ghcr, 部署, 登出
        run: |
          printf '%s' "${{ secrets.GITHUB_TOKEN }}" | ssh yookeii-prod 'docker login ghcr.io -u "${{ github.actor }}" --password-stdin'
          ssh yookeii-prod "cd /opt/lr/deploy && ./scripts/deploy.sh '${{ github.sha }}' '${{ needs.changes.outputs.backend }}' '${{ needs.changes.outputs.frontend }}'"
      - name: 登出 (无论成败)
        if: always()
        run: ssh yookeii-prod 'docker logout ghcr.io' || true
```

要点:

- 构建/推送失败时 `deploy` 不运行(`!failure()`),服务器不被连接(Req 27.7)。`needs.changes.outputs.deploy == 'true'` 且无镜像变更时,`build` 被跳过但 `deploy` 仍运行(`always()` + `!failure()`),只同步 `deploy/` 并 `up -d`。
- `GITHUB_TOKEN` 是每次运行的临时令牌,只通过 `--password-stdin` 传入,登录后立即在 `always()` 步骤登出;服务器不保存长期 Git/Registry 凭据(Req 27.6)。
- `CI_SSH_KEY` 是 CI 专用 ed25519 密钥,独立于 Owner 个人密钥与 AI_Assistant(Req 27.12)。第三方 Action 以提交 SHA 固定,启用 Dependabot 更新。
- 所有密钥只来自 GitHub Secrets;`.env` 由 Owner 在服务器上手工放置,不进仓库(Req 27.11、27.13)。`cli/**`、文档变更不命中任何过滤器,不构建不部署(Req 26.8)。

### 7.4 `deploy.sh`、健康检查与自动回滚

`deploy.sh <sha> <backend_changed> <frontend_changed>`(幂等,`set -euo pipefail`)步骤:

1. 读取 `state/current-tags.env`(`BACKEND_TAG`、`FRONTEND_TAG`)。未重新构建的镜像**沿用其中记录的 tag**,而不是 `latest`(Req 27.3);首次部署无该文件时,两个镜像都必须被构建。
2. 计算候选 tags:变更的镜像用 `<sha>`,其余沿用当前。写入 `state/candidate.env`。渲染 `state/static/robots.txt`(`envsubst`)。
3. `docker compose --env-file .env --env-file state/candidate.env pull`;失败 → 非 0 退出,运行中的版本不变。
4. `docker compose ... up -d --remove-orphans`。单实例,重建容器期间有约十几秒中断,为已接受的取舍。
5. **健康轮询**(间隔 2 秒、超时 60 秒,可配置):同时要求 `GET http://127.0.0.1:8080/health` 返回 200 **且** `GET /` 返回 200 的 HTML —— 两者都经过 Gateway,从而验证 Gateway、Backend、Frontend 三个环节。
6. 成功:`candidate.env → current.env`,旧的 current 保存为 `previous-tags.env`,追加 `state/history.log`;清理旧镜像,只保留 **current 与 previous** 两个标签(按仓库名逐个 `docker rmi`,不使用 `docker system prune`、不触碰 volume)。
7. 失败(超时):自动用 `previous`(部署前的 current)`up -d`,再次轮询 `/health` 与 `/`,**无论回滚是否成功都以非 0 退出**(Req 27.8),并输出 `docker compose logs --tail=100` 供诊断。首次部署失败没有可回滚版本,保持现场并以非 0 退出。

同一 tag 重复运行得到相同运行状态(`up -d` 对未变化的容器是 no-op,Req 27.9)。

**`rollback.sh`**:`rollback.sh --list`(读 `history.log`)、`rollback.sh --previous`、`rollback.sh --backend <sha> --frontend <sha>`(缺省沿用当前)。因为路径过滤使某个 SHA 可能只存在其中一个镜像的标签,回滚目标是**成对的 tag**,取自 `history.log`。流程:先 `docker compose pull`,任一镜像在 ghcr.io 不存在则立即非 0 退出,运行版本不变(Req 27.10);随后与 `deploy.sh` 相同的 `up -d` + 健康轮询;回滚本身也失败时输出明确提示。

**数据库兼容**:Flyway 只前进。回滚镜像时数据库已是新结构,所以每个迁移遵循 expand/contract(见 4.4),`contract` 迁移只在其前一个版本稳定运行后另行发布。

### 7.5 备份与恢复

**每日备份**(宿主机 cron,`CRON_TZ=Asia/Shanghai`,`0 3 * * *`;实施时用 `timedatectl` 与一次手动演练确认 cron 实现支持 `CRON_TZ`,否则改用 systemd timer 的 `OnCalendar=*-*-* 03:00:00 Asia/Shanghai`):

```bash
#!/usr/bin/env bash
# deploy/scripts/backup.sh  (幂等: 每次生成新的带时间戳文件, 绝不删除旧文件)
set -euo pipefail
ts=$(date -u +%Y%m%dT%H%M%SZ); dir=/var/backups/lr; out="$dir/lr-$ts.sql.gz"
mkdir -p "$dir"
docker compose -f /opt/lr/deploy/docker-compose.prod.yml exec -T mysql sh -c \
  'MYSQL_PWD="$MYSQL_BACKUP_PASSWORD" mysqldump --single-transaction --routines --triggers --no-tablespaces -u"$MYSQL_BACKUP_USER" "$MYSQL_DATABASE"' \
  | gzip -9 > "$out.part"                       # pipefail: dump 失败则整体失败
gzip -t "$out.part"                              # 完整性
[ "$(stat -c%s "$out.part")" -gt 1024 ]          # 大小 > 0 且高于合理下限
mv "$out.part" "$out" && sha256sum "$out" > "$out.sha256"
rclone copyto "$out" "lrbackup:$BACKUP_BUCKET/db/$(basename "$out")"   # 仅 PutObject 凭据; copyto 不删除
echo "backup ok: $out"
```

失败(导出、校验、上传任一步)→ 非 0 退出并向 `/var/log/lr/backup.log` 记录原因,且不触碰已有备份(Req 30.3)。**本地备份文件永不由脚本删除**(Req 28.9);Owner 需要定期人工清理并关注磁盘(`df -h` 告警属于 13 节 N3)。云端 **30 天保留由 bucket 生命周期规则实现**(备份 bucket 独立于媒体 bucket,规则只作用于 `db/` 前缀),不由脚本删除(Req 30.4)。备份用的 MySQL 账号仅有 `SELECT, LOCK TABLES, SHOW VIEW, TRIGGER`。

**恢复**:`restore.sh <file.sql.gz> [--drill]` 先 `gzip -t` 并核对 `.sha256`,然后**拒绝**导入非空数据库(检查 `information_schema.tables` 是否已有表),只恢复到空库;`--drill` 使用独立的 compose 项目名 `lr-restore-drill`(不同卷、不同端口)。

**上线前恢复演练**(必须至少成功一次,Req 30.5):

1. 从云端下载最新备份。
2. `./restore.sh --drill <file>` 启动临时栈并导入。
3. 检查 `/health` 返回 200,且 `SELECT COUNT(*) FROM users WHERE role='owner'` ≥ 1。
4. 运行 `lr publish --all --target local` 对临时栈,验证内容可重建(Req 14.2)。
5. 销毁临时栈;把日期与结果写入 runbook。

文本内容的备份由 Owner 手动 `git push` 到 Content_Repo_Remote;Prod_Server 不保存 Git 凭据(Req 30.6),`publish` 在发现未推送提交时只提示(Req 30.7)。照片/视频原件的第二份副本是 Owner 的手动职责(Req 12.4、30.8)。

### 7.6 内存预算(4 GB)

| 组成 | 预算 | 说明 |
|------|------|------|
| OS + Docker daemon + 宿主机 Nginx + sshd/fail2ban/cron | ≈ 600 MB | 以 `free -m` 实测为准 |
| MySQL 容器 `mem_limit=1536m` | 1.5 GB | `innodb_buffer_pool_size=1G` + 连接缓冲 + 元数据(`max_connections=60`) |
| Backend 容器 `mem_limit=1536m` | 1.5 GB | `-Xmx1g` + Metaspace ≤192m + 线程栈/Direct/代码缓存 |
| Gateway 64m + Frontend 32m | ≈ 100 MB | 静态 nginx |
| 余量 | ≈ 400 MB | 页缓存与部署期间的瞬时峰值(部署时拉取镜像、旧容器停止后新容器启动,不会同时存在两个 Backend) |

建议额外配置 1 GB swap(`vm.swappiness=10`)作为 OOM 缓冲;容器内 JVM 使用 `-XX:+ExitOnOutOfMemoryError` 配合 `restart: unless-stopped` 在 OOM 时重启而非僵死。数值均为默认值,可在 `.env`/compose 中调整(Req 24.7)。

---

## 8. AI 助手边界与 PreToolUse Hook

### 8.1 访问边界(Req 29)

| 类别 | 允许(默认只读) | 需要备份 + 逐条确认 | 禁止(hook 直接阻止) |
|------|-----------------|--------------------|---------------------|
| 范围 | `docker ps`、`docker compose ps`、`docker logs --tail N`、`docker stats --no-stream`、`df -h`、`free -m`、`curl -fsS http://127.0.0.1:8080/health`、`systemctl status`、`ss -ltnp`、`ls`、`tail` 日志文件 | 写文件、改配置、`docker compose down -v`、`docker volume rm/prune`、`docker system prune`、`rm -rf`、对 MySQL 的 DDL/DML、删除备份、清理对象存储、`systemctl stop/disable`、`ufw`、修改 `sshd_config` | 读取 `.env`、`printenv`、`docker compose config`(会展开变量)、`docker inspect`(含环境变量)、读取 `~/.ssh/*` 与私钥、把任何凭据写入仓库/steering/spec |

流程:AI 在执行**写入或破坏性**操作之前,必须(1)确认存在 24 小时内、大小 > 0 且 `gzip -t` 通过的备份(检查 `/var/backups/lr` 的最新文件与云端副本);(2)在当前对话中就**这一条具体命令**得到 Owner 明确确认;缺一则不执行(Req 29.4-29.6)。日常部署由 CI 完成,AI 无需为部署登录服务器(Req 29.1)。

### 8.2 Hook 设计

`.kiro/hooks/lr-prod-guard.json`:

```json
{
  "version": "v1",
  "hooks": [{
    "name": "lr-prod-guard",
    "trigger": "PreToolUse",
    "matcher": "execute_pwsh|executeBash|bash",
    "action": { "type": "command", "command": "powershell -NoProfile -File .kiro/hooks/lr-prod-guard.ps1", "timeout": 10 }
  }]
}
```

`lr-prod-guard.ps1` 读取 stdin 的 JSON,取出命令字符串,按下列顺序判定:

```powershell
$cmd = ((Get-Content -Raw -InputObject $input | ConvertFrom-Json).tool_input.command)
$secret = '(^|\s)(cat|type|more|less|Get-Content)\s+[^|;]*\.env\b|printenv|docker\s+compose\s+config|docker\s+inspect(?!.*--format)|\.ssh[\\/]|id_(ed25519|rsa)'
$destructive = 'down\s+-v|volume\s+(rm|prune)|system\s+prune|rm\s+-[a-z]*r|DROP\s|TRUNCATE\s|DELETE\s+FROM|ALTER\s+TABLE|UPDATE\s+\w+\s+SET|mysql\b.*<|rclone\s+(delete|purge|sync)|ossutil\s+rm|git\s+reset\s+--hard|systemctl\s+(stop|disable)|ufw\s|sshd_config|mkfs|\bdd\s+if='
$remote = '\b(ssh|scp|sftp)\b|yookeii-prod'
if ($cmd -match $remote -and $cmd -match $secret) { [Console]::Error.WriteLine('BLOCKED: 命令会读取服务器密钥/环境变量'); exit 2 }
if ($cmd -match $remote -and $cmd -match $destructive) {
  $reason = 'DESTRUCTIVE on yookeii-prod: 先确认存在 24 小时内的备份 (大小>0 且 gzip -t 通过), 再逐条确认此命令。60 秒内未确认将视为拒绝。'
  @{hookSpecificOutput=@{permissionDecision='ask';permissionDecisionReason=$reason}} | ConvertTo-Json -Compress; exit 0
}
if ($cmd -match $remote) {
  @{hookSpecificOutput=@{permissionDecision='ask';permissionDecisionReason='将通过 SSH 访问生产服务器 (yookeii-prod), 请确认。60 秒内未确认将视为拒绝。'}} | ConvertTo-Json -Compress; exit 0
}
exit 0
```

"拒绝或 60 秒无响应即阻止"(Req 29.8):`ask` 决策在得到批准之前不会执行命令,因此未响应的默认结果就是不执行;若 Kiro 提供可配置的 ask 超时,设为 60 秒(见 13 节 N2:需在实现时验证 Kiro 的行为)。此 hook 是"提示用户"的护栏而不是安全边界;真正的边界是 AI 不持有生产私钥——SSH 经 Owner 本机 `~/.ssh` 的 `yookeii-prod` 别名,每次调用都被 hook 拦下确认。

### 8.3 Runbook steering 文件大纲(`.kiro/steering/runbook.md`,Req 29.9、31.8)

1. 目的与适用范围(AI_Assistant 行为准则摘要)
2. SSH 访问规则:仅 ed25519、`PasswordAuthentication no`、`PermitRootLogin prohibit-password`、fail2ban(10 分钟 5 次封 1 小时)、22 端口对公网开放的原因、**ACCEPTED RISK**(root + 公网 22)及缓解措施与后续改用非 root 的待办
3. AI 助手只读诊断白名单与禁止清单(8.1)
4. 破坏性操作检查清单:备份新鲜度(24h)、完整性校验、逐条确认话术
5. Ops_Scripts 用法:`deploy.sh`、`rollback.sh --list/--previous`、`backup.sh`、`restore.sh --drill`、`logs.sh`、`healthcheck.sh`,每个脚本的幂等语义与退出码
6. 常见故障排查:健康检查失败、Gateway 429/403、预览回退、MySQL 磁盘、证书续期
7. 备份与恢复演练记录表(日期、结果、耗时)
8. 内容仓库注意事项:未推送提醒、不入库媒体、`private: true` 的含义、公开内容无法被完全保护(Req 23.10)
9. 联系信息/凭据存放位置(只写"在哪里",不写值)

---

## 9. 安全威胁表

| # | 威胁 | 资产 | 缓解措施 | 对应需求 | 剩余风险 |
|---|------|------|----------|----------|----------|
| T1 | 某条查询路径遗漏可见性过滤,泄露 `members`/`draft` | 私密内容 | 单一 `VisibilityPolicy`;`EntryFilter` 包私有构造 + 所有查询必带;ArchUnit 禁止无过滤仓库被读路径引用;每个调用点有属性/集成测试 | 7.5-7.10 | 新增查询若自建 SQL 绕过仓库,靠 ArchUnit 与评审发现 |
| T2 | 缓存串味:登录响应被 Visitor 读到 | 私密内容 | 缓存键含 `scope`;含 Signed_URL 的响应 `private, no-store` 且不入缓存 | 7.13、11.5 | 低 |
| T3 | 通过 404 vs 403、响应差异枚举 `members` slug | 私密内容 | 统一 404 体与头,不回显 slug;预览对 members/draft/不存在一致;媒体 URL 端点同理 | 7.7、11.4、22.3 | 响应时间微小差异(忽略) |
| T4 | 暴力破解/撞库登录 | Owner 账号 | Argon2id;统一 401 且对不存在用户也执行一次假哈希;后端每 IP 10 次/分钟(429,即使凭据正确也拒绝)+ Gateway 前置限速;密码 ≥12 位 | 2、3 | 分布式低速攻击;可后续加锁定 |
| T5 | XFF 伪造绕过限速 | 登录、整站 | 宿主机 Nginx 覆盖 XFF;Gateway 仅信任 compose 子网;后端仅在对端属可信 CIDR 时采用 `X-Real-IP`;上线冒烟测试 | 3.5、23.6 | 若前面存在未核实的 CDN,需调整 |
| T6 | JWT 被 XSS 窃取 | Owner 会话 | `html:false` + DOMPurify + 严格 CSP;2 小时有效期;无服务端会话 | 3.6、20.3 | localStorage 对 XSS 无防护,依赖上面三层 |
| T7 | Publish_Token 泄露 | 内容写入 | 服务器仅存 SHA-256;范围仅 `content:write`、`media:read`;不能登录或运维;可经 `.env` 轮换(逗号分隔) | 13.9-13.10 | 泄露者可改写/删除内容(不能删媒体对象);靠 Content_Repo 重建 |
| T8 | SQL 注入 | 数据库 | MyBatis-Plus 只用 `#{}` 参数化;`LIKE` 关键词转义 `% _ \`;排序键白名单 | 20.9 | 低 |
| T9 | Markdown 存储型 XSS | 访客浏览器 | `markdown-it html:false` → DOMPurify;链接强制 `rel="noopener noreferrer"`;CSP | 20.3、20.6 | 低 |
| T10 | 分享预览注入(OG/标题) | 爬虫、访客 | 注入文本 HTML 转义 + 截断 + 去控制字符;URL 取自配置而非请求头 | 22.4 | 低 |
| T11 | Host 头注入 | RSS/sitemap/OG | 绝对 URL 只取 `site.base-url` | 22、20.8 | 低 |
| T12 | Docker 发布端口绕过 ufw | MySQL/Backend 对公网暴露 | MySQL、Backend 无 `ports:`;Gateway 仅绑定 `127.0.0.1:8080`;上线核查 `ss -ltnp` 与安全组 | 25.5 | 误改 compose 引入 `ports:`,靠评审与冒烟测试 |
| T13 | SSH root 暴力破解/密钥泄露 | 服务器 | 仅密钥、`prohibit-password`、fail2ban、CI 专用密钥、Owner 密钥仅本机;**ACCEPTED RISK**:root + 22 对公网(CI 出口 IP 不固定) | 28 | 密钥泄露等同 root;后续可改非 root 部署用户 |
| T14 | CI 供应链 / 密钥泄露 | 镜像与服务器 | Actions 以 SHA 固定 + Dependabot;`GITHUB_TOKEN` 临时令牌 + 登出;固定 known_hosts;密钥仅在 Secrets;`production` environment | 27.11-27.13 | 第三方 Action 被入侵的窗口 |
| T15 | AI 训练爬虫、恶意抓取耗尽 3Mbps | 带宽 | robots.txt + UA 403 + `limit_req/limit_conn`(429);媒体不经服务器 | 23 | 伪造 UA 只能限速;敏感内容设 `members` |
| T16 | 盗链消耗云存储流量 | 云存储费用 | Referer 白名单(默认放行空 Referer);CDN 流量告警 | 12.5 | 无 Referer 抓取无法阻止 |
| T17 | 位置信息经 EXIF 泄露 | Owner 隐私 | CLI 剥离 + 独立复检,失败即中止;公开视频尽力剥离元数据(N1) | 12.1-12.2 | 视频元数据取决于 ffmpeg 是否可用 |
| T18 | 误删/恶意删对象存储文件 | 原件 | 后端无任何 delete 接口;CLI 的 RAM 凭据无 Delete;DELETE Entry 不动对象;原件在云外另有副本 | 10.14-10.15、12.4 | 控制台误操作(Owner 手动) |
| T19 | 数据丢失(磁盘/误操作) | 数据库、users | 每日备份 + 校验 + 云端 30 天;恢复演练;Markdown 可重建内容;`users` 只靠备份 | 30 | 本地备份不自动清理需监控磁盘 |
| T20 | `/api-docs`、`/preview` 等内部端点被外部探测 | 攻击面 | Gateway 对这些路径返回 404;`/health` 不含内部信息 | 24.9 | 低 |
| T21 | 原始文件名触发 XSS | 访客 | 原始文件名仅用于显示,输出前转义;前端以文本节点渲染 | 10.7 | 低 |
| T22 | AI 助手误操作生产 | 生产数据 | 默认只读;PreToolUse hook;备份新鲜度 + 逐条确认;禁止读取密钥 | 29 | Hook 是护栏,不是强隔离 |

---

## Correctness Properties

> 本文第 10 节

*属性(property)是在系统所有合法执行中都应成立的特征或行为,是人类可读的需求与机器可验证的正确性保证之间的桥梁。以下每条属性都以"对于任意…"开头,并实现为单个属性测试(每条至少 100 次迭代,标签格式 `Feature: life-record-site, Property N: <名称>`)。基础设施、Nginx 配置、CI 路径过滤、备份恢复、UI 外观等不随输入变化的需求不在此列,由冒烟/集成测试覆盖(见第 12 节)。*

### Property 1: Slug 与 Tag_Key 校验

对于任意字符串 s,当且仅当 s 匹配 `^[a-z0-9]+(-[a-z0-9]+)*$` 且长度不超过配置的最大长度(默认 100)时,Slug 校验与 Tag_Key 校验接受 s;其余字符串(含空串、大写、连续连字符、首尾连字符、超长)一律被拒绝,写入端点返回 400 且已有数据不变;路径 Slug 与请求体 Slug 不一致同样返回 400。

**Validates: Requirements 5.2, 5.4, 8.2**

### Property 2: 文件名与语言后缀解析

对于任意文件名,当且仅当其形如 `<base>.<lang>.md`、`<lang>` ∈ {zh, ja, en} 且 `<base>` 匹配 Slug 格式时,Publish_CLI 将其归入 Slug `<base>` 的对应 Language_Version;否则该文件被跳过并在报告中列出文件名。对于任意合法文件名集合,同一 `<base>` 的文件被归入同一 Slug。

**Validates: Requirements 16.5, 16.6**

### Property 3: Occurred_At 规范化

对于任意合法的 (Date_Precision, 日期字符串) 组合(`day`+`YYYY-MM-DD`、`month`+`YYYY-MM`、`year`+`YYYY`),规范化结果是该日、该月第一天或该年 1 月 1 日的 UTC 零点时刻;对于任意已规范化的值,以相同精度再次规范化结果不变(幂等)。

**Validates: Requirements 6.1, 6.2, 6.3, 6.4**

### Property 4: Occurred_At 拒绝非法输入

对于任意 (Date_Precision, 字符串) 组合,若字符串格式与精度不匹配、表示不存在的日期(如 `2023-02-30`),或精度取值不在 `day`/`month`/`year` 之内,写入请求返回 400,且该 Slug 的已有数据保持不变。

**Validates: Requirements 6.5**

### Property 5: 显示精度

对于任意 Entry,前端的日期格式化函数在精度为 `year`、`month`、`day` 时分别只输出年、年月、年月日,输出中不含比精度更细的成分;API 响应中的 Occurred_At 字符串格式与其 Date_Precision 一致(`YYYY`、`YYYY-MM`、`YYYY-MM-DD`)。

**Validates: Requirements 6.6, 6.7**

### Property 6: ULID 与 Uploaded_At 一致性

对于任意由 Media_Upload_Command 生成的 (Media_ID, Uploaded_At) 对,Media_ID 是合法的 26 字符 ULID,其内嵌时间戳与 Uploaded_At(UTC,精确到秒)在秒级一致;对于任意内容相同的两个文件,两次上传得到不同的 Media_ID。对于任意不是合法 ULID 的字符串或格式非法的 Uploaded_At,写入请求返回 400 且数据不变。

**Validates: Requirements 10.1, 10.2, 10.5, 10.10**

### Property 7: Storage_Key 构造

对于任意合法的 (Media_ID, Uploaded_At, 扩展名),Storage_Key 恰为 `yyyy/MM/<Media_ID>.<小写扩展名>`,其中 yyyy/MM 取自 Uploaded_At(UTC);Storage_Key 不包含原始文件名;从 Storage_Key 解析出的 Media_ID 与数据库中的 Media_ID 是同一个值,且 `media` 表不存储 Storage_Key。

**Validates: Requirements 10.3, 10.4, 10.6**

### Property 8: 媒体 URL 组合与域名变更

对于任意 Media_Reference 与任意 Media_Domain 配置,完整 URL 等于该 bucket 类型对应的 `Media_Domain + "/" + Storage_Key`;对于任意两个不同的 Media_Domain 配置,在数据库内容不变的前提下,URL 仅域名部分不同,路径部分相同。

**Validates: Requirements 10.8, 10.9, 11.1**

### Property 9: Payload 校验

对于任意带有非法字段的写入 payload(缺少必填字段、非法 Entry_Type、非法 Visibility、非法语言码、Original_Language 非 `zh`、缺少原文版本、`demo` 的 URL 不是绝对 http/https),`PUT /api/entries/{slug}` 返回 400,错误信息包含出错字段的名称,且该 Slug 的已有数据保持不变。

**Validates: Requirements 5.5, 5.6, 5.7, 5.8, 7.3, 9.2, 9.3, 9.5**

### Property 10: Markdown round-trip

对于任意合法的 Entry 文档对象(含 Frontmatter 字段、媒体引用和正文),先用 Pretty_Printer 格式化再解析,得到与原对象等价的对象。

**Validates: Requirements 16.1, 16.3, 16.4**

### Property 11: 最小写回

对于任意 Markdown 文件和任意一组成功上传的媒体,Media_Upload_Command 写回后的文件与原文件相比,除被替换的媒体引用之外逐字节相同(含 Frontmatter 其他字段、正文、空白与换行);未上传成功的引用保持原样。

**Validates: Requirements 15.2, 15.3, 16.7**

### Property 12: 已含 Media_ID 的引用被跳过

对于任意 Markdown 文件,若某引用已含 Media_ID,Media_Upload_Command 不对其发起上传、不生成新的 Media_ID,且重复运行该命令后文件内容不再变化(幂等)。

**Validates: Requirements 15.4**

### Property 13: 发布前置检查

对于任意 Markdown 文件,若存在仍为本地路径的媒体引用、不存在的内部链接目标,或公开 Entry 引用了 `private` bucket 的 Media_Reference,Publish_Command 不调用写入 API(或后端返回 400 并指出 Media_ID),报告对应错误并以非零退出码结束;不含这些问题的文件通过检查。

**Validates: Requirements 12.3, 15.7, 15.8**

### Property 14: EXIF 剥离

对于任意带有随机 EXIF、GPS、XMP 或 IPTC 元数据的公开图片,剥离后的输出经独立实现复检不含任何此类元数据,且像素宽高与原图相同;若剥离或复检失败,则该文件不被上传且 Markdown 引用保持不变。

**Validates: Requirements 12.1, 12.2**

### Property 15: Visibility 真值表

对于任意 (Principal ∈ {Visitor, Member, Owner}, Entry_Status ∈ {draft, published}, Visibility ∈ {public, members, 未识别值}) 组合,Visibility_Policy 的判定结果与参考真值表一致:Owner 可见全部;Member 仅可见已发布的 `public`/`members`/未识别值;Visitor 仅可见已发布的 `public`;未识别的 Visibility 按 `members` 处理。

**Validates: Requirements 7.5, 7.6, 7.7, 7.8, 7.9, 13.8**

### Property 16: 过滤查询

对于任意内容数据集,Visitor 的列表、Timeline、搜索和 Tag 计数结果中都不含 `members` 或 `draft` Entry,Tag 计数等于该 Principal 可见且已发布的 Entry 数;对于任意已登录的 Member 或 Owner(Owner 另含 `draft`),结果包含其有权查看的 Entry;对于任意不存在的 Tag_Key,按该 Tag 筛选返回空结果而不是错误。

**Validates: Requirements 7.8, 7.9, 8.6, 8.7, 18.11**

### Property 17: RSS 与 sitemap 强制 Visitor

对于任意内容数据集和任意请求(带或不带 Owner/Member 凭据、凭据有效或无效),RSS 与 sitemap 的内容完全相同,且仅包含 `public` 且 `published` 的 Entry;其中不含 `members`/`draft` Entry 的 URL。

**Validates: Requirements 7.10, 20.8, 23.9**

### Property 18: 不可见等同不存在

对于任意 Visitor 请求的 `members` 或 `draft` Entry 的详情,其状态码和响应体与请求一个不存在的 Slug 时逐字节相同(404,不是 403);对于任意此类 Slug,私有媒体的 Signed_URL 请求同样与请求不存在的媒体响应一致。

**Validates: Requirements 7.7, 11.4, 13.8**

### Property 19: 私有媒体不泄露

对于任意包含私有媒体引用的内容数据集,Visitor 可读的任何输出(详情、列表、Timeline、搜索、RSS、sitemap、Preview_Injector 注入内容、缓存条目)都不含任何私有媒体的 URL 或 Storage_Key。

**Validates: Requirements 11.2, 11.5, 22.3**

### Property 20: Signed_URL 签发与有效期

对于任意私有 Media_Reference 和任意已通过 Visibility_Policy 判定可访问的已登录 Principal,签发的 Signed_URL 指向该媒体的 Storage_Key,且有效期恰为签发时刻起 1 小时(按固定时钟断言);对于任意未通过判定的 Principal(含 Visitor),不签发。

**Validates: Requirements 11.2, 11.3, 11.4**

### Property 21: 缓存隔离与失效

对于任意读写操作序列,Visitor 响应与已登录响应使用相互隔离的缓存键,`members` 内容不会出现在 Visitor 可读的缓存条目中;对于任意成功的 `PUT`/`DELETE`(含 Visibility 或状态变更),随后的读取立即反映新状态,不返回过期的 Entry、Timeline 或 Tag 计数。

**Validates: Requirements 7.13, 24.5**

### Property 22: Timeline 完整性

对于任意内容数据集、任意 Principal 和任意合法页大小,从第一页开始沿 `nextCursor` 翻完所有页后,得到的 Entry 序列与该 Principal 可见集合按全序排序后的结果完全相同,无重复、无遗漏;最后一页的 `nextCursor` 为空。包含大量相同 Occurred_At 的数据集同样成立。

**Validates: Requirements 18.1, 18.2, 18.3, 18.9**

### Property 23: 全序与稳定性

对于任意内容数据集,Timeline 排序等于按 `(occurred_at DESC, slug DESC)` 的全序;对于任意数据集,清空索引后以相同内容重新批量发布(自增 id 与 Created_At 均改变),Timeline 的 Entry 顺序保持不变。

**Validates: Requirements 14.4, 18.2, 18.9**

### Property 24: Cursor 往返与非法拒绝

对于任意 (occurred_at, slug),Cursor 编码后再解码得到相同的 (occurred_at, slug);对于任意无法解析的 Cursor(非 base64url、非 JSON、版本不支持、字段缺失或类型错误)、非法的 `from` 参数或非正整数的 `limit`,Timeline 端点返回 400。

**Validates: Requirements 18.4, 18.6, 18.8**

### Property 25: 起始日期上界

对于任意内容数据集和任意合法的 `from`(`YYYY`、`YYYY-MM`、`YYYY-MM-DD`),Timeline 返回的 Entry 的 Occurred_At 均严格小于 `from` 所在时间段结束后的下一个 UTC 零点(开区间上界),且所有满足该条件的可见 Entry 都能通过翻页取得;使用 `from` 重新请求时旧的 Cursor 被丢弃。

**Validates: Requirements 18.5, 19.7**

### Property 26: limit 截断

对于任意 `limit`,未指定时单页返回至多 20 条;`limit` 大于最大值(50)时按 50 截断;`limit` 为 1 至 50 的正整数时单页至多返回 `limit` 条;`limit` 不是正整数时返回 400。

**Validates: Requirements 18.7, 18.8, 20.11**

### Property 27: PUT/DELETE 模型测试

对于任意由 `PUT`、`DELETE` 和读取组成的操作序列,后端的可观察状态(状态码、Entry 集合、Language_Version、Tag 关联、Media_Reference 关联、创建返回 201/替换返回 200/不存在删除返回 404)与内存参考模型一致;替换时请求中未包含的 Language_Version、Tag 关联和媒体关联被移除,但 `media` 行与对象存储不被删除。

**Validates: Requirements 13.1, 13.2, 13.4, 13.12, 13.13**

### Property 28: PUT 幂等

对于任意合法 payload,连续提交 k 次(k ≥ 2)与提交 1 次的最终状态相同,且 Created_At 与 Published_At 在重复提交后保持不变。

**Validates: Requirements 13.3**

### Property 29: Published_At 状态机

对于任意 Entry_Status 变化序列,`draft`/无 → `published` 时 Published_At 被设为当前时间;状态保持 `published` 时 Published_At 不变;`published` → `draft` 时 Published_At 被清空;未指定状态的写入请求按 `draft` 处理。

**Validates: Requirements 5.9, 13.6, 13.7**

### Property 30: PUT 原子性与 409

对于任意在处理过程中失败的 `PUT`(校验失败或注入的存储错误),该 Slug 的已有数据整体保持不变,没有部分写入;对于任意携带已存在 `media_id` 但 `bucket`、`ext` 或 `uploaded_at` 与已有记录不同的 `PUT`,返回 409 并整体回滚,而宽高、字节数、原始文件名等其余元数据的变化被接受。

**Validates: Requirements 13.5, 10.6**

### Property 31: 重建等价

对于任意 Entry 集合(含多语言、Tag、媒体引用),将其从空库批量发布后,在 Entry 字段、Language_Version、Tag 与 Tag_Label、Media_Reference 关联这些字段上与原索引等价;Created_At 为重建时刻,Published_At 按状态机规则设置,不要求与原值相同。

**Validates: Requirements 14.2, 14.3, 14.4**

### Property 32: 语言与 Tag_Label 回退

对于任意 Entry 和请求语言,若该 Language_Version 存在则返回该版本,否则返回原文(`zh`)内容并在响应中标明实际语言与回退标记;对于任意 Tag 和界面语言,显示文本依次取当前语言的 Tag_Label、Original_Language 的 Tag_Label、Tag_Key,取第一个存在的值。

**Validates: Requirements 8.5, 9.6, 9.7**

### Property 33: 搜索可见性

对于任意内容数据集、Principal 和关键词,搜索结果只含该 Principal 按 Visibility_Policy 可见的 Entry,且仅按 `zh` Language_Version 的内容匹配(仅在 `ja`/`en` 中出现的关键词不产生命中);对于任意为空或仅含空白字符的关键词,返回 400。

**Validates: Requirements 20.9, 20.10, 7.8, 7.9**

### Property 34: 预览转义与通用响应

对于任意含 `<`、`>`、`&`、`"`、`'` 的标题或描述,Preview_Injector 注入后的 HTML 中这五个字符均已转义,不能形成标签或属性注入;对于任意 `members`、`draft` 或不存在的 Slug,返回的 `index.html` 与不存在的 Slug 的响应逐字节相同,不含该 Entry 的任何标题、描述或封面信息。

**Validates: Requirements 22.1, 22.3, 22.4**

### Property 35: 登录统一失败与限速

对于任意用户名与密码组合,"用户不存在"与"密码错误"两种失败的状态码(401)和响应体完全相同;对于任意来源 IP,当其请求数超过限速配置(默认每分钟 10 次)后,后续请求返回 429,即使凭据正确。

**Validates: Requirements 3.2, 3.3, 3.4**

### Property 36: 密码策略与哈希

对于任意短于最小长度(默认 12)的密码,User_CLI 创建用户或修改密码被拒绝、以非零退出码结束且 users 表不变;对于任意被接受的密码,存储的是 Argon2id 哈希且校验通过、不含明文,并且任何响应、日志与错误信息中都不出现明文密码或密码哈希。

**Validates: Requirements 2.5, 2.6, 2.8, 2.9**

### Property 37: 环境变量校验

对于任意非空的必需环境变量缺失子集,服务启动失败,输出的错误信息包含缺失变量的名称,且不含任何其他变量的值,也不使用默认密码或默认密钥。

**Validates: Requirements 27.14**

### Property 38: 仓库媒体检查

对于任意 `git ls-files` 文件列表,当列表中含有扩展名属于支持的图片或视频类型的文件时,检查命令以非零退出码结束并列出全部这些文件路径;不含媒体文件时以 0 退出。

**Validates: Requirements 17.2**

### Property 39: 批量发布遇错继续

对于任意 Entry 文件集合和任意失败子集,批量发布不会因某个文件失败而中止:所有未失败的文件都被处理,结束时汇总列出全部失败的文件与原因,并且只要存在失败项就以非零退出码结束。

**Validates: Requirements 14.5, 14.6**

---

## Error Handling

> 本文第 11 节(Error Handling and Observability)

### 11.1 错误模型

所有 `/api/**` 错误响应使用 RFC 7807 `application/problem+json`(Spring Boot 3 `ProblemDetail`),由 `common.GlobalExceptionHandler` 统一生成。字段固定为:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "occurredAt: expected YYYY-MM for precision=month",
  "instance": "/api/entries/<path>",
  "requestId": "01J...",
  "errors": [ { "field": "occurredAt", "message": "..." } ]
}
```

- `errors[].field` 只在 400 校验失败时出现,字段名使用请求体中的 JSON 路径(Req 5.8:错误信息指出具体字段名)。
- `detail` 只写校验原因,不回显密码、令牌、SQL、堆栈或配置值。
- `instance` 在 404 中**不使用**(见 11.2),在其他状态码中也只放路径模板,不放用户提交的 slug 之外的内容。

**状态码映射**(未列出的异常一律落入 500,日志记录完整堆栈,响应只含通用文案和 `requestId`):

| 状态码 | 触发条件 | 异常类型 / 来源 | 备注 |
|--------|---------|----------------|------|
| 400 | 校验失败:Slug、Tag_Key、Entry_Type、Visibility、语言码、Original_Language、缺少原文版本、`demo` URL、Occurred_At/精度、Media_ID/Uploaded_At/扩展名/bucket、公开 Entry 引用私有媒体、Cursor/`from`/`limit` 非法、搜索关键词为空、`members` 写入但 HTTPS 未声明 | `ValidationException`(含 `errors[]`)、`MethodArgumentTypeMismatch`、`HttpMessageNotReadable` | 写入类请求返回 400 前事务已回滚,已有数据不变(Req 13.5) |
| 401 | 写入/登录相关端点缺少或无效的 JWT/Publish_Token;登录凭据错误 | `AuthenticationException` | 登录失败体对"用户不存在/密码错误"逐字节相同(Req 3.2);读取端点遇到过期/无效 JWT 不返回 401,按 Visitor 处理(Req 3.7) |
| 403 | 凭据有效但权限不足(Member 写入、Publish_Token 调用 `/api/auth/*`);登录端点在 `SITE_HTTPS` 未声明为 true 时 | `AccessDeniedException`、`HttpsRequiredException` | 不用 403 表达"内容不可见"(见 404) |
| 404 | Slug 不存在、`draft`(非 Owner)、`members`(Visitor)、媒体不存在或不可见、未定义端点 | `NotFoundException`、`NoResourceFoundException` | 统一 404 体,见 11.2 |
| 405 | 已有路径但 HTTP 方法不符 | `HttpRequestMethodNotSupportedException` | 设计已接受与"未定义端点 404"的差异(见 3.3);响应带 `Allow` 头 |
| 409 | PUT 携带已存在 `media_id` 但 `bucket`、`ext` 或 `uploaded_at` 与既有记录不同 | `MediaImmutableConflictException` | 整个请求回滚(Property 30) |
| 413 | 请求体超过上限:宿主机 Nginx 与 Gateway 的 `client_max_body_size 5m` 先拦截;后端对 PUT 另设更严的默认 2 MB(可配置) | Nginx 直接返回,或 `MaxUploadSizeExceededException` | 正文是文本,2 MB 远大于任何合理的 Entry;后端上限不得大于 Nginx 的 5m |
| 429 | 登录超出每 IP 每分钟 10 次;Gateway 的 `limit_req`/`limit_conn` 超限 | `RateLimitExceededException`;Nginx `limit_req_status 429` | 登录先判 HTTPS 开关,再判限速,再校验凭据;凭据正确也返回 429(Req 3.4)。响应带 `Retry-After` |
| 503 | `/health` 数据库不可连接 | `/health` 专用 | 仅 `/health` 使用 503;其他数据库故障返回 500。预览端点从未成功读取过 `index.html` 时返回 502,由 Gateway `error_page` 回退到 SPA 外壳(见 6.1 第 6 点),不属于 503 |

**Gateway 自身产生的错误**(403 AI 爬虫、429 限速、404 内部端点、502/504 上游不可用)只返回状态码与极简文本体,不含 Nginx 版本号(`server_tokens off`,见 6.2)。`/api/` 的调用方(前端、CLI)必须只依据状态码处理这类响应,不假定响应体是 problem+json;前端的 API 层对非 JSON 响应回落为按状态码生成的通用错误。

### 11.2 统一 404 体

对 Visitor 而言,"不存在"与"存在但不可见"必须不可区分(Req 7.7、11.4、22.3,Property 18)。实现约束:

1. 全部走同一个工厂方法 `ProblemFactory.notFound()`,生成固定内容:`{"type":"about:blank","title":"Not Found","status":404}`。**不含** `detail`、`instance`、`errors`、`requestId` 之外的任何变量;不回显 slug、语言码、媒体 ID、查询参数。
2. 响应头也固定:`Content-Type: application/problem+json`、`Cache-Control: no-store`;不设置 `ETag`、`Last-Modified` 或随内容状态变化的头。
3. `requestId` 为随机值,逐次变化,因此"逐字节相同"的断言对**去除 `requestId` 字段之后的**规范化体成立;测试用例明确这一规范化步骤。为避免该字段成为区分信号,`requestId` 对存在与不存在的情况同样生成,不依赖是否命中数据。
4. 日志中可以记录真实原因(例如 `entry hidden: members`)与 slug,但只写入服务器日志,不进入响应。日志只对 Owner 可见(见 11.3)。
5. Preview_Injector 对 `members`/`draft`/不存在 Slug 返回同一份通用 `index.html`(Property 34),`GET /api/media/...` 的签名链接端点同样使用 `notFound()`。

### 11.3 日志规则

**格式**:后端使用 Logback + JSON 单行结构化日志输出到 stdout(`logstash-logback-encoder`),字段:`ts`(UTC ISO-8601)、`level`、`logger`、`msg`、`requestId`、`clientIp`、`method`、`path`(不含查询字符串)、`status`、`durationMs`、`principal`(`visitor`/`member`/`owner`/`publish-token`,不记用户名之外的凭据信息)。容器日志由 Docker `json-file` 驱动按 10 MB × 3 轮转(见 7.2),没有额外日志文件需要维护。

**request id**:Gateway 为每个请求生成 `$request_id` 并以 `X-Request-Id` 传给后端;后端 `RequestIdFilter` 采用该值(缺失时自行生成 ULID),写入 MDC 和响应头 `X-Request-Id`。后端**不信任**客户端自带的同名头(Gateway 先覆盖),并校验格式 `[A-Za-z0-9-]{8,64}`,不合规则丢弃重新生成,防止日志注入。

**真实客户端 IP**:`ClientIpFilter` 的规则见 2.3 与威胁 T5:只有当 TCP 对端属于 compose 可信子网(Gateway)时,才采用 `X-Real-IP`;否则使用 `remoteAddr`。`clientIp` 字段与登录限速使用同一个值。

**禁止出现在日志(包括 DEBUG、异常消息、MDC)中的内容**:

| 类别 | 例子 |
|------|------|
| 密码与哈希 | 登录请求的 `password`、`users.password_hash`、User_CLI 读取的口令 |
| 令牌 | `Authorization` 头、JWT、Publish_Token(含 `lrs_` 前缀值与其 SHA-256) |
| 签名链接 | 私有 bucket 的 Signed_URL(含查询串中的签名参数)、OSS AccessKey/Secret |
| 环境配置值 | `.env` 中的任何值(`JWT_SECRET`、`MYSQL_*`、`OSS_SIGNER_*`) |
| 请求/响应体 | 不记录登录请求体;PUT 请求体只记录 slug 与 `content_hash`,不记录正文 |

实现手段:(1)日志中只记 `path` 不记查询串(Signed_URL 的签名在查询串里);(2)`Authorization`、`Cookie` 头不进入访问日志;(3)`@ConfigurationProperties` 的 `toString()` 对敏感字段输出 `****`,并在启动时只打印**缺失变量的名称**而非值(Req 27.14,Property 37);(4)Logback 配置一个兜底 `MaskingConverter`,把形如 `lrs_[A-Za-z0-9]+`、`eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+`(JWT)、`Signature=[^&\s]+`、`password[=:]\S+` 的片段替换为 `[REDACTED]`。该兜底只是第二道防线,不能替代前面三条。Property 36 的"日志与错误信息不含明文密码/哈希"以此为测试对象。

### 11.4 `/health` 行为

- `GET /health` 无需认证,只检查数据库连通性(`SELECT 1`,超时 2 秒,使用独立的短超时连接检查,不占用业务连接池的排队)。
- 数据库可连接 → `200 {"status":"UP"}`;不可连接或超时 → `503 {"status":"DOWN"}`。**响应体只有这一个字段**,不含版本、构建号、连接串、磁盘或内存信息(Req 24.9)。`Cache-Control: no-store`。
- `/health` **不**检查对象存储或云端备份,避免云服务抖动使部署误回滚。
- Docker `healthcheck`、`deploy.sh` 与 `healthcheck.sh` 都经由这个端点;`deploy.sh` 同时要求 `GET /` 返回 200(见 7.4),以覆盖 Gateway 与 Frontend。
- `/health` 在 Gateway 中与 `/api/` 共用通用限速(6.2:`limit_req general burst=20`),部署的 2 秒轮询远低于该阈值。响应体不含内部信息(威胁 T20),因此对公网可见是可接受的。

### 11.5 面向一个人的最小可观测性

不引入 Prometheus、Grafana、ELK 或任何常驻监控服务(4G 内存预算和一人维护的约束,见 7.6)。

| 手段 | 内容 |
|------|------|
| 结构化日志 | 11.3 的 JSON 日志;排查用 `docker compose logs --tail=200 backend`,按 `requestId` 用 `grep` 串联 Gateway 与后端 |
| 容器状态 | `docker compose ps` 与 compose `healthcheck`;`restart: unless-stopped` 处理进程崩溃 |
| `healthcheck.sh` | `deploy/scripts/healthcheck.sh`:一次性输出 `/health`、`/`、容器状态、`df -h`、`free -m`、最近一次备份时间与大小;全部通过返回 0,否则非 0 并指出失败项。AI_Assistant 的只读诊断可直接运行它(只读命令,见 8.1) |
| 可选外部拨测 | Owner 可以在 UptimeRobot、Better Stack 等免费服务上对公开 `https://<站点>/health` 配一个 5 分钟间隔的 HTTP 拨测并接收邮件/IM。**可选,不是系统组成部分**;`/health` 响应只含 `{"status":"UP"}`,可经宿主机 Nginx 对公网拨测,也可改为拨测首页 `/`(拨测 `/` 能同时覆盖 Gateway 与 Frontend,但不覆盖数据库) |
| 备份告警 | 备份脚本失败时写 `/var/log/lr/backup.log` 并非 0 退出;`healthcheck.sh` 报告"最近一次成功备份距今超过 36 小时"为失败项(见 13 节 N3 的磁盘告警) |

### 11.6 CLI、部署与备份脚本的失败行为

统一约束(Req 15.16、27.8、28.7-28.9、30.3):**任何失败都以非 0 退出码结束并在 stderr 输出原因;脚本重复执行得到相同的最终状态;没有任何脚本删除已有备份。**

| 组件 | 失败场景 | 行为 | 退出码 |
|------|---------|------|--------|
| `lr media upload` | 某文件上传/剥离/复检失败 | 不改该引用,继续其余文件,结束时汇总失败路径与原因 | 非 0 |
| `lr publish`(单文件) | Frontmatter 非法、本地路径引用未上传、内部链接不存在、后端 4xx/5xx、网络错误、凭据缺失 | 不调用 API(预检失败时)或报告后端返回的 `errors[].field`;输出文件名、行号、字段名(Req 16.2) | 非 0 |
| `lr publish --all` | 部分文件失败 | 继续处理其余文件,结束时列出全部失败文件与原因(Property 39) | 非 0 |
| `lr publish` | 存在未推送到 Content_Repo_Remote 的提交 | 仅输出提示 | **不改变**退出码(Req 30.7) |
| `lr media verify` | 发现"有对象无记录/有记录无对象" | 只报告,只读 | 差异不改变退出码;命令自身出错才非 0(见 5.6) |
| `lr check`(仓库媒体检查) | 仓库含图片/视频 | 列出全部路径 | 非 0(Property 38) |
| User_CLI | 用户名已存在/不存在、角色非法、密码过短 | `users` 表不变,不打印口令/哈希 | 非 0 |
| 后端启动 | 必需环境变量缺失 | 启动失败,只列变量名(Property 37) | 非 0 |
| `deploy.sh` | `pull` 失败 | 不触碰运行中的容器 | 非 0 |
| `deploy.sh` | 健康轮询 60 秒超时 | 自动回滚到 previous 并再次校验,**无论回滚成败**都输出 `docker compose logs --tail=100` | 非 0 |
| `rollback.sh` | 目标 tag 在 ghcr.io 不存在 | 立即失败,运行版本不变 | 非 0 |
| `backup.sh` | 导出/`gzip -t`/大小为 0/上传任一步失败 | 写 `backup.log`;**不删除任何已有本地或云端备份**;不上传未通过校验的文件 | 非 0 |
| `restore.sh` | 目标库非空;`.sha256` 不匹配;`gzip -t` 失败 | 拒绝导入,不改库 | 非 0 |
| CI | 构建或镜像推送失败 | 工作流失败,**不连接** Prod_Server(Req 27.7) | 失败 |

**向 Owner 暴露失败的方式**:CI 失败由 GitHub 邮件通知;`deploy.sh` 的回滚由 CI 日志与非 0 状态呈现;备份失败只写本地日志,由 `healthcheck.sh` 的"备份新鲜度"检查和可选的外部拨测发现。**接受的取舍**:没有主动推送的告警通道,一个人维护的站点依赖 Owner 周期性运行 `healthcheck.sh`(runbook 中给出周检清单,见 8.3)。

---

## Testing Strategy

> 本文第 12 节

### 12.1 总体思路:双轨测试

- **属性测试(PBT)**:覆盖第 10 节的 39 条 Correctness Properties,每条属性实现为**单个**属性测试,至少 100 次迭代,注释标签格式 `Feature: life-record-site, Property N: <名称>`。库不自行实现:Java 用 **jqwik**,前端纯函数用 **fast-check**。
- **单元/示例测试**:具体例子、边界、集成点与错误路径。属性测试已覆盖的输入空间不再堆示例,单元测试只补充:代表性样例(如 `2023-02-30`、`2024-02-29`)、固定回归用例、一两个端到端的"黄金"样例。
- **集成与冒烟测试**:基础设施、Nginx 配置、CI 路径过滤、备份恢复、UI 外观等**不随输入变化**的需求(第 10 节开头已说明)用 1-3 个例子验证,不做属性测试。
- 外部服务(OSS、七牛)只在 `MediaStorage` 接口后以假实现替身测试,**不对真实云存储跑属性测试**(成本高,且验证的是云服务而不是本系统)。

### 12.2 后端测试(`backend/core`、`backend/app`)

| 层 | 工具 | 内容 |
|----|------|------|
| `backend/core` 单元与属性 | JUnit 5、jqwik、AssertJ | 纯 Java,无 Spring、无数据库:`Slug`、`OccurredAt`、`Ulid`、`StorageKey`、`CursorCodec`、`Visibility`、`EntryValidator`、`FrontmatterParser`/`PrettyPrinter`、`MediaRefRewriter`。运行以秒计 |
| `backend/app` 切片测试 | Spring Boot Test、`@WebMvcTest`、Mockito | 控制器参数绑定、`GlobalExceptionHandler` 的状态码映射(11.1 整张表逐行一个示例)、统一 404 体(去除 `requestId` 后逐字节比较)、`ClientIpFilter` 的可信/不可信对端 |
| `backend/app` 集成测试 | **Testcontainers MySQL 8**(与生产同版本,单例容器在测试类间复用)、Flyway 真实迁移、`@SpringBootTest` | Flyway 从空库迁移;MyBatis-Plus 映射与 `ascii_bin` 排序;Keyset 分页 SQL;`PUT` 事务与回滚;缓存失效;搜索 `LIKE` 转义;`MediaStorage` 用内存假实现(并断言接口**没有** delete 方法) |
| 契约检查 | springdoc、CI | 见 12.4 |
| 架构规则 | ArchUnit | 见 12.6 |

**数据库属性测试的约定**:使用单例 MySQL 容器,每次迭代前 `TRUNCATE` 业务表(`@BeforeTry`),迭代数保持 100(不降低),数据集生成器限制在几十条以内以控制耗时;预期整个后端 `mvn verify` 在 CI 上 5-8 分钟以内,超过则优先缩小生成器规模而不是减少迭代数。时钟通过可注入的 `Clock` 固定,使 Published_At、Signed_URL 有效期和限速窗口可断言(Property 20、29、35)。

### 12.3 CLI 测试(`cli/`)

JUnit 5 + jqwik。文件系统用 JUnit `@TempDir`;后端用 `MockWebServer`(OkHttp)或内存假实现;OSS 上传用假 `MediaStorage`。CLI 的属性测试不连接真实云存储或真实后端。EXIF 属性(Property 14)使用测试内合成的带 EXIF/GPS/XMP/IPTC 的 JPEG/PNG 字节流,剥离后用 `metadata-extractor` 复检,与实现使用的剥离代码路径分离。`git ls-files` 在 Property 38 中以字符串列表作为输入,不调用真实 git。

### 12.4 OpenAPI 契约检查

1. 后端集成测试 `OpenApiContractTest` 启动应用上下文,请求 `/v3/api-docs`(本地/测试 profile 启用),将结果规范化(键排序、缩进固定)后与仓库内 `backend/openapi.json` 逐字节比较。
2. CI 的 `test` job 在 `mvn verify` 之后再导出一次到工作区,并执行 `git diff --exit-code backend/openapi.json`;**漂移则 CI 失败**。修复方式只有一种:本地运行导出命令并把新的 `openapi.json` 与代码一起提交。
3. 前端 `npm run gen:api` 用 `openapi-typescript backend/openapi.json -o src/api/schema.d.ts` 重新生成,CI 再 `git diff --exit-code frontend/src/api/schema.d.ts`,保证前端类型与契约一致。
4. 契约变更是否向后兼容不做自动判断(单人维护,前后端同仓同发布);破坏性变更由代码评审人(即 Owner)自行判断。

### 12.5 前端测试(`frontend/`)

| 类型 | 工具 | 内容 |
|------|------|------|
| 纯函数 | Vitest + **fast-check**(`numRuns: 100`) | 日期显示格式化(Property 5)、Tag_Label 回退(Property 32 的前端部分)、`from` 参数构造、`media:`/`entry:` 链接改写 |
| 组件 | Vitest + `@vue/test-utils` + jsdom | `TimelineList`(IntersectionObserver 用 mock,覆盖加载更多、失败保留已加载项并重试、结束提示)、各 Entry_Type 的卡片、`DemoCard` 外链带 `target="_blank"` 与 `rel="noopener noreferrer"`、图片点击打开大图、"暂无该语言版本"提示、`MarkdownView` 对 `<script>` 的净化、主题切换与首次访问按 `prefers-color-scheme` 初始化 |
| 路由 | Vitest + `vue-router`(`createMemoryHistory`) | `/:lang(zh|ja|en)/posts/:slug` 命中;非法 `lang`、未知路径与 404 响应都落到 `NotFoundView`;日期跳转丢弃旧游标 |
| API 层 | Vitest + `msw` | 对 problem+json、Gateway 的非 JSON 429/403/502 响应的错误映射(11.1) |
| 静态检查 | ESLint、`vue-tsc` | `components/**` 不得引入 `@/api/**`、`@/stores/**`、不得使用 `fetch`/`axios`(Req 21.4);组件样式不硬编码颜色(Req 21.3 的 lint 规则,禁止十六进制颜色字面量) |

**不做**:像素级视觉回归、像素截图对比。UI 外观(极简、深色模式观感、响应式 360/768/1280 视口)以"一组示例组件测试断言无横向溢出所依赖的类名 + Owner 人工检查"覆盖,不引入 Playwright 视觉回归(见 12.9)。

### 12.6 ArchUnit 规则(`backend/app/src/test`)

| # | 规则 | 保护的需求 |
|---|------|-----------|
| A1 | 只有 `content.query`、`search`、`feed`、`preview`、`media` 包内的类可以依赖读取 `entries` 的 Mapper;其余包(含各 Controller)不得直接依赖这些 Mapper | Req 7.5(Visibility_Policy 是唯一判定入口) |
| A2 | 上述包中读取内容的查询类必须经过 `VisibilityPolicy`(依赖其 `visitorFilter()`/`canView()`) | Req 7.5 |
| A3 | `backend/core` 不得依赖 `org.springframework..`、`com.baomidou..`、`javax/jakarta.servlet..` | `core` 保持纯 Java,可被 CLI 复用(3.1) |
| A4 | `MediaStorage` 接口及其所有实现不得声明名称含 `delete`/`remove` 的公共方法;后端代码不得依赖云 SDK 的删除类 | Req 10.14 |
| A5 | Controller 只依赖 Service,不依赖 Mapper;`common` 不依赖任何功能包 | 分层与无环 |
| A6 | 功能包(`auth`、`content`、`media`、`search`、`feed`、`preview`、`health`、`usercli`)之间无循环依赖 | 模块化单体的可维护性 |
| A7 | 除 `usercli` 外,没有类依赖 `usercli`;`usercli` 仅在 profile `usercli` 下装配 | Req 1.3(无注册端点)、Req 2 |
| A8 | `app` 不依赖 `cli` 模块 | 单向依赖 |

### 12.7 属性 → 测试位置映射

下表把第 10 节 39 条属性映射到具体测试。同一属性只有**一个**属性测试,位置栏指出该测试存放的模块。"DB"表示使用 Testcontainers MySQL。

| 属性范围 | 主题 | 测试位置 | 框架 / 说明 |
|----------|------|----------|-------------|
| P1 | Slug 与 Tag_Key 校验 | `backend/core` `SlugPropertyTest` | jqwik;端点 400 与"数据不变"另有 `app` 集成示例各 1-2 个 |
| P2 | 文件名与语言后缀解析 | `cli` `FileNamePropertyTest` | jqwik |
| P3、P4 | Occurred_At 规范化 / 拒绝非法 | `backend/core` `OccurredAtPropertyTest` | jqwik;P4 的"写入返回 400 且数据不变"部分由 `app` 示例测试补充 |
| P5 | 显示精度 | `frontend/tests/unit/formatDate.spec.ts` | fast-check;API 响应字符串格式部分在 `app` 示例测试中断言 |
| P6、P7、P8 | ULID/Uploaded_At 一致性、Storage_Key、URL 组合 | `backend/core` `MediaIdentityPropertyTest` | jqwik;P6 中"写入 400"由 `app` 示例补充 |
| P9 | Payload 校验 | `backend/app` `EntryPayloadValidationPropertyTest` | jqwik + DB(断言已有数据不变) |
| P10 | Markdown round-trip | `backend/core` `MarkdownRoundTripPropertyTest` | jqwik,生成器含多语言、媒体引用、含特殊字符的正文与 YAML |
| P11、P12 | 最小写回、已含 Media_ID 的引用被跳过 | `cli` `MediaRefRewriterPropertyTest` | jqwik + `@TempDir` |
| P13 | 发布前置检查 | `cli` `PublishPrecheckPropertyTest`;后端 400(公开引用私有媒体)在 `app` 示例 | jqwik |
| P14 | EXIF 剥离 | `cli` `ExifStripPropertyTest` | jqwik,合成图片生成器 |
| P15 | Visibility 真值表 | `backend/core` `VisibilityPolicyPropertyTest` | jqwik,枚举 + 未识别值,对照参考真值表 |
| P16、P17 | 过滤查询、RSS/sitemap 强制 Visitor | `backend/app` `VisibilityQueryPropertyTest` | jqwik + DB |
| P18、P19 | 不可见等同不存在、私有媒体不泄露 | `backend/app` `NotFoundIndistinguishableTest`、`PrivateMediaLeakPropertyTest` | jqwik + DB;比较前去除 `requestId` |
| P20 | Signed_URL 签发与有效期 | `backend/app` `SignedUrlPropertyTest` | jqwik,固定 `Clock` 与假 `MediaStorage` |
| P21 | 缓存隔离与失效 | `backend/app` `CacheIsolationPropertyTest` | jqwik 操作序列 + DB |
| P22、P23 | Timeline 完整性、全序与重建后顺序稳定 | `backend/app` `TimelinePagingPropertyTest` | jqwik + DB;生成器必须包含大量相同 `occurred_at` 的数据集 |
| P24 | Cursor 往返与非法拒绝 | `backend/core` `CursorCodecPropertyTest`(往返);`app` `TimelineParamValidationTest`(400) | jqwik |
| P25、P26 | 起始日期上界、limit 截断 | `backend/app` `TimelineFromLimitPropertyTest` | jqwik + DB |
| P27 | PUT/DELETE 模型测试 | `backend/app` `EntryModelBasedTest` | jqwik 有状态测试(Action 序列)对照内存模型 + DB |
| P28、P29 | PUT 幂等、Published_At 状态机 | `backend/app` `EntryIdempotencePropertyTest`、`PublishedAtStateMachineTest` | jqwik + DB + 固定 `Clock` |
| P30 | PUT 原子性与 409 | `backend/app` `PutAtomicityPropertyTest` | jqwik + DB;故障注入用测试专用 Mapper 装饰器在事务中途抛错 |
| P31 | 重建等价 | `backend/app` `RebuildEquivalencePropertyTest` | jqwik + DB;先发布,清库,再用 `core` 的批量发布逻辑重发布 |
| P32 | 语言与 Tag_Label 回退 | 后端回退:`backend/app` `LanguageFallbackPropertyTest`;Tag_Label 回退:`frontend` `tagLabel.spec.ts` | jqwik / fast-check |
| P33 | 搜索可见性 | `backend/app` `SearchVisibilityPropertyTest` | jqwik + DB |
| P34 | 预览转义与通用响应 | `backend/app` `PreviewInjectorPropertyTest` | jqwik;`IndexHtmlProvider` 用固定字符串替身 |
| P35 | 登录统一失败与限速 | `backend/app` `LoginPropertyTest` | jqwik + `MockMvc` + 固定 `Clock` |
| P36 | 密码策略与哈希 | `backend/app` `UserCliPasswordPropertyTest` | jqwik + DB;捕获 stdout/stderr/日志追加器,断言无明文与哈希 |
| P37 | 环境变量校验 | `backend/app` `EnvValidationPropertyTest` | jqwik,子集生成;用 `ApplicationContextRunner`,断言错误信息只含变量名 |
| P38 | 仓库媒体检查 | `cli` `RepoMediaCheckPropertyTest` | jqwik,输入为 `git ls-files` 文本 |
| P39 | 批量发布遇错继续 | `cli` `BulkPublishPropertyTest` | jqwik,后端替身随机失败子集 |

### 12.8 冒烟测试(本地 compose 栈)

脚本 `deploy/tests/smoke.sh`(bash,依赖 `curl`),对 `docker-compose.local.yml` 启动的完整栈(Backend、MySQL、Gateway、Frontend)运行。它验证**配置接线**,不重复属性测试的逻辑:

| # | 检查 | 期望 | 对应需求 |
|---|------|------|---------|
| S1 | `GET /health`、`GET /` | 200 | Req 24.8、31.6 |
| S2 | **真实客户端 IP**:从同一来源连续发 12 次错误登录,每次带不同的伪造 `X-Forwarded-For: 203.0.113.<n>` | 第 11 次起 429;伪造的头不能重置限速;后端日志中的 `clientIp` 是 TCP 对端而不是伪造值 | Req 3.3-3.5、23.6(威胁 T5) |
| S3 | `GET /robots.txt`,先用同一来源连续猛发 50 个请求耗尽限速,再带 `User-Agent: GPTBot` 请求 | 200,内容含对 GPTBot 等的 Disallow 与 sitemap 地址;**不受限速与 UA 过滤影响** | Req 23.1-23.3 |
| S4 | `GET /` 带 `User-Agent: ClaudeBot`、`CCBot`、`Bytespider`、`gptbot`(小写) | 403 | Req 23.4 |
| S5 | `GET /` 带 `User-Agent: Googlebot`、`Baiduspider`、`bingbot` | 200 | Req 23.8 |
| S6 | 向 `/api/timeline` 并发超限(`limit_req`/`limit_conn`) | 429 而非 503 | Req 23.6-23.7 |
| S7 | `GET /api-docs`、`GET /preview/zh/x` | 404 | 威胁 T20 |
| S8 | 登录并发布一个 `members` Entry 与一个 `public` Entry:Visitor 请求 `members` Entry 详情、`/zh/posts/<该 slug>` 预览与一个不存在 slug 的同类请求 | 响应(去除 `requestId`)一致,404 | Req 7.7、22.3 |
| S9 | 发布一个 `public` Entry 后请求 `/zh/posts/<slug>` | HTML 含注入的 `<title>` 与 `og:title`,且不含正文 | Req 22.1 |
| S10 | `SITE_HTTPS` 未设置时重启后端 | 登录返回 403 | Req 4.2 |
| S11 | 缺少必需环境变量启动后端 | 容器退出,日志列出缺失变量名 | Req 27.14 |
| S12 | 公开 Entry 的 RSS 与 sitemap | 不含 `members` Entry 的 URL | Req 23.9 |

**备份与恢复演练**不属于自动冒烟:按 7.5 的演练步骤手工执行一次(上线前至少一次,Req 30.5),把日期与结果写入 runbook。

### 12.9 测试在哪里运行

| 阶段 | 内容 | 位置 |
|------|------|------|
| 本地开发 | `mvn -B test`(core、cli、app 单元与属性,集成测试需 Docker)、`npm run test`、`npm run lint` | Owner 本机 |
| CI `test` job(所有变更都运行,不构建镜像、不部署,见 7.3) | `mvn -B verify`(含 Testcontainers MySQL、ArchUnit、jqwik)、前端 lint + Vitest + build、导出 `openapi.json` 并 `git diff --exit-code`、`openapi-typescript` 重新生成并 `git diff --exit-code` | GitHub Actions runner(自带 Docker) |
| CI 冒烟 **[默认]** | 当变更涉及 `backend/`、`frontend/`、`deploy/` 时,在 runner 上 `docker compose -f deploy/docker-compose.local.yml up -d --build`,等待 `/health` 后运行 `deploy/tests/smoke.sh`,再 `down -v`(仅作用于 runner 的临时环境,不连接 Prod_Server)。若耗时过长,可降为只在本地、首次上线前和修改 `deploy/nginx` 时手工运行 | GitHub Actions runner |
| 部署后 | `deploy.sh` 的 `/health` 与 `/` 轮询(7.4);**不在生产上运行会写数据的冒烟测试** | Prod_Server |

### 12.10 有意不测试的内容

- **云存储服务本身**:OSS/七牛的 Referer 防盗链、Signed_URL 在真实云端的验证、CDN 缓存行为。这些由 Owner 在上线前用真实 bucket 手工验证一次(见 13 节 OQ-8、OQ-6),不进入自动化。自动测试只验证本系统生成的签名参数与有效期(Property 20)。
- **真实 TLS、宿主机 Nginx 与证书续期**:属于既有服务器配置,按 2.3 的只读核查与上线冒烟验证。
- **Kiro hook 的真实交互行为**:`ask` 确认是否超时(13 节 N2)无法在 CI 中自动测试,只在本机手工验证一次;hook 脚本自身的匹配规则(哪些命令触发 ask、哪些被拒绝)可以用示例输入做脚本级单元测试。
- **性能与负载**:不做压力测试;3Mbps 带宽与 4G 内存的约束由内存预算(7.6)和限速配置保证,上线后用 `healthcheck.sh` 观察。
- **视觉回归与跨浏览器兼容矩阵**:Owner 手工在 360/768/1280 视口与深色模式下检查一遍。
- **"不可见 = 不存在"的响应时间差异**:威胁表已接受为微小差异,不测。
- **翻译质量**:服务端不含翻译(Req 9.13),内容翻译质量由 Owner 在本地负责。
- **对象存储清理**:没有自动清理流程,因此没有对应测试(Req 10.14-10.15);只测接口上不存在删除方法(ArchUnit A4)。
- **推送 Content_Repo 触发发布**:本期不实施(Req 27.17)。

---

## 13. 开放项与推荐默认值

本节汇总设计阶段新增的待确认项(N1-N3)、第 1-9 节与第 11-12 节引入的新默认值,以及需求文档中仍开放的问题(OQ-3、OQ-5、OQ-6、OQ-8)的推荐默认值。所有默认值都可以通过配置或后续修改调整,Owner 不回答也不阻塞实施。OQ-9(搜索实现方式)已在 4.2 中定为"`LIKE` 起步、必要时换 FULLTEXT ngram",此处不重复。

### 13.1 设计阶段新增待确认项

#### N1:公开视频的元数据剥离(ffmpeg)

- **背景**:Req 12.1 只要求剥离公开**图片**的 EXIF。公开视频的容器元数据(如 MP4 的 `©xyz` 位置信息、拍摄设备)同样可能泄露位置,但需求未要求。
- **默认**:CLI 检测到本机有 `ffmpeg` 时,对公开视频执行 `ffmpeg -i in -map 0 -c copy -map_metadata -1 out`(不重新编码,无损、很快)后再上传;**未安装 `ffmpeg` 时输出警告并继续上传,不阻断**(见 5.4)。私有视频不处理。
- **残余风险**:未装 ffmpeg 时公开视频可能带位置信息。Owner 在发布含视频的内容前自行确认;runbook 的发布检查清单列出该项。
- **何时回头**:若 Owner 希望"公开视频必须剥离,否则中止",把 CLI 配置项 `video.strip-metadata` 从 `warn` 改为 `required`,不需要改后端。

#### N2:Kiro `ask` 确认是否会在 60 秒后超时

- **背景**:Req 29.8 要求"Owner 拒绝或 60 秒内未响应则阻止命令"。8.2 的 hook 使用 `permissionDecision: "ask"`,但设计阶段**没有核实**该机制是否支持超时,也没有核实"无人响应"时命令是被放行还是被挂起。
- **默认**:把"无应答"视为拒绝。实现上不依赖 `ask` 的超时能力:hook 对 `yookeii-prod`/`ssh`/`scp`/`sftp` 命令返回 `ask`;若确认其不会自动超时,则 Owner 不响应时命令保持在等待状态,**从不自动执行**,效果等同于阻止,满足"未获得确认不执行"的安全意图,但不满足"60 秒"这一字面时限。
- **实施前必须验证**(在本机,不连接服务器):用一个无害命令(如 `echo yookeii-prod`)触发该 hook,分别测试:(a) 点击拒绝;(b) 不响应超过 60 秒。记录结果到 runbook。
  - 若 Kiro 支持 hook 超时配置:设为 60 秒,超时按拒绝处理。
  - 若不支持:在 runbook 中把 Req 29.8 的实现写成"未确认则不执行(无自动超时)",并向 Owner 提示该差异;如果 Owner 要求严格的 60 秒语义,改用 `command` 型 hook 自行实现(读取 stdin 的命令,调用本机弹窗/脚本等待 60 秒,超时 `exit 2` 阻止)。
- **注意**:无论哪种结果,hook 只是护栏而不是安全边界(见 8.2)。真正的边界是 AI 不持有私钥且不读取 `.env`。

#### N3:本地备份的磁盘空间告警

- **背景**:Req 28.9 禁止脚本删除备份,Req 30.4 把保留周期交给云端生命周期规则,所以服务器本地备份会无限增长(见威胁 T19)。
- **默认**:`backup.sh` 在每次运行开始前检查备份目录所在分区的使用率,**超过 80% 时在 `backup.log` 与 stderr 写 WARN**(备份本身仍继续,退出码不因此变化);`healthcheck.sh` 在磁盘使用率超过 80% 时把"磁盘"列为失败项。**脚本不会自动清理任何文件**;清理本地旧备份是 Owner 的手工操作,且清理前确认云端已有对应备份。
- **阈值**:80% 为默认值,可通过 `BACKUP_DISK_WARN_PERCENT` 配置。若磁盘使用率达到 95% 以上,备份脚本**拒绝运行并以非 0 退出**(避免写满磁盘影响 MySQL),该阈值同样可配置。

### 13.2 第 1-9 节与第 11-12 节新增的默认值

这些是设计阶段为填补需求空白而选择的默认值,需求文档没有明确规定,因此在此集中列出,便于 Owner 一次性评审。

| # | 默认值 | 位置 | 理由 / 影响 |
|---|--------|------|------------|
| ND1 | **Media_ID 与 Uploaded_At 一致性检查**:后端校验 ULID 内嵌毫秒时间戳截断到秒后等于 `uploadedAt`,不一致返回 400 | 5.1 | 使 Req 10.5 的"互为冗余记录"可被检查;若 Owner 日后需要导入旧媒体且 ID 与时间不一致,需要放宽该检查 |
| ND2 | **计数为 0 的 Tag 不出现在 Tag 列表中**(按当前 Principal 可见集合计数) | 3.3 | 避免 Visitor 通过"存在但计数为 0"推断出 `members`/`draft` Entry 的 Tag |
| ND3 | **预览描述回退**:Entry 的 `summary` 为空时,取该语言正文的前 160 个字符(压缩空白、去除 Markdown 标记字符);注入时再统一截断到 200 字符、标题 120 字符 | 6.1 | 链接分享预览总有描述;只注入标题与描述,不注入正文 |
| ND4 | **`index.html` 占位标记 `<!--LR_HEAD-->`**:位于 `<head>` 内,静态 `index.html` 不含 `<title>`;后端以字符串替换注入 | 6.1 | 无需 HTML 解析;标记缺失时构建应失败(前端构建后检查,见下方说明) |
| ND5 | **回滚使用成对 tag**:`rollback.sh` 的回滚目标取自 `state/history.log` 中成对的 backend/frontend tag,而不是单个 SHA | 7.4 | 路径过滤使某个 SHA 可能只存在其中一个镜像的标签 |
| ND6 | **后端对 PUT 请求体上限默认 2 MB**(宿主机 Nginx 与 Gateway 为 5m) | 11.1 | 文本内容足够;可配置,且不得超过 Nginx 的限制 |
| ND7 | **备份新鲜度告警**:`healthcheck.sh` 在最近一次成功备份距今超过 36 小时时报告失败 | 11.5 | 每日备份有 12 小时容差;可配置 |
| ND8 | **CI 在 `backend/`、`frontend/`、`deploy/` 变更时在 runner 上跑本地 compose 冒烟**;耗时过长时可降为手工运行 | 12.9 | 在不连接生产的前提下验证 Gateway 接线;可调整 |
| ND9 | **统一 404 的幂等性比较**去除 `requestId` 后逐字节相同 | 11.2 | `requestId` 逐次变化是排障需要;对存在与不存在的情况同样生成,不构成区分信号 |

**ND4 补充**:前端构建完成后,CI 应检查产物 `index.html` 中恰好出现一次 `<!--LR_HEAD-->`,缺失则构建失败,避免预览功能静默失效。

### 13.3 仍开放的需求问题与推荐默认值

| 编号 | 需求中的问题 | 推荐默认值 | 如果不同意 |
|------|-------------|-----------|-----------|
| **OQ-3** | Entry_Type 清单、Frontmatter 字段表、媒体在 Markdown 中的引用写法、`media upload` 写回位置、未指定状态时的默认值 | 采用 **3.5 节给出的 Frontmatter 方案**:五种 Entry_Type 不增加;`.zh.md` 承载全部非语言字段,`.ja.md`/`.en.md` 只承载翻译字段;正文中写 `media:<ULID>` 与 `entry:<slug>`;`media upload` 在 Frontmatter 的 `media:` 区块追加条目;未指定 `status` 时按 `draft`(Req 5.9) | 只影响 `core` 的 `FrontmatterParser`、`MediaRefRewriter` 与 CLI,后端 API 不变;改字段名成本低 |
| **OQ-5** | Timeline 视觉与"跳转到日期"控件 | **极简竖线时间线**:左侧一条细竖线,每个 Entry 一个小圆点,日期按精度显示在卡片顶部;不按年月分组;跳转控件为一个简单的**年/月选择器**(下拉选择年份与月份,选定后以 `from=YYYY-MM` 重新请求,"回到最新"按钮清除 `from`);移动端折叠为一个按钮 | 只改前端组件;Timeline API 的请求/响应结构不变(Req 18.10) |
| **OQ-6** | 云存储提供者与 CDN | 默认**阿里云 OSS**(公开 bucket + 私有 bucket 同厂商,CDN 使用阿里云 CDN 或直接使用 OSS 自定义域名),**七牛云作为备选**;`MediaStorage` 接口保持可替换(5.2)。国内备案域名与国内访问速度是主要考虑 | 换提供者只需实现 `MediaStorage` 与 CLI 的上传适配器,数据库不变(Media_Domain 在配置里,Req 10.9) |
| **OQ-8** | 防盗链是否允许空 Referer;公开 Entry 引用私有媒体是报错还是警告 | **允许空 Referer**(否则直接打开图片链接和部分 App 内置浏览器会失败);**公开 Entry 引用私有媒体按错误处理**(后端 400 并指出 Media_ID,CLI 非 0 退出,Req 12.3)。**Owner 上线前用真实 bucket 实测**:在微信/浏览器地址栏直接打开、从站内页面打开、带伪造 Referer 访问,确认实际行为后再决定是否收紧 | 空 Referer 改为拒绝只改云存储控制台配置;"报错改警告"只改后端校验与 CLI,不改数据模型 |

### 13.4 实施前的只读服务器核查

在写任何部署脚本和 Nginx 配置之前,先按 **2.3 节「实施前必须运行的只读核查」** 的表逐项执行(只读,不修改服务器)。简要清单:

1. `ss -ltnp`:确认 80/443/8080/3306 由谁占用。
2. `nginx -T`:确认现有 HTTPS 是否由宿主机 Nginx 终止、证书路径、`client_max_body_size`、已有限速/`real_ip` 配置。
3. `certbot certificates` 与续期定时器:确认证书归属与到期日。
4. `docker ps -a`、`docker network ls`:确认没有占用 172.28.0.0/24 的网络。
5. `ufw status verbose` 与腾讯云安全组:确认 3306/8080 未对公网开放。
6. `free -m`、`df -h`:验证 7.6 的内存预算与磁盘余量。
7. `dig`、`curl -I`:确认站点前面是否有 CDN/WAF。

核查结果决定 2.3 中方案 A(宿主机 Nginx 前置)或方案 B(Gateway 接管 80/443)的取舍,并写入 runbook。AI_Assistant 执行这些命令时同样受 8.1/8.2 的约束:`ssh` 命令每次都由 PreToolUse hook 向 Owner 确认。

### 13.5 推荐实施顺序

每一步结束时应保持仓库可构建、CI 测试通过,后一步只依赖前面已完成的部分。

1. **仓库骨架**:`backend/`(含 `core`、`app`)、`frontend/`、`cli/`、`deploy/`、`.github/` 各一个最小可构建骨架;根 `pom.xml`、`.gitignore`、README、`.editorconfig`;CI `test` job 先跑空测试(Req 31.1)。
2. **核心库(`backend/core`)**:`Slug`、`OccurredAt`、`Ulid`、`StorageKey`、`Cursor`、`Visibility`、`EntryPayload`/`EntryValidator`、Frontmatter 解析/输出;随写随配 jqwik 属性测试(P1、P3、P4、P6-P8、P10、P15、P24)。这部分无外部依赖,最容易先做对。
3. **数据库与可见性**:Flyway 基线迁移(4.4)、MyBatis-Plus 映射、`VisibilityPolicy`、Keyset 分页、统一 404 与 problem+json、`/health`、ArchUnit 规则与 Testcontainers 基础设施。
4. **发布 API 与读取 API**:`PUT/DELETE /api/entries/{slug}`、Timeline、列表、详情、Tag、搜索、RSS、sitemap、媒体 URL 与 Signed_URL、登录与限速、User_CLI、缓存、预览注入器;补齐 P9、P16-P23、P25-P37 的后端属性测试与 `openapi.json` 契约检查。
5. **CLI**:`lr media upload`(含 EXIF 剥离与复检)、`lr publish`(单文件与 `--all`)、`lr media verify`、仓库媒体检查;补齐 P2、P11-P14、P38、P39;用本地 compose 栈端到端试发布。
6. **前端**:API 客户端与类型、路由与 i18n、Timeline、Entry 详情、Tag/搜索页、Markdown 渲染与净化、主题与响应式;补齐 P5 与 P32 的前端部分及组件/路由测试。
7. **Gateway 与本地 compose**:按 13.4 的核查结果确定方案 A/B;`gateway.conf`、`ai-bots.conf`、`robots.txt`、限速;`docker-compose.local.yml`;运行 `smoke.sh`(12.8)。
8. **CI/CD**:镜像构建、`dorny/paths-filter`、`deploy.sh`/`rollback.sh`、`state/` 文件;在服务器上放置 `.env`;首次部署并创建 Owner 账号(Req 31.4-31.6)。
9. **备份与恢复**:`backup.sh`、云端生命周期规则、`restore.sh --drill`;**上线前完成至少一次恢复演练**(Req 30.5);落实 N3 的磁盘告警。
10. **Runbook 与 AI 边界**:`.kiro/steering/runbook.md`、PreToolUse hook、验证 N2 的真实行为;把 OQ-8 的实测结果与恢复演练记录写入 runbook。
