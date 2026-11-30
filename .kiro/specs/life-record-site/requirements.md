# Requirements Document

> 状态:**初稿(待评审)**。仍未决的事项以「开放问题」形式列在文末,正文中用 `[OQ-n]` 标注其影响位置;已决定或已推迟的事项列在文末"已决定事项"一节。正文中的数值参数是已被 Owner 接受的配置默认值,日后可通过配置调整,不构成固定要求。

## Introduction

Life_Record_Site 是一个单一所有者(Owner)的个人"人生记录"网站:以时间为主轴(Timeline)记录一个人的文章、短笔记、照片/视频集、里程碑和 Demo 链接,而不仅是博客。网站需要运行数十年,由一人维护,部署在一台腾讯云 Ubuntu 24.04(4 核 4G 内存、3Mbps 带宽)服务器上。

本项目是一个全新(greenfield)项目,从空仓库开始,不考虑任何旧系统。技术与架构决定如下:

- 后端为 Java 21 + Spring Boot 3 **单体(模块化)** 应用,MyBatis-Plus + MySQL 8 + Flyway,不使用微服务、Spring Cloud、Redis(初期)。
- 前端为 Vue 3 + TypeScript + Vite + Vue Router 4 + Pinia + Tailwind 的 SPA,不引入重型 UI 组件库。前后端分离:前端通过 HTTP 调用后端 API。
- 代码采用单一代码仓库(monorepo),顶层目录为 `backend/`、`frontend/`、`cli/`、`deploy/`、`.github/`。Markdown 内容保存在另一个独立的私有仓库。
- 部署通过 GitHub Actions 构建镜像并推送到 ghcr.io,再经 SSH 在服务器上拉取镜像并启动;服务器不编译代码,不保存源代码和 Git 凭据。
- 内容的事实来源(Source of Truth)是 Owner 本地私有 Git 仓库中的 Markdown 文件;服务器数据库只是可重建的索引。站内不提供编辑器。
- 媒体文件只存放在第三方云存储,服务器只保存引用,浏览器直连云存储/CDN。
- 每个媒体在上传时获得一个 ULID 作为随机唯一 ID,并同时记录精确到秒的上传时间;对象存储 key 由该 ID 和上传时间派生且不含原始文件名;不按文件内容识别或去重。媒体 ID 和元数据写回 Markdown,使 Markdown 仍是唯一事实来源。
- 站点支持中文、日文、英文三种界面语言;每个条目的原文为中文,日文和英文版本由 Owner 在本地翻译(可借助 AI 工具)后作为普通语言版本一同发布,服务端不含任何 AI/LLM 或翻译模块。
- 公开内容欢迎搜索引擎收录,但拒绝 AI 训练爬虫并限制恶意抓取。
- 生产服务器的日常部署由 CI 完成;AI 助手(Kiro)默认只做只读诊断,写入或破坏性操作需要备份和 Owner 逐条确认。
- 当前 SSH 使用 root 账号,这是已接受的风险(见 Requirement 28)。

### 不在范围内(Out of Scope)

评论、用户自助注册、聊天、通知、邮件服务、站内编辑器/管理后台 UI、服务端 AI/LLM、微服务与服务注册中心、Redis(初期)、会员邀请与会员管理功能、Tag 管理端点、SSR/Nuxt(延后)、按文件内容哈希识别或去重媒体、自动删除对象存储中的文件、任何旧系统及其数据(不考虑)、由 Content_Repo 推送触发的内容发布工作流(首次上线之后再考虑的未来选项)。

### 已知环境事实

- 现有生产服务器及其站点域名已完成备案,并且已经配置 HTTPS(TLS)。因此登录和 `members` 内容可以启用,不存在仅 HTTP 的过渡期。
- 现有 HTTPS 很可能由服务器主机上的 Nginx 终止,位于容器之前;这只是推测,尚未核实。
- 新的 Nginx_Gateway 如何与现有 HTTPS 配置共存(证书归属、80/443 端口归属、真实客户端 IP 的传递、限流与 User-Agent 过滤放在哪一层),属于设计问题,在 design.md 中确定。Requirement 3 第 5 条、Requirement 4 第 4 条、Requirement 23 和 Requirement 25 第 1、5 条中涉及 Nginx_Gateway 对外入口与端口的表述,以设计确定的共存方案为准。

## Glossary

- **Life_Record_Site**: 本系统整体,包含 Backend_API、Frontend_App、Publish_CLI、User_CLI、Nginx_Gateway、CI_Pipeline 及运维脚本。
- **Code_Repo**: 保存本系统全部代码的单一(monorepo)Git 仓库,顶层目录为 `backend/`、`frontend/`、`cli/`、`deploy/`、`.github/`。
- **CI_Pipeline**: 位于 Code_Repo `.github/` 中的 GitHub Actions 工作流集合,负责构建、推送镜像和部署。
- **Image_Registry**: GitHub Container Registry(ghcr.io),保存 Backend_API 与 Frontend_App 的容器镜像。
- **Image_Tag**: 镜像标签,取值为提交 SHA 或 `latest`。
- **CI_SSH_Key**: CI_Pipeline 登录 Prod_Server 专用的 SSH 密钥,仅保存在 GitHub Secrets。
- **Deploy_Script**: 位于 `deploy/` 的部署脚本,在 Prod_Server 上执行镜像拉取、容器启动和健康检查。
- **Rollback_Script**: 位于 `deploy/` 的回滚脚本,通过重新部署较早提交 SHA 的 Image_Tag 完成回滚。
- **PreToolUse_Hook**: Kiro 在执行工具(命令)之前运行的 hook,用于提示 Owner 确认。
- **Owner**: 站点唯一所有者,角色为 `owner` 的用户。
- **Member**: 角色为 `member` 的已登录只读用户。本期只保留数据模型,不提供面向 Member 的功能。
- **Visitor**: 未登录访问者。
- **Principal**: 发起请求的主体,取值为 Visitor、Member、Owner 或持有 Publish_Token 的发布客户端。
- **Backend_API**: Java 21 + Spring Boot 3 单体后端应用。
- **Frontend_App**: Vue 3 单页应用(SPA)。
- **Nginx_Gateway**: 部署在入口的 Nginx,承担反向代理、限流、User-Agent 过滤与静态资源服务。
- **Entry**: 按时间排序的内容条目,是内容的基本单位。
- **Entry_Type**: Entry 的类型,至少包含 `article`(长文)、`note`(短笔记)、`gallery`(照片/视频集)、`milestone`(里程碑)、`demo`(Demo 链接)。[OQ-3]
- **Demo_Entry**: `demo` 类型的 Entry,仅包含标题、描述、URL 和可选截图,Demo 本身部署在其他服务器上,本站只做链接。
- **Occurred_At**: 事件实际发生的时间,可以早于创建时间(补记)。
- **Date_Precision**: Occurred_At 的精度,取值仅为 `day`、`month`、`year`。
- **Created_At**: Entry 在索引库中首次创建的时间。
- **Published_At**: Entry 状态变为 `published` 的时间。
- **Entry_Status**: Entry 的发布状态,取值 `draft`、`published`。
- **Slug**: Entry 的稳定唯一标识,同一 Entry 的所有语言版本共用同一 Slug。格式为小写字母、数字和连字符 `-`,以字母或数字开头和结尾,不含连续连字符,即匹配 `^[a-z0-9]+(-[a-z0-9]+)*$`。
- **Visibility**: Entry 的可见性字段,以字符串或小整数存储。当前取值仅为 `public`(默认)和 `members`(需登录)。后续可新增 `owner`(仅 Owner)而无需修改表结构。
- **Visibility_Policy**: Backend_API 中唯一的"某 Principal 能否查看某内容"判定组件。
- **Language_Version**: Entry 的某一语言版本,语言码仅为 `zh`、`ja`、`en`。
- **Original_Language**: Entry 的原文语言,作为存储字段保留,当前取值固定为 `zh`;字段结构保留以便日后允许其他语言。
- **Tag**: 标签,由稳定的 Tag_Key 和各语言的显示名(Tag_Label)组成。Tag_Key 的格式与 Slug 相同。Tag 仅通过 `PUT /api/entries/{slug}` 随 Entry 创建和更新。
- **Media_ID**: 媒体的随机唯一标识,格式为 ULID(内嵌时间戳),在上传时由 Publish_CLI 生成。Media_ID 不由文件内容或文件名推导。
- **Uploaded_At**: 媒体的上传时间,精确到秒(年、月、日、时、分、秒),以 UTC 保存在独立的日期时间列中,与 Media_ID 内嵌的时间戳互为冗余记录。
- **Storage_Key**: 媒体在对象存储 bucket 中的 key,形如 `yyyy/MM/<Media_ID>.<ext>`,其中 `yyyy/MM` 为 Uploaded_At 的年月,`<ext>` 为小写扩展名。Storage_Key 不包含原始文件名。
- **Media_Reference**: 媒体引用记录,包含 Media_ID、bucket 类型(`public` 或 `private`)、扩展名与 MIME 类型、媒体类型(`image` 或 `video`)、宽度、高度、字节数、原始文件名(仅用于显示)、Uploaded_At 和各语言 caption,不包含文件本身。
- **Media_Domain**: 按 bucket 类型配置的媒体访问域名,属于配置项,不按行存储。完整 URL = Media_Domain + `/` + Storage_Key。
- **Media_Storage**: 第三方云存储(候选为七牛云或阿里云 OSS,尚未最终选定),通过可替换的提供者接口访问。[OQ-6]
- **Signed_URL**: 由 Backend_API 为私有 bucket 中的媒体签发的限时访问链接。
- **Publish_CLI**: 在 Owner 本地运行的命令行工具,包含 `media upload`、`publish`、`media verify` 和内容仓库检查等命令。
- **Media_Upload_Command**: Publish_CLI 的 `media upload` 命令,负责把本地媒体文件上传到对应 bucket、生成 Media_ID,并把结果写回 Markdown。
- **Publish_Command**: Publish_CLI 的 `publish` 命令,负责读取 Markdown 并调用发布 API,仅通过 Media_ID 和 Storage_Key 引用媒体,不需要本地媒体文件。
- **Media_Verify_Command**: Publish_CLI 的只读 `media verify` 命令,负责比对 bucket 中的对象与数据库中的 Media_Reference 记录。
- **Publish_Token**: 仅具备内容写入权限和媒体记录只读查询权限的范围受限 API Token,由 Publish_CLI 使用。
- **User_CLI**: 在服务器上运行的命令行工具,用于创建用户、修改密码。
- **Content_Repo**: Owner 本地的私有 Git 仓库,保存 Markdown 文本文件,不保存媒体文件。
- **Frontmatter**: Markdown 文件头部的 YAML 元数据块。
- **Timeline**: 以 Occurred_At 倒序(最新在上)纵向排列 Entry 的主视图。[OQ-5]
- **Cursor**: 基于 Occurred_At(及用于稳定排序的 Entry 标识)的分页游标。
- **Preview_Injector**: Backend_API 中向 `index.html` 注入标题、描述和 Open Graph 标签的组件。
- **Link_Preview_Bot**: 社交平台/即时通讯工具的链接预览抓取程序。
- **AI_Crawler**: 以训练 AI 模型为目的的爬虫,如 GPTBot、ClaudeBot、CCBot、Google-Extended、Bytespider。其中 Google-Extended 仅是 robots.txt 令牌,不会出现在 HTTP User-Agent 中。
- **Search_Engine_Crawler**: Google、Baidu、Bing 的搜索引擎爬虫(Googlebot、Baiduspider、Bingbot)。
- **AI_Assistant**: 协助 Owner 开发与诊断生产服务器的 AI 助手(Kiro)。
- **Ops_Scripts**: 幂等的运维脚本集合(部署、回滚、备份、恢复、日志、健康检查)。
- **Design_Tokens**: 以 CSS 变量表达的主题变量(颜色、间距、字体等)。
- **Prod_Server**: 腾讯云 Ubuntu 24.04 生产服务器(4 核 4G 内存、3Mbps 带宽)。
- **Content_Repo_Remote**: Content_Repo 的私有 Git 远端。

## Requirements

### Requirement 1: 单一所有者产品范围

**User Story:** As an Owner, I want the product reduced to what a personal life record needs, so that a single maintainer can run it for decades.

#### Acceptance Criteria

1. THE Life_Record_Site SHALL 提供内容展示、Timeline、媒体查看、Demo 链接、登录、搜索、RSS 与 sitemap 功能。
2. THE Life_Record_Site SHALL 不提供用户注册、评论、聊天、通知、邮件发送、站内编辑器和管理后台界面。
3. THE Backend_API SHALL 不暴露任何注册端点,对未定义的端点返回 404 状态码。
4. THE Frontend_App SHALL 不包含 admin、chat、notification、settings、upload 功能模块。
5. THE Backend_API SHALL 不提供批量导出全部内容的 API。
6. THE Backend_API SHALL 不提供 Tag 的创建、重命名或删除端点;Tag 仅随 `PUT /api/entries/{slug}` 创建和更新。

### Requirement 2: 用户模型与账号创建

**User Story:** As an Owner, I want accounts to be created only from the server command line, so that nobody else can obtain an account through the web.

#### Acceptance Criteria

1. THE Backend_API SHALL 维护 users 表,每行包含唯一用户名、密码哈希和角色,角色取值仅为 `owner` 或 `member`。
2. THE users 表 SHALL 初期仅包含 Owner 一行记录。
3. WHEN Owner 在服务器上执行 User_CLI 的创建用户命令并提供用户名、角色和密码,THE User_CLI SHALL 在 users 表中创建对应用户并以退出码 0 结束。
4. WHEN Owner 在服务器上执行 User_CLI 的修改密码命令并提供用户名和新密码,THE User_CLI SHALL 更新该用户的密码哈希并以退出码 0 结束。
5. IF User_CLI 收到的用户名已存在(创建命令)或不存在(修改密码命令),或角色不是 `owner`/`member`,或密码短于最小长度,THEN THE User_CLI SHALL 保持 users 表不变,以非零退出码结束并输出错误原因。
6. THE User_CLI SHALL 设置密码最小长度,默认值为 12 个字符(默认值,可通过配置调整)。
7. THE User_CLI SHALL 通过交互式提示或标准输入读取密码,不接受以命令行参数形式传入的密码。
8. THE Backend_API SHALL 使用 argon2 或 bcrypt 对密码做单向哈希,不对密码做可逆加密。
9. THE Backend_API SHALL 不在日志、响应和错误信息中输出明文密码或密码哈希。
10. THE Life_Record_Site SHALL 不提供密码找回邮件或站内重置密码流程。

### Requirement 3: 登录与访问令牌

**User Story:** As an Owner, I want secure login with short-lived tokens, so that a leaked token has limited impact.

#### Acceptance Criteria

1. WHEN 用户向登录端点提交正确的用户名和密码,THE Backend_API SHALL 返回 200 状态码和带过期时间(`exp`)的 JWT。
2. IF 用户提交的用户名或密码错误,THEN THE Backend_API SHALL 返回 401 状态码,且响应内容和状态码在"用户不存在"与"密码错误"两种情况下完全一致。
3. THE Backend_API SHALL 对登录端点按来源 IP 做速率限制,默认值为每个来源 IP 每分钟 10 次请求(默认值,可通过配置调整)。
4. IF 某来源 IP 超出登录速率限制,THEN THE Backend_API SHALL 返回 429 状态码并拒绝处理该请求,即使凭据正确。
5. THE Backend_API SHALL 使用 Nginx_Gateway 传递的真实客户端 IP 作为来源 IP。
6. THE Backend_API SHALL 将 JWT 有效期配置为可配置的短期值,默认值为 2 小时(默认值,可通过配置调整)。
7. IF 请求携带已过期或签名无效的 JWT,THEN THE Backend_API SHALL 对公开内容的读取端点按 Visitor 身份处理,并对要求登录的端点返回 401 状态码。
8. WHERE 角色为 `owner`,THE Backend_API SHALL 允许内容写入操作。
9. WHERE 角色为 `member`,THE Backend_API SHALL 仅允许读取其有权查看的内容,并对所有写入操作返回 403 状态码。
10. THE Backend_API SHALL 不提供邀请、会员管理等面向 Member 的功能。

### Requirement 4: HTTPS 前置条件

**User Story:** As an Owner, I want login and members-only content to be enabled only over HTTPS, so that passwords and tokens never travel in cleartext.

#### Acceptance Criteria

1. THE Backend_API SHALL 通过配置项声明站点是否通过 HTTPS 提供服务,缺省值为"否",生产环境配置为"是";未显式声明时,登录和 `members` 内容保持关闭。
2. WHILE 配置项声明站点未通过 HTTPS 提供服务,THE Backend_API SHALL 对登录端点返回 403 状态码,并对将 Visibility 设置为 `members` 的写入请求返回 400 状态码。
3. WHILE 配置项声明站点未通过 HTTPS 提供服务,THE Backend_API SHALL 对已保存的 `members` Entry 按 Visitor 不可见处理。
4. WHEN 站点通过 HTTPS 提供服务,THE Life_Record_Site SHALL 对公网 HTTP 请求返回 301 重定向到对应的 HTTPS 地址(由哪一层 Nginx 执行,见设计)。
5. WHERE 站点配置为通过 HTTPS 提供服务,THE Backend_API SHALL 启用登录端点并允许 `members` 内容的写入与读取。

### Requirement 5: Entry 数据模型

**User Story:** As an Owner, I want every piece of content to be a time-ordered entry with consistent metadata, so that my life can be browsed as one timeline.

#### Acceptance Criteria

1. THE Backend_API SHALL 为每个 Entry 保存 Slug、Entry_Type、Occurred_At、Date_Precision、Created_At、Published_At、Entry_Status、Visibility、Original_Language、Tag 集合、Language_Version 集合和 Media_Reference 关联集合。
2. THE Backend_API SHALL 保证 Slug 在所有 Entry 中唯一。
3. THE Backend_API SHALL 支持 Entry_Type 取值 `article`、`note`、`gallery`、`milestone`、`demo`。[OQ-3]
4. IF 写入请求中的 Slug 不匹配 `^[a-z0-9]+(-[a-z0-9]+)*$`(默认最大长度 100 个字符,默认值,可通过配置调整),或请求体中的 Slug 与路径中的 Slug 不一致,THEN THE Backend_API SHALL 返回 400 状态码并保持已有数据不变。
5. IF 写入请求中的 Entry_Type 不在支持的取值之内,THEN THE Backend_API SHALL 返回 400 状态码并保持已有数据不变。
6. WHEN Entry_Type 为 `demo`,THE Backend_API SHALL 要求该 Entry 提供标题、描述和 URL,并允许提供截图的 Media_Reference。
7. IF `demo` Entry 的 URL 不是以 `http://` 或 `https://` 开头的绝对 URL,THEN THE Backend_API SHALL 返回 400 状态码并保持已有数据不变。
8. IF Entry 缺少必填字段或字段取值非法,THEN THE Backend_API SHALL 返回 400 状态码、错误信息中指出具体字段名,并保持已有数据不变。
9. IF 写入请求未指定 Entry_Status,THEN THE Backend_API SHALL 使用默认值 `draft`(默认值,待 Owner 确认,见 OQ-3)。
10. WHERE Occurred_At 早于 Created_At,THE Backend_API SHALL 接受并保存该 Entry。

### Requirement 6: 发生时间与精度

**User Story:** As an Owner, I want to record events only as precisely as I remember them, so that "summer 2009" is a valid date.

#### Acceptance Criteria

1. THE Backend_API SHALL 为 Date_Precision 支持且仅支持 `day`、`month`、`year` 三个取值,默认值为 `day`。
2. WHEN Date_Precision 为 `day`,THE Backend_API SHALL 接受 `YYYY-MM-DD` 格式的 Occurred_At,并将其规范化为该日 UTC 零点时刻。
3. WHEN Date_Precision 为 `month`,THE Backend_API SHALL 接受 `YYYY-MM` 格式的 Occurred_At,并将其规范化为该月第一天的 UTC 零点时刻。
4. WHEN Date_Precision 为 `year`,THE Backend_API SHALL 接受 `YYYY` 格式的 Occurred_At,并将其规范化为该年 1 月 1 日的 UTC 零点时刻。
5. IF Occurred_At 的格式与 Date_Precision 不匹配,或表示不存在的日期(如 `2023-02-30`),或 Date_Precision 取值不在 `day`、`month`、`year` 之内,THEN THE Backend_API SHALL 返回 400 状态码并保持已有数据不变。
6. THE Backend_API SHALL 在 API 响应中同时返回 Occurred_At(按其 Date_Precision 对应的 `YYYY`、`YYYY-MM` 或 `YYYY-MM-DD` 格式)与 Date_Precision。
7. WHEN Frontend_App 显示 Entry 的时间,THE Frontend_App SHALL 按 Date_Precision 显示到年、年月或年月日,不显示比精度更细的时间。

### Requirement 7: 可见性与统一访问判定

**User Story:** As an Owner, I want one place that decides who can see what, so that members-only content never leaks through a forgotten code path.

#### Acceptance Criteria

1. THE Backend_API SHALL 将 Visibility 存储为字符串或小整数字段,启用值仅为 `public` 和 `members`。
2. THE Backend_API SHALL 使 Visibility 的默认值为 `public`。
3. IF 写入请求中的 Visibility 不是 `public` 或 `members`,THEN THE Backend_API SHALL 返回 400 状态码并保持已有数据不变。
4. THE Backend_API SHALL 允许在不修改表结构的前提下新增 `owner` 可见性取值。
5. THE Visibility_Policy SHALL 作为唯一的访问判定组件,被列表、Timeline、详情、搜索、RSS、sitemap、Tag 计数、Preview_Injector 和媒体链接签发共同调用。
6. IF 数据库中存在 Visibility 取值未被 Visibility_Policy 识别,THEN THE Visibility_Policy SHALL 将该内容按 `members` 处理,即对 Visitor 拒绝访问,对已登录的 Member 和 Owner 允许访问。
7. WHEN Principal 为 Visitor 请求 `members` 内容的详情,THE Backend_API SHALL 返回 404 状态码,响应内容与请求不存在的 Slug 时一致,而不是 403 状态码。
8. WHEN Principal 为 Visitor 请求列表、Timeline、搜索或 Tag 计数,THE Backend_API SHALL 在结果和计数中排除 `members` 内容。
9. WHEN Principal 为已登录的 Member 或 Owner 请求列表、Timeline、详情、搜索或 Tag 计数,THE Backend_API SHALL 在结果中包含 `members` 且已发布的内容。
10. THE Backend_API SHALL 对 RSS 和 sitemap 始终以 Visitor 身份判定,无论请求是否携带登录凭据,使其仅包含 `public` 且已发布的 Entry。
11. THE Backend_API SHALL 保证 Visibility 不由 Tag 推导,Visibility 仅由独立字段决定。
12. WHEN Frontmatter 含 `private: true`,THE Publish_CLI SHALL 将发布请求中的 Visibility 设置为 `members`。`private: true` 只是 Frontmatter 的便捷写法,不是独立的 Visibility 取值。
13. THE Backend_API SHALL 对 Visitor 响应与已登录响应使用相互隔离的缓存键,使 `members` 内容不会写入 Visitor 可读的缓存。

### Requirement 8: Tag

**User Story:** As an Owner, I want tags with stable keys and per-language labels, so that renaming or translating a tag does not break links.

#### Acceptance Criteria

1. THE Backend_API SHALL 以稳定的 Tag_Key 标识每个 Tag,并为每种语言保存独立的 Tag_Label。
2. IF 写入请求中的 Tag_Key 不匹配 Slug 格式,THEN THE Backend_API SHALL 返回 400 状态码并保持已有数据不变。
3. WHEN `PUT /api/entries/{slug}` 提交的 Tag 在系统中不存在,THE Backend_API SHALL 创建该 Tag;WHEN 提交的 Tag_Label 与已有值不同,THE Backend_API SHALL 更新该 Tag_Label。
4. WHEN Frontend_App 显示 Tag,THE Frontend_App SHALL 显示当前界面语言对应的 Tag_Label。
5. IF 某 Tag 缺少当前语言的 Tag_Label,THEN THE Frontend_App SHALL 显示 Original_Language 对应的 Tag_Label,若仍缺失则显示 Tag_Key。
6. WHEN Principal 请求 Tag 列表,THE Backend_API SHALL 仅统计该 Principal 按 Visibility_Policy 可见且已发布的 Entry 数量。
7. WHEN Frontend_App 以 Tag_Key 筛选,THE Backend_API SHALL 仅返回带有该 Tag_Key 且对 Principal 可见的 Entry;IF Tag_Key 不存在,THEN THE Backend_API SHALL 返回空结果而不是错误。

### Requirement 9: 多语言内容

**User Story:** As an Owner, I want to publish the original and its translations under one slug, so that visitors can read in Chinese, Japanese or English.

#### Acceptance Criteria

1. THE Backend_API SHALL 为同一 Slug 保存多个 Language_Version,语言码仅为 `zh`、`ja`、`en`。
2. IF 写入请求或读取请求中的语言码不是 `zh`、`ja`、`en`,THEN THE Backend_API SHALL 返回 400 状态码并保持已有数据不变。
3. IF 写入请求未包含 Original_Language 对应的 Language_Version,THEN THE Backend_API SHALL 返回 400 状态码并保持已有数据不变。
4. THE Backend_API SHALL 为每个 Entry 保存 Original_Language 字段,当前取值固定为 `zh`,字段结构保留以便日后允许其他语言。
5. IF 写入请求中的 Original_Language 不是 `zh`,THEN THE Backend_API SHALL 返回 400 状态码并保持已有数据不变。
6. WHEN Frontend_App 请求某语言的 Entry 且该 Language_Version 存在,THE Backend_API SHALL 返回该 Language_Version 的内容。
7. IF 请求的 Language_Version 不存在,THEN THE Backend_API SHALL 返回 Original_Language 的内容,并在响应中标明实际返回的语言。
8. WHEN Frontend_App 收到回退到 Original_Language 的响应,THE Frontend_App SHALL 显示提示文字"暂无该语言版本"(日文、英文界面显示对应译文)。
9. THE Frontend_App SHALL 使用 `/{lang}/posts/{slug}` 形式的 URL 访问 Entry,其中 `{lang}` 为 `zh`、`ja` 或 `en`。
10. IF `/{lang}/posts/{slug}` 中的 `{lang}` 不是 `zh`、`ja`、`en`,THEN THE Frontend_App SHALL 显示统一的"未找到"页面。
11. THE Frontend_App SHALL 在 Entry 页面输出每个已存在 Language_Version 的 hreflang 链接。
12. THE Backend_API SHALL 在 Media_Reference 中保存各语言的 caption,Media_Reference 本身在各语言间共用。
13. THE Backend_API SHALL 不调用任何 LLM 或翻译服务。

### Requirement 10: 媒体引用与存储

**User Story:** As an Owner, I want every media file to get a random ID that is also its object key, so that identical filenames never collide and the database and storage can never disagree about identity.

#### Acceptance Criteria

1. WHEN Media_Upload_Command 上传一个本地媒体文件,THE Media_Upload_Command SHALL 为该文件生成一个 ULID 作为 Media_ID,并以同一时刻生成 Uploaded_At。
2. THE Life_Record_Site SHALL 不使用文件内容、文件名或哈希推导 Media_ID,并且不按文件内容识别或去重媒体;内容相同的文件被上传两次 SHALL 得到两个不同的 Media_ID 和 Storage_Key。
3. THE Media_Upload_Command SHALL 将对象存储 key 设为 `yyyy/MM/<Media_ID>.<ext>`,放置在与该媒体 bucket 类型对应的 bucket 中,其中 `yyyy/MM` 为 Uploaded_At 的年月(UTC),`<ext>` 为小写扩展名。
4. THE Storage_Key SHALL 不包含原始文件名,因此同名文件不会冲突。
5. THE Backend_API SHALL 为每个 Media_Reference 保存 Media_ID、bucket 类型(`public` 或 `private`)、扩展名与 MIME 类型、媒体类型(`image` 或 `video`)、宽度、高度、字节数、原始文件名、Uploaded_At(独立的日期时间列,精确到秒,以 UTC 保存,与 Media_ID 内嵌的时间戳互为冗余记录)和各语言 caption。
6. THE Backend_API SHALL 由 Media_ID、Uploaded_At 和扩展名按固定规则计算 Storage_Key,使数据库中的 ID 与对象 key 中的 ID 是同一个值,不单独保存或同步第二份 ID。
7. THE Backend_API SHALL 将原始文件名仅用于显示,并在输出到 HTML 前做转义。
8. THE Backend_API SHALL 不保存完整 URL 和域名;完整 URL = 按 bucket 类型配置的 Media_Domain + `/` + Storage_Key。
9. WHEN 配置的 Media_Domain 发生变化,THE Backend_API SHALL 在无需修改数据库的情况下返回使用新域名的 URL。
10. IF 写入请求中的 Media_ID 不是合法的 ULID、Uploaded_At 格式非法、扩展名不在支持列表内(见本需求第 16 条),或 bucket 类型不是 `public`/`private`,THEN THE Backend_API SHALL 返回 400 状态码并保持已有数据不变。
11. THE Backend_API SHALL 不在服务器磁盘或数据库中保存媒体文件内容。
12. THE Backend_API SHALL 通过可替换的 Media_Storage 提供者接口访问云存储,候选提供者为七牛云或阿里云 OSS,最终选择见 [OQ-6]。
13. THE Life_Record_Site SHALL 使媒体上传流量和视频播放流量不经过服务器,由 Publish_CLI 直传云存储、由浏览器直连云存储或 CDN 读取。
14. THE Backend_API SHALL 不因删除 Entry 或移除 Media_Reference 而自动删除对象存储中的任何文件,且 Media_Storage 提供者接口在 Backend_API 的自动流程中不被用于删除对象。
15. THE Life_Record_Site SHALL 将对象存储中文件的清理定义为 Owner 的手动操作,且仅在已存在原件备份(见 Requirement 12 第 4 条)后进行。
16. THE Life_Record_Site SHALL 将支持的媒体扩展名列表作为配置项,默认值为:图片 jpg、jpeg、png、webp、gif;视频 mp4、mov、webm(默认值,Owner 可通过配置调整)。

### Requirement 11: 私有媒体访问

**User Story:** As an Owner, I want members-only media to be unreachable without login, so that private photos stay private.

#### Acceptance Criteria

1. WHERE Media_Reference 的 bucket 类型为 `public`,THE Backend_API SHALL 返回由公开 bucket 对应的 Media_Domain 和 Storage_Key 组成的 URL。
2. WHERE Media_Reference 的 bucket 类型为 `private`,THE Backend_API SHALL 仅向已通过 Visibility_Policy 判定可访问的已登录 Principal 签发 Signed_URL。
3. THE Backend_API SHALL 将 Signed_URL 的有效期设为 1 小时。
4. IF Visitor 请求私有媒体的 Signed_URL,THEN THE Backend_API SHALL 返回 404 状态码,响应内容与请求不存在的媒体时一致。
5. THE Backend_API SHALL 不在 Visitor 可读的任何响应、缓存、RSS、sitemap 或 Preview_Injector 注入内容中包含私有媒体的 URL 或 Storage_Key。

### Requirement 12: 媒体隐私与防盗链

**User Story:** As an Owner, I want GPS data stripped and hotlinking blocked, so that publishing photos does not expose my location or my bandwidth.

#### Acceptance Criteria

1. WHEN Media_Upload_Command 上传公开(`public`)图片,THE Media_Upload_Command SHALL 在上传前移除该图片全部 EXIF 元数据,至少包括 GPS 信息。
2. IF Media_Upload_Command 无法移除某公开图片的 EXIF 元数据,THEN THE Media_Upload_Command SHALL 不上传该文件,不修改 Markdown 中对该文件的引用,并报告该文件路径。
3. IF 公开(`public`)Entry 引用了 bucket 类型为 `private` 的 Media_Reference,THEN THE Backend_API SHALL 返回 400 状态码并指出该 Media_ID,保持已有数据不变,且 Publish_Command SHALL 报告该错误并以非零退出码结束。[OQ-8]
4. THE Life_Record_Site SHALL 要求 Owner 为照片和视频原件保留至少一份位于当前云存储之外的额外备份副本,这是 Owner 的手动职责。
5. THE Media_Storage SHALL 启用 Referer 防盗链,拒绝 Referer 不在站点域名白名单内的请求。空 Referer 是否放行见 [OQ-8]。

### Requirement 13: 内容发布 API

**User Story:** As an Owner, I want an idempotent, scoped publish API, so that re-running a publish is always safe and a leaked token cannot do more than write content.

#### Acceptance Criteria

1. THE Backend_API SHALL 提供 `PUT /api/entries/{slug}` 端点,用于创建或整体替换指定 Slug 的 Entry(含全部 Language_Version、Tag 和 Media_Reference)。
2. WHEN `PUT /api/entries/{slug}` 创建新 Entry,THE Backend_API SHALL 返回 201 状态码;WHEN 替换已有 Entry,THE Backend_API SHALL 返回 200 状态码。
3. WHEN 同一份内容被重复提交到 `PUT /api/entries/{slug}`,THE Backend_API SHALL 产生与单次提交相同的最终状态,包括不变的 Created_At 和 Published_At。
4. WHEN 替换已有 Entry,THE Backend_API SHALL 删除请求中未包含的 Language_Version、Tag 关联和 Media_Reference 关联,但不删除对象存储中的任何文件。
5. IF `PUT /api/entries/{slug}` 校验失败(400)或处理过程中发生错误,THEN THE Backend_API SHALL 在单个事务中回滚,使该 Slug 的已有数据保持不变。
6. THE Backend_API SHALL 支持 Entry_Status 为 `draft` 和 `published` 的提交。
7. WHEN Entry_Status 从 `draft` 或不存在变为 `published`,THE Backend_API SHALL 记录当前时间为 Published_At;WHILE Entry_Status 保持 `published`,THE Backend_API SHALL 保持原 Published_At 不变;WHEN Entry_Status 从 `published` 变为 `draft`,THE Backend_API SHALL 清空 Published_At。
8. WHILE Entry_Status 为 `draft`,THE Backend_API SHALL 仅向 Owner 返回该 Entry,对包括 Member、Visitor 在内的其他 Principal 返回 404 状态码。
9. THE Backend_API SHALL 仅接受 Owner 的 JWT 或 Publish_Token 调用写入端点。
10. THE Publish_Token SHALL 仅具备内容写入权限和 Requirement 15 第 10 条所述的媒体记录只读查询权限,不具备登录、用户管理或服务器运维权限。
11. IF 写入端点收到无效或缺失的凭据,THEN THE Backend_API SHALL 返回 401 状态码;IF 凭据有效但权限不足,THEN THE Backend_API SHALL 返回 403 状态码。
12. THE Backend_API SHALL 提供 `DELETE /api/entries/{slug}` 端点,用于删除指定 Entry 及其 Language_Version、Tag 关联和 Media_Reference 关联;WHEN 删除成功,THE Backend_API SHALL 返回 204 状态码;IF 指定 Slug 不存在,THEN THE Backend_API SHALL 返回 404 状态码。
13. THE Backend_API SHALL 在 `DELETE /api/entries/{slug}` 中不删除对象存储中的任何文件。

### Requirement 14: Markdown 作为事实来源与索引重建

**User Story:** As an Owner, I want the database to be disposable, so that I can rebuild the whole site from my Markdown repo.

#### Acceptance Criteria

1. THE Life_Record_Site SHALL 将 Content_Repo 中的 Markdown 文件视为内容的唯一事实来源。
2. WHEN Owner 对 Content_Repo 中的全部 Entry 以批量模式重新执行 Publish_Command,THE Backend_API SHALL 在空的内容表上重建出与原索引等价的内容(Entry 字段、Language_Version、Tag 和 Media_Reference 关联均与 Markdown 一致),因为 Markdown 中已包含全部 Media_ID、Storage_Key 及媒体元数据。
3. THE Publish_Command SHALL 在批量重建时不需要本地媒体文件,也不重新上传任何媒体。
4. WHEN 内容表被重建,THE Backend_API SHALL 将 Created_At 设为重建时刻,并按 Requirement 13 第 7 条设置 Published_At;Timeline 排序仅依赖 Occurred_At,因此不受影响。
5. THE Publish_Command SHALL 提供一次发布 Content_Repo 中全部 Entry 的批量模式。
6. IF 批量模式中某个 Entry 发布失败,THEN THE Publish_Command SHALL 继续处理其余 Entry,在结束时列出全部失败的文件和原因,并以非零退出码结束。
7. THE Life_Record_Site SHALL 不依赖数据库中存在 Content_Repo 之外的内容数据,users 表除外。

### Requirement 15: 发布命令行工具

**User Story:** As an Owner, I want separate commands for uploading media and publishing text, so that publishing needs no local media files and can later run from CI.

#### Acceptance Criteria

1. WHEN Owner 对某个 Markdown 文件运行 Media_Upload_Command,THE Media_Upload_Command SHALL 找出该文件中引用本地媒体文件且尚无 Media_ID 的引用,将每个文件上传到对应 bucket,并为其生成 Media_ID 和 Storage_Key。
2. WHEN 某个媒体文件上传成功,THE Media_Upload_Command SHALL 将 Media_ID、Storage_Key 及元数据(bucket 类型、扩展名与 MIME 类型、媒体类型、宽度、高度、字节数、原始文件名、Uploaded_At)写回该 Markdown 文件中的对应引用,替换原来的本地路径引用。[OQ-3]
3. IF 某个媒体文件上传失败,THEN THE Media_Upload_Command SHALL 保持 Markdown 中对该文件的引用不变,继续处理其余文件,并在结束时以非零退出码结束并列出失败的文件和原因。
4. WHEN Media_Upload_Command 再次处理已含 Media_ID 的引用,THE Media_Upload_Command SHALL 跳过该引用,不重新上传也不生成新的 Media_ID。
5. WHEN Media_Upload_Command 以 `--private` 参数运行或 Frontmatter 指定 `private: true`,THE Media_Upload_Command SHALL 将媒体上传到私有 bucket;WHERE 未指定私有,THE Media_Upload_Command SHALL 将媒体上传到公开 bucket。
6. WHEN Owner 对某个 Markdown 文件运行 Publish_Command,THE Publish_Command SHALL 解析该文件及其 Frontmatter,并调用 `PUT /api/entries/{slug}`,其中媒体仅以 Media_ID、Storage_Key 及元数据引用,不读取本地媒体文件。
7. IF Publish_Command 在 Markdown 中发现尚未上传(仍为本地路径)的媒体引用,THEN THE Publish_Command SHALL 报告错误并提示先运行 Media_Upload_Command,不调用 API,并以非零退出码结束。
8. WHEN Publish_Command 校验引用,THE Publish_Command SHALL 检查 Markdown 中引用的内部链接目标是否存在,IF 引用不存在,THEN THE Publish_Command SHALL 报告错误并中止该 Entry 的发布。
9. WHEN 同一 Slug 缺少 `zh`、`ja`、`en` 中的某个语言文件,THE Publish_Command SHALL 输出警告并继续发布。
10. THE Backend_API SHALL 提供只读的媒体记录列表端点,仅返回 Media_ID、bucket 类型和 Storage_Key,仅 Owner 的 JWT 或 Publish_Token 可调用。
11. WHEN Owner 运行 Media_Verify_Command,THE Media_Verify_Command SHALL 列出各 bucket 中的对象,并与通过媒体记录列表端点获得的数据库记录比对,报告"有对象但无记录"和"有记录但无对象"两类差异。
12. THE Media_Verify_Command SHALL 仅执行只读操作,不修改数据库、bucket 或 Markdown。
13. THE Publish_CLI SHALL 使用 Publish_Token 认证 Backend_API,使用本地存储凭据访问 Media_Storage;这些凭据从本地环境变量或本地配置读取,不写入 Content_Repo。
14. THE Publish_Command SHALL 支持 `draft` 与 `published` 两种发布状态。
15. THE Publish_CLI SHALL 支持以本地 docker compose 环境为目标发布,用于发布前预览。
16. IF Publish_CLI 的任一命令因参数错误、凭据缺失或网络失败而无法完成,THEN THE Publish_CLI SHALL 以非零退出码结束并输出失败原因。

### Requirement 16: Markdown 与 Frontmatter 的解析和输出

**User Story:** As an Owner, I want the Markdown/frontmatter format to be parsed and printed reliably, so that no metadata is lost between my files and the site.

#### Acceptance Criteria

1. THE Publish_CLI SHALL 将 Markdown 文件解析为包含 Frontmatter 字段、媒体引用和正文的 Entry 文档对象。
2. IF Markdown 文件的 Frontmatter 不是合法 YAML 或缺少必填字段,THEN THE Publish_CLI SHALL 返回指出文件名、行号和字段名的错误信息,并以非零退出码结束。
3. THE Publish_CLI SHALL 提供 Entry 文档对象到 Markdown 文件的格式化输出功能(Pretty_Printer)。
4. FOR ALL 合法的 Entry 文档对象(含媒体引用),解析、格式化再解析 SHALL 产生等价的对象(round-trip property)。
5. THE Publish_CLI SHALL 使用文件名中的语言后缀(如 `post.zh.md`、`post.ja.md`、`post.en.md`)识别 Language_Version,并将同一基础名的文件归入同一 Slug,基础名 SHALL 匹配 Slug 格式。
6. IF 文件名的语言后缀不是 `zh`、`ja`、`en`,或基础名不匹配 Slug 格式,THEN THE Publish_CLI SHALL 报告该文件名并跳过该文件的发布。
7. THE Media_Upload_Command SHALL 在写回 Markdown 时保留 Frontmatter 和正文中除媒体引用之外的全部内容不变。
8. THE Life_Record_Site SHALL 将完整 Frontmatter 字段表及媒体引用在 Markdown 中的写法作为开放项,见 [OQ-3]。

### Requirement 17: 内容仓库约束

**User Story:** As an Owner, I want the Git repo to hold only text, so that it stays small and within hosting limits for decades.

#### Acceptance Criteria

1. THE Content_Repo SHALL 为私有 Git 仓库,仅保存文本文件。
2. WHEN Owner 运行 Publish_CLI 的检查命令,THE Publish_CLI SHALL 报告 Content_Repo 中图片或视频等媒体文件的路径,并在发现至少一个时以非零退出码结束。
3. THE Content_Repo SHALL 配置 `.gitignore` 忽略媒体文件扩展名。
4. THE Life_Record_Site SHALL 记录选择该约束的原因:GitHub 对单文件大小和仓库大小有限制(约为单文件 50MB 警告、100MB 阻止,仓库建议不超过约 1GB;具体数值需 Owner 在实施时对照 GitHub 当前官方文档确认)。

### Requirement 18: Timeline API

**User Story:** As a Visitor, I want to scroll the timeline and start from any date, so that I can browse a whole life without page numbers.

#### Acceptance Criteria

1. THE Backend_API SHALL 提供按 Occurred_At 倒序(最新在上)排序的 Timeline 查询端点,使用 Cursor 分页。
2. THE Backend_API SHALL 使用 Occurred_At 与 Entry 唯一标识联合排序,使 Occurred_At 相同的 Entry 在分页中不重复也不遗漏。
3. WHEN 请求包含 Cursor,THE Backend_API SHALL 返回 Cursor 之后的下一批 Entry 以及下一个 Cursor;WHEN 没有更多数据,THE Backend_API SHALL 返回空的下一个 Cursor。
4. IF 请求中的 Cursor 无法解析,THEN THE Backend_API SHALL 返回 400 状态码。
5. WHEN 请求包含"起始日期"参数(`YYYY`、`YYYY-MM` 或 `YYYY-MM-DD`),THE Backend_API SHALL 返回 Occurred_At 不晚于该起始日期所在时间段最后一刻的 Entry,按倒序继续。
6. IF "起始日期"参数不是上述三种格式之一或表示不存在的日期,THEN THE Backend_API SHALL 返回 400 状态码。
7. THE Backend_API SHALL 使单次返回的 Entry 数量默认为 20,最大为 50(默认值,可通过配置调整)。
8. WHEN 请求的 Entry 数量参数超出最大值,THE Backend_API SHALL 将返回数量限制为该最大值;IF 该参数不是正整数,THEN THE Backend_API SHALL 返回 400 状态码。
9. THE Backend_API SHALL 对 Date_Precision 为 `month` 或 `year` 的 Entry 按 Requirement 6 规范化后的 Occurred_At 排序,并返回其 Date_Precision。
10. THE Backend_API SHALL 保证后续在前端增加年月分组或日期跳转时不需要修改 Timeline API 的请求和响应结构。
11. THE Backend_API SHALL 对 Timeline 结果应用 Visibility_Policy,且不返回 `draft` Entry(Owner 除外)。

### Requirement 19: Timeline 前端

**User Story:** As a Visitor, I want a vertical timeline that keeps loading as I scroll, so that browsing feels like moving through someone's life.

#### Acceptance Criteria

1. THE Frontend_App SHALL 将 Timeline 作为首页主视图,以纵向时间线向下滚动展示 Entry。
2. WHEN Visitor 滚动接近已加载列表末尾,THE Frontend_App SHALL 使用返回的 Cursor 加载下一批 Entry。
3. WHEN 返回的下一个 Cursor 为空,THE Frontend_App SHALL 停止加载并显示列表结束提示。
4. IF 加载下一批 Entry 的请求失败,THEN THE Frontend_App SHALL 保留已加载的 Entry,显示错误提示和重试控件,且不重复请求已成功加载的批次。
5. THE Frontend_App SHALL 在初期不按年或月对 Entry 分组。
6. THE Frontend_App SHALL 提供跳转到指定日期的导航功能。[OQ-5]
7. WHEN Visitor 选择跳转日期,THE Frontend_App SHALL 以该日期作为起始日期参数重新请求 Timeline,丢弃旧的 Cursor,并从对应位置开始显示。
8. THE Frontend_App SHALL 按 Date_Precision 显示仅含年或年月的 Entry,并使其在时间线上有明确位置。
9. THE Frontend_App SHALL 对每种 Entry_Type 提供可区分的展示形式,其中 Demo_Entry 显示标题、描述、可选截图和外链。

### Requirement 20: 内容展示与媒体查看

**User Story:** As a Visitor, I want to read entries and view photos and videos comfortably, so that the content is the focus.

#### Acceptance Criteria

1. THE Frontend_App SHALL 提供 Entry 列表页、Entry 详情页、Tag 筛选页和搜索页。
2. THE Frontend_App SHALL 使用 markdown-it 渲染 Markdown 正文,并对代码块做语法高亮。
3. THE Frontend_App SHALL 对渲染后的 HTML 做净化,不执行正文中的脚本。
4. WHEN Visitor 点击图片,THE Frontend_App SHALL 打开大图查看视图。
5. WHEN Entry 含视频,THE Frontend_App SHALL 使用浏览器原生视频播放器直接从云存储或 CDN 播放。
6. WHEN Visitor 点击 Demo_Entry 的外链,THE Frontend_App SHALL 在新标签页打开目标 URL,并设置 `rel="noopener noreferrer"`。
7. IF Entry 不存在、为 `draft`(Owner 除外)或对当前 Principal 不可见,THEN THE Frontend_App SHALL 显示统一的"未找到"页面。
8. THE Backend_API SHALL 提供 RSS 订阅源和 sitemap,仅包含 Visibility 为 `public` 且 Entry_Status 为 `published` 的 Entry,与请求是否登录无关。
9. THE Backend_API SHALL 提供搜索端点并应用 Visibility_Policy,本期搜索仅匹配 `zh` Language_Version 的内容,日文和英文内容的搜索留待后续扩展。具体实现方式见 [OQ-9]。
10. IF 搜索关键词为空或仅含空白,THEN THE Backend_API SHALL 返回 400 状态码。
11. THE Backend_API SHALL 对搜索端点使用与 Timeline 相同的 Cursor 分页和数量上限(见 Requirement 18 第 7 条)。

### Requirement 21: 前端技术、主题与响应式

**User Story:** As an Owner, I want the UI easy to re-skin later without touching data logic, so that the look can evolve over decades.

#### Acceptance Criteria

1. THE Frontend_App SHALL 使用 Vue 3、TypeScript、Vite、Vue Router 4、Pinia 和 Tailwind 实现,并以 SPA 形式交付。
2. THE Frontend_App SHALL 不引入重型 UI 组件库。
3. THE Frontend_App SHALL 通过 Design_Tokens 定义颜色、间距和字体,组件样式引用 Design_Tokens 而不硬编码颜色值。
4. THE Frontend_App SHALL 将数据逻辑(api、stores、composables)与展示组件分离到不同目录,展示组件不直接发起 HTTP 请求。
5. THE Frontend_App SHALL 初期采用极简外观。
6. THE Frontend_App SHALL 提供深色模式。
7. WHEN Visitor 首次访问且未保存主题选择,THE Frontend_App SHALL 依据系统颜色偏好选择初始主题。
8. THE Frontend_App SHALL 通过 Tailwind 响应式工具类,在宽度为 360px 的手机、768px 的平板和 1280px 的桌面视口下无水平滚动条且内容可读。
9. THE Frontend_App SHALL 使用 vue-i18n 提供中文、日文、英文三种界面语言。
10. THE Frontend_App SHALL 使用由 springdoc-openapi 发布的 OpenAPI 文档并通过 openapi-typescript 生成 TypeScript 类型,用于 API 调用的类型约束。

### Requirement 22: 链接分享预览

**User Story:** As an Owner, I want shared links to show a title, summary and cover, so that links look good in chats and social apps.

#### Acceptance Criteria

1. WHEN 请求目标为 `public` 且 `published` 的 Entry 的 URL,THE Preview_Injector SHALL 在返回的 `index.html` 中仅注入该 Entry 对应语言的标题、描述和 Open Graph 标签,不注入正文。
2. WHERE 该 Entry 的封面图属于 `public` bucket,THE Preview_Injector SHALL 在 Open Graph 标签中包含封面图 URL。
3. IF 请求目标为 `members`、`draft` 或不存在的 Slug,THEN THE Preview_Injector SHALL 返回通用 `index.html`,其状态码和内容与不存在的 Slug 的响应完全一致,不含该 Entry 的任何标题、描述或封面信息。
4. THE Preview_Injector SHALL 对注入到 HTML 的文本做 HTML 转义,使 `<`、`>`、`&`、`"`、`'` 不能形成标签或属性注入。
5. THE Life_Record_Site SHALL 不使用 Node.js 服务端渲染实现该功能。

### Requirement 23: 搜索引擎与爬虫策略

**User Story:** As an Owner, I want search engines to index my public content while AI trainers and abusive scrapers are blocked, so that I get discovery without feeding scrapers or exhausting 3Mbps.

#### Acceptance Criteria

1. THE Nginx_Gateway SHALL 提供 `/robots.txt`,允许 Googlebot、Baiduspider 和 Bingbot 抓取公开内容,并声明 sitemap 地址。
2. THE robots.txt SHALL 对 GPTBot、ClaudeBot、CCBot、Google-Extended、Bytespider 及 Owner 后续添加的 AI_Crawler 声明 Disallow。
3. THE Nginx_Gateway SHALL 对包括 AI_Crawler 在内的所有客户端返回 `/robots.txt`,状态码为 200,不受 User-Agent 过滤和限速规则的影响。
4. WHEN 请求的 User-Agent(不区分大小写)包含 GPTBot、ClaudeBot、CCBot、Bytespider 或 Owner 后续添加的 AI_Crawler 名称,且请求路径不是 `/robots.txt`,THE Nginx_Gateway SHALL 返回 403 状态码。
5. THE Life_Record_Site SHALL 将 Google-Extended 仅通过 robots.txt 控制,不为其配置 User-Agent 匹配规则,因为 Google-Extended 只是 robots.txt 令牌,不会出现在 HTTP User-Agent 中。
6. THE Nginx_Gateway SHALL 使用 limit_req 和 limit_conn 对单一来源 IP 的请求速率和并发连接数做限制,默认值为每秒 10 个请求(突发 20)和 20 个并发连接(默认值,可通过配置调整)。
7. THE Nginx_Gateway SHALL 通过 `limit_req_status 429` 和 `limit_conn_status 429` 配置,使超出限制的请求返回 429 状态码,而不是 Nginx 默认的 503。
8. THE Nginx_Gateway SHALL 不因 User-Agent 过滤规则拒绝 Search_Engine_Crawler。
9. THE Backend_API SHALL 保证 sitemap 仅包含 `public` 且 `published` 的 Entry 的 URL,无论请求是否登录;THE robots.txt 和 sitemap SHALL 不暴露 `members` 内容的 URL。
10. THE Life_Record_Site SHALL 在文档中说明:公开内容无法被完全保护,伪造 User-Agent 的抓取只能被限速而不能被阻止,Owner 不希望被抓取的内容应设为 `members`。
11. THE Life_Record_Site SHALL 将公开页面是否迁移到 Nuxt 以改善 Baidu 对 SPA 的收录作为已接受的未来选项,本期不实施。

### Requirement 24: 后端技术约束

**User Story:** As an Owner, I want a simple single-process backend, so that one person can operate it on a 4C4G server.

#### Acceptance Criteria

1. THE Backend_API SHALL 使用 Java 21 和 Spring Boot 3 实现,并作为单个可部署的模块化单体。
2. THE Backend_API SHALL 按功能包(如 content、media、auth)组织模块,不使用微服务、Spring Cloud 或 Spring Modulith。
3. THE Backend_API SHALL 使用 MyBatis-Plus 访问 MySQL 8,并使用 Flyway 管理数据库结构迁移。
4. THE Backend_API SHALL 使用进程内缓存,初期不依赖 Redis;缓存默认最多 1000 条、默认过期时间 5 分钟(默认值,可通过配置调整)。
5. WHEN `PUT /api/entries/{slug}` 或 `DELETE /api/entries/{slug}` 成功,THE Backend_API SHALL 使与该 Entry、Timeline、Tag 计数相关的缓存条目失效。
6. THE Backend_API SHALL 通过 springdoc-openapi 发布 OpenAPI 文档。
7. THE Backend_API SHALL 配置 JVM 与 MySQL 内存参数,使 Backend_API、MySQL 和 Nginx_Gateway 在 4GB 内存服务器上同时运行;默认值为 JVM 最大堆 1GB、MySQL InnoDB buffer pool 1GB(默认值,可通过配置调整)。
8. THE Backend_API SHALL 提供 `/health` 健康检查端点;WHEN 数据库可连接,THE Backend_API SHALL 返回 200 状态码;IF 数据库不可连接,THEN THE Backend_API SHALL 返回 503 状态码。
9. THE `/health` 响应 SHALL 不包含版本号、连接串或其他内部配置信息。

### Requirement 25: 部署与本地预览

**User Story:** As an Owner, I want the same compose stack locally and in production, so that I can preview a post before publishing it.

#### Acceptance Criteria

1. THE Life_Record_Site SHALL 使用 Docker、Docker Compose 和 Nginx_Gateway 部署,Nginx_Gateway 作为唯一对外入口。
2. THE Life_Record_Site SHALL 在 `deploy/` 提供本地 docker compose 配置,在 Owner 本机启动完整站点(Backend_API、MySQL、Nginx_Gateway、Frontend_App)。
3. WHEN Owner 将草稿或文章发布到本地环境,THE Frontend_App SHALL 在本地站点展示与线上一致的渲染结果。
4. THE Life_Record_Site SHALL 在 `deploy/` 提供生产 docker compose 配置,该配置引用 Image_Registry 中的镜像而不在服务器上构建镜像。
5. THE 生产 docker compose 配置 SHALL 仅向公网发布 Nginx_Gateway 的 80/443 端口,MySQL 和 Backend_API 端口不向公网发布。

### Requirement 26: 单一代码仓库(Monorepo)结构

**User Story:** As an Owner, I want one code repository with clear top-level folders, so that a single maintainer can change frontend, backend and deployment together while keeping the architecture separated.

#### Acceptance Criteria

1. THE Code_Repo SHALL 在顶层包含 `backend/`、`frontend/`、`cli/`、`deploy/` 和 `.github/` 目录。
2. THE Life_Record_Site SHALL 保持前后端分离架构:Frontend_App 通过 HTTP 调用 Backend_API,两者各自独立构建为容器镜像。
3. THE Content_Repo SHALL 作为独立于 Code_Repo 的私有仓库存在,Code_Repo 不保存 Markdown 内容文件。
4. WHEN 推送的变更仅涉及 `frontend/` 目录,THE CI_Pipeline SHALL 仅构建 Frontend_App 镜像,不构建 Backend_API 镜像。
5. WHEN 推送的变更仅涉及 `backend/` 目录,THE CI_Pipeline SHALL 仅构建 Backend_API 镜像,不构建 Frontend_App 镜像。
6. WHEN 推送的变更同时涉及 `frontend/` 和 `backend/` 目录,THE CI_Pipeline SHALL 构建两个镜像。
7. WHEN 推送的变更涉及 `deploy/` 目录,THE CI_Pipeline SHALL 触发一次部署。
8. WHEN 推送的变更仅涉及 `cli/` 或文档文件,THE CI_Pipeline SHALL 不构建镜像也不触发部署。
9. THE CI_Pipeline SHALL 使用 GitHub Actions 的路径过滤(path filters)实现上述触发条件。

### Requirement 27: CI/CD 自动部署

**User Story:** As an Owner, I want every push to main to build, deploy and verify automatically with automatic rollback, so that releasing never requires logging in to the server or compiling there.

#### Acceptance Criteria

1. WHEN 代码推送到 `main` 分支且变更命中 Requirement 26 的路径过滤,THE CI_Pipeline SHALL 构建受影响的镜像,并以提交 SHA 和 `latest` 两个 Image_Tag 推送到 Image_Registry。
2. WHEN 镜像推送完成,THE CI_Pipeline SHALL 使用 CI_SSH_Key 通过 SSH 登录 Prod_Server,并运行 `docker compose pull` 和 `docker compose up -d`。
3. WHERE 某个镜像在本次推送中未被重新构建,THE Deploy_Script SHALL 沿用 Prod_Server 当前正在运行的该镜像的 Image_Tag。
4. WHEN `docker compose up -d` 完成,THE Deploy_Script SHALL 轮询 `/health` 直到返回 200 或达到超时时间;轮询间隔默认 2 秒,超时时间默认 60 秒(默认值,可通过配置调整)。
5. WHEN 健康检查通过,THE Deploy_Script SHALL 清理 Prod_Server 上不再使用的旧镜像,但保留当前和上一个版本的镜像以便回滚。
6. THE Prod_Server SHALL 不编译任何代码,不保存源代码和 Git 凭据,仅保存 `deploy/` 中的部署文件和 `.env`。
7. IF 构建或镜像推送步骤失败,THEN THE CI_Pipeline SHALL 将工作流标记为失败,且不连接 Prod_Server,使 Prod_Server 上正在运行的版本保持不变。
8. IF 新容器在超时时间内未通过健康检查,THEN THE Deploy_Script SHALL 自动回滚到部署前的 Image_Tag,在回滚后再次校验 `/health`,并以非零退出码结束。
9. THE Deploy_Script SHALL 可重复执行,对同一 Image_Tag 重复部署得到相同的运行状态。
10. THE Rollback_Script SHALL 通过重新部署较早提交 SHA 的 Image_Tag 完成回滚,并支持由 Owner 手动指定提交 SHA 执行;IF 指定的 Image_Tag 在 Image_Registry 中不存在,THEN THE Rollback_Script SHALL 以非零退出码结束并保持当前运行版本不变。
11. THE CI_Pipeline SHALL 仅从 GitHub Secrets 读取 CI 所需的密码、令牌和密钥。
12. THE CI_SSH_Key SHALL 为 CI_Pipeline 专用,独立于 Owner 的个人 SSH 密钥,也独立于 AI_Assistant 使用的任何密钥。
13. THE Life_Record_Site SHALL 不将密码、令牌和密钥写入 Code_Repo,`.env.example` 仅包含占位符。
14. IF Backend_API 或其他服务缺少必需的环境变量,THEN THE 该服务 SHALL 启动失败并输出缺失变量的名称,不使用默认密码或默认密钥。
15. THE Publish_CLI SHALL 通过 Publish_Token 调用 Backend_API 发布内容,本期内容发布不使用 SSH 或 CI_Pipeline。
16. THE Publish_Command SHALL 仅依赖 Markdown 和 Publish_Token,不依赖本地媒体文件,以便未来由 CI 触发内容发布。
17. THE Life_Record_Site SHALL 将"推送 Content_Repo 后由工作流自动发布内容"记录为未来选项,本期不实施,首次上线之后再考虑。

### Requirement 28: 服务器 SSH 访问与运维脚本

**User Story:** As an Owner, I want SSH locked to key-only root login with brute-force protection and idempotent ops scripts, so that the server stays operable while the known root-access risk is explicitly recorded.

#### Acceptance Criteria

1. THE Prod_Server SHALL 仅允许 ed25519 密钥认证方式的 SSH 登录,并将 sshd 配置为 `PasswordAuthentication no`。
2. THE Prod_Server SHALL 将 sshd 配置为 `PermitRootLogin prohibit-password`,使 root 只能通过密钥登录。
3. THE Prod_Server SHALL 运行 fail2ban 保护 SSH,默认值为 10 分钟内失败 5 次即封禁来源 IP 1 小时(默认值,可通过配置调整)。
4. THE Prod_Server SHALL 保持 SSH(22 端口)对公网可达,原因是 GitHub Actions 的出口 IP 不固定,无法将 22 端口限制为固定来源。
5. THE Life_Record_Site SHALL 将"SSH 使用 root 账号且 22 端口对公网开放"记录为已接受风险(ACCEPTED RISK),并注明接受原因为 Owner 当前选择保持 root 登录、且 CI 出口 IP 不固定;缓解措施为仅密钥登录和 fail2ban;是否以及何时改用非 root 部署用户,后续再说。
6. THE Life_Record_Site SHALL 要求 Owner 个人 SSH 私钥仅保存在 Owner 本机 `~/.ssh`,并在本机 SSH 配置中使用主机别名 `yookeii-prod`。
7. THE Ops_Scripts SHALL 包含部署、回滚、备份、恢复、日志查看和健康检查脚本,且每个脚本在重复执行时得到相同的最终状态。
8. IF Ops_Scripts 中的任一脚本执行失败,THEN THE 该脚本 SHALL 以非零退出码结束并输出失败原因。
9. THE Ops_Scripts SHALL 不删除任何已有备份。

### Requirement 29: AI 助手运维边界

**User Story:** As an Owner, I want the AI assistant limited to read-only diagnosis by default, so that I gain help with troubleshooting without exposing credentials or risking data.

#### Acceptance Criteria

1. THE CI_Pipeline SHALL 完成常规部署,使 AI_Assistant 无需为部署登录 Prod_Server。
2. THE AI_Assistant SHALL 将对 Prod_Server 的默认访问限定为只读诊断,范围为查看日志、容器状态、健康检查结果、磁盘用量和内存用量。
3. THE AI_Assistant SHALL 不读取、不存储私钥、密码、Token 和 `.env` 中的密钥值,也不将任何凭据写入仓库、steering 或 spec 文件。
4. WHEN AI_Assistant 将执行写入或破坏性操作(包括删除 volume、`docker compose down -v`、修改数据库结构或数据、删除备份、清理对象存储文件),THE AI_Assistant SHALL 先确认存在可用备份:创建时间在 24 小时以内、文件大小大于 0 且已通过完整性校验。
5. WHEN AI_Assistant 将执行写入或破坏性操作,THE AI_Assistant SHALL 在当前对话中针对该条命令获得 Owner 的明确确认后再执行。
6. IF 不存在可用备份或未获得 Owner 对该条命令的明确确认,THEN THE AI_Assistant SHALL 不执行该写入或破坏性操作。
7. WHEN AI_Assistant 将执行包含 `ssh`、`scp`、`sftp` 或主机别名 `yookeii-prod` 的命令,THE PreToolUse_Hook SHALL 在执行前提示 Owner 确认。
8. IF Owner 拒绝确认或在 60 秒内未响应,THEN THE PreToolUse_Hook SHALL 阻止该命令执行。
9. THE Life_Record_Site SHALL 提供运维手册(runbook)steering 文件,记录本需求中的 SSH 访问规则、AI_Assistant 访问边界和 Ops_Scripts 用法。

### Requirement 30: 备份与恢复

**User Story:** As an Owner, I want automated backups and a tested restore, so that the users table and my media survive a server loss.

#### Acceptance Criteria

1. WHEN 每日备份时间到达,THE Ops_Scripts SHALL 导出 MySQL 数据库(含 users 表)并上传到云存储;每日备份时间默认为 Asia/Shanghai 时区 03:00(默认值,可通过配置调整)。
2. WHEN 数据库导出完成,THE Ops_Scripts SHALL 校验备份文件大小大于 0 且压缩包完整性通过,校验通过后再上传。
3. IF 数据库备份、校验或上传失败,THEN THE Ops_Scripts SHALL 以非零退出码结束并记录失败原因,且保留此前已有的全部备份。
4. THE Life_Record_Site SHALL 将备份保留周期默认设为 30 天,通过云存储生命周期规则实施,而不是由 Ops_Scripts 删除(默认值,可通过配置调整)。
5. THE Life_Record_Site SHALL 提供恢复脚本和恢复演练步骤,恢复脚本将备份恢复到空数据库;并要求在上线前至少完成一次成功的恢复演练,演练后 `/health` 返回 200 且 users 表中的 Owner 记录存在。
6. THE Content_Repo SHALL 位于 Owner 本机,由 Owner 手动推送到 Content_Repo_Remote 作为文本内容的备份;Prod_Server SHALL 不推送 Content_Repo,也不保存 Git 凭据。
7. WHEN Owner 运行 Publish_Command 时检测到 Content_Repo 存在尚未推送到 Content_Repo_Remote 的提交,THE Publish_Command SHALL 输出提示,且该提示不改变命令的退出码。
8. THE Life_Record_Site SHALL 将照片和视频原件至少一份位于当前云存储之外的额外副本作为 Owner 的手动职责,见 Requirement 12 第 4 条。

### Requirement 31: 项目初始化与首次上线

**User Story:** As an Owner, I want a defined first-launch checklist, so that the new project goes from an empty repository to a running, documented site in a repeatable way.

#### Acceptance Criteria

1. THE Code_Repo SHALL 包含 Requirement 26 规定的顶层目录,且 `backend/`、`frontend/`、`cli/`、`deploy/`、`.github/` 各自包含可构建或可执行的最小骨架。
2. THE Prod_Server SHALL 在首次部署前已安装 Docker 与 Docker Compose,并已放置 `deploy/` 中的部署文件和已填写的 `.env`。
3. WHEN Backend_API 首次连接空数据库启动,THE Backend_API SHALL 通过 Flyway 基线(baseline)迁移创建全部数据表。
4. WHEN 首次代码推送到 `main` 分支,THE CI_Pipeline SHALL 完成镜像构建、推送、SSH 部署和健康检查,并以成功状态结束。
5. WHEN Owner 在 Prod_Server 上通过 User_CLI 创建角色为 `owner` 的用户,THE User_CLI SHALL 在 users 表中写入该用户。
6. WHEN 首次部署完成,THE Backend_API SHALL 使 `/health` 端点返回 200 状态码。
7. THE Code_Repo SHALL 包含 README,说明系统架构、顶层目录、本地预览方法和部署流程。
8. THE Code_Repo SHALL 包含 Requirement 29 规定的运维手册(runbook)steering 文件。

## 开放问题

以下事项仍未决定或只是暂定,本稿不做假设。

- **OQ-3 Entry_Type 清单与 Frontmatter 字段表**:除 `article`、`note`、`gallery`、`milestone`、`demo` 外是否还有类型;各类型的必填/选填字段、Tag 的书写方式、`private`、`draft`、`occurredAt`、`precision`、封面图、caption 的具体字段名与格式尚未确定。同时待定:媒体在 Markdown 中如何以 Media_ID/Storage_Key 引用(行内图片语法、Frontmatter 媒体清单,或两者结合),`media upload` 写回的元数据字段(含 Uploaded_At)放在何处,以及未指定 Entry_Status 时默认取 `draft` 是否确认(Requirement 5 第 9 条)。决定时机:撰写内容格式时由 Owner 决定。
- **OQ-5 Timeline 视觉细节与"跳转到日期"的 UI 形式**:时间线的节点样式、日期显示位置、跳转控件(日期选择器、年份侧边栏、滑块等)未定。决定时机:实现阶段。
- **OQ-6 云存储提供者**:暂定候选为七牛云或阿里云 OSS,尚未最终选定;公开与私有 bucket 是否使用同一家,以及 CDN 选型,同样未定。Media_Storage 提供者接口保持可替换(Requirement 10 第 12 条)。
- **OQ-8 防盗链与公开/私有引用检查的细则**:Referer 白名单是否允许空 Referer(影响直接打开图片链接和部分 App 内浏览器),以及公开 Entry 引用私有媒体时"报错中止"还是"仅警告"(本稿按"报错中止"撰写)。决定时机:Owner 实测真实行为后决定。
- **OQ-9 搜索的实现方式**:搜索范围已定为本期仅中文(见 Requirement 20 第 9 条),此处只剩实现方式待设计阶段确定,例如 MySQL FULLTEXT ngram 与简单 LIKE 的取舍,以及后续扩展日文、英文搜索时的方案。

## 已决定事项

以下为 Owner 已回答或已推迟的事项,括号内为原开放问题编号。

- **HTTPS(原 OQ-1)**:已决定。现有服务器的站点和域名已完成备案,HTTPS 已配置,登录和 `members` 内容可启用(见 Requirement 4)。保留一个简单的配置开关作为失败安全:未声明 HTTPS 时登录和 `members` 内容保持关闭。新 Nginx_Gateway 与现有 HTTPS 配置如何共存,留给 design.md。
- **原文语言(原 OQ-2)**:已决定。每个 Entry 的原文语言为中文(`zh`)。Original_Language 保留为存储字段,当前取值固定为 `zh`,Frontmatter 不需要 `originalLanguage`。
- **"AI translated" 标记(原 OQ-4)**:已决定,通过删除解决。翻译在本地完成并作为普通 Language_Version 发布,产品中没有"AI translated"概念;服务端不调用任何 LLM 或翻译服务。
- **数值参数(原 OQ-7)**:已决定,接受正文中的全部默认值;日后可通过配置调整。固定值仍为:Signed_URL 有效期 1 小时、PreToolUse 确认超时 60 秒、破坏性操作前备份新鲜度 24 小时。
- **非 root 部署用户(原 OQ-10)**:暂时保持使用 root,后续再说。这是已接受的风险(见 Requirement 28),不是当前需要回答的问题。
- **推送触发的内容发布(原 OQ-11)**:推迟到首次上线之后。保留为未来选项(见 Requirement 27 第 17 条)。
- **Media_ID 与存储布局(原 OQ-12)**:已决定。Media_ID 为 ULID;另在独立列 Uploaded_At 中保存精确到秒的上传时间,作为冗余记录;对象 key 为 `yyyy/MM/<ULID>.<ext>`,年月取自上传时间;支持的扩展名默认为图片 jpg、jpeg、png、webp、gif,视频 mp4、mov、webm,列表为配置项,Owner 可按需调整。
- **搜索语言范围(原 OQ-9 的一部分)**:已决定。搜索本期仅支持中文内容,日文和英文搜索后续再扩展。站点的三种界面语言和三种内容语言版本不变。
