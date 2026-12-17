# Life Record Site

单一所有者的个人"人生记录"网站:以时间线记录文章、短笔记、照片/视频集、里程碑和 Demo 链接。

- 后端:Java 21 + Spring Boot 4(模块化单体),MyBatis-Plus + MySQL 8 + Flyway
- 前端:Vue 3 + TypeScript + Vite + Vue Router + Pinia + Tailwind(SPA)
- 内容的事实来源是另一个私有仓库(Content_Repo)里的 Markdown 文件,数据库只是可重建的索引
- 媒体文件只存放在云存储(阿里云 OSS),服务器只保存引用
- 站内没有编辑器:在本地写 Markdown,用命令行工具发布

需求、设计与任务计划见 `.kiro/specs/life-record-site/`。

## 功能

**内容**
- 五种条目类型:`article` 文章、`note` 短笔记、`gallery` 相册、`milestone` 里程碑、`demo` 演示链接
- 发生时间可以只精确到年或月,按精度显示
- 三种语言:中文(原文)、日文、英文。缺少某个语言版本时回退到中文,并提示"暂无该语言版本"
- 标签:稳定的 key 加各语言的显示名
- 图片点击放大,视频用浏览器原生播放器
- Markdown 渲染带代码高亮,并对 HTML 做净化

**浏览**
- 时间线首页,向下滚动自动加载;可按年、月跳转
- 按标签浏览、搜索(目前只搜索中文版本)
- RSS 与 sitemap,分享链接时带标题、描述和封面的预览
- 深色模式(首次按系统偏好),手机、平板、桌面自适应

**权限**
- 三种访问者:未登录、Member(受邀成员)、Owner(你自己)
- 文章只有两种状态:发布和隐藏。隐藏的文章不在服务器上,`private: true` 的发布内容需要登录后才能看
- 没有注册功能。账号由你在服务器上用命令行创建
- 发布用独立的令牌,只能写内容和读媒体记录,不能登录或做其他操作

**媒体**
- 每个媒体有随机 ID,对象存储路径为 `yyyy/MM/<ID>.<扩展名>`,不含原始文件名
- 公开图片上传前自动去掉 GPS 等位置和设备信息,并复检
- 私有媒体放在私有 bucket,只通过 1 小时有效的签名链接访问
- 上传流量不经过服务器,直接从你的电脑传到 OSS

## 工作流程

```
你的电脑
 ├─ Markdown 文件(内容仓库)
 │     │
 │     ├─ lr media upload ── 图片、视频文件 ──>  OSS(对象存储)
 │     │       └─ 同时改写这篇 Markdown:本地路径变成 media:<ID>,并记录宽高等信息
 │     │
 │     ├─ lr publish ─────── 文字内容与元数据 ─>  你的后端 ──> MySQL
 │     │
 │     └─ git push ───────── 整个内容仓库 ─────>  私有 Git 仓库(只做备份和历史)
 │
前端 ── 读取接口 ──> 后端 ── 页面;图片走公开 CDN 域名,私有图片走签名链接
```

三个命令传到不同的地方,互不依赖:

| 命令 | 传什么 | 传到哪 |
|---|---|---|
| `lr media upload` | 图片、视频文件本身 | 对象存储 OSS,不经过你的服务器 |
| `lr publish` | 文章的文字和元数据 | 后端接口,存入 MySQL;不上传任何媒体,也不碰 Git |
| `git push` | 整个内容仓库(只有文字) | 私有 Git 仓库,手动执行,`lr` 不会碰 Git |

发一篇带图片的文章:
1. 在内容仓库里写好 Markdown,图片用相对路径引用。
2. `lr media upload 文章.zh.md`:上传媒体,并把 Markdown 里的引用改成 `media:<ID>`。
3. `lr publish 文章.zh.md`:把文章发布到后端,页面上就能看到。
4. `git commit` 并 `git push` 内容仓库做备份。服务器上不保存任何 Git 凭据。

要点:
- **内容以 Markdown 为准**。数据库只是索引,清空后把整个目录重新 `lr publish` 一遍就能完整重建,内容没变的条目会返回 `unchanged`,没有副作用
- **文章靠固定的 `id` 对应**,不是文件名。改内容是原地更新,改文件名只改网址;`id` 在首次发布时自动写入中文版文件
- **隐藏就是从服务器移除**:把 `status` 改成 `hidden` 再发布,文章从数据库里删除,本地文件和 git 历史都还在。直接删本地文件不会同步到服务器,要先设为隐藏并发布,再删文件
- 指定单个文件发布时,同目录下同一篇文章的其他语言文件会自动一起带上,不会误删翻译
- 同一篇文章的各语言版本是同目录下的多个文件:`<slug>.zh.md`、`<slug>.ja.md`、`<slug>.en.md`
- 内容仓库是独立的私有仓库,只放文字,不放图片和视频。本仓库里的 `content-dev/` 只是本地测试用的示例,已被 `.gitignore` 忽略
- 只有文字、没有图片的文章可以跳过第 2 步

## 文章格式

文件名:`<slug>.<语言>.md`,例如 `trip-to-kyoto.zh.md`。slug 只能用小写字母、数字和连字符。

```markdown
---
id: 01J9Z3K4M5N6P7Q8R9S0T1V2W3   # 文章的固定标识,首次 lr publish 时自动生成并写回,不要修改
type: article            # article | note | gallery | milestone | demo
occurredAt: "2024-04"    # 与 precision 对应:YYYY | YYYY-MM | YYYY-MM-DD
precision: month         # day(默认)| month | year
status: published        # published 发布 | hidden 隐藏;不写按隐藏
private: false           # true 表示登录后才可见
title: 京都之行
summary: 一句话摘要        # 列表描述和分享预览
tags:
  - { key: travel, label: 旅行 }
cover: 01J9Z3K4M5N6P7Q8R9S0T1V2W3   # 封面的媒体 ID,必须出现在 media 里
demo:                    # 仅 type 为 demo 时使用
  url: https://example.com/demo
---
正文。引用已上传的图片:![日落](media:01J9Z3K4M5N6P7Q8R9S0T1V2W3)

站内链接:[另一篇文章](entry:other-slug)
本地图片(上传前):![日落](../../media-src/sunset.jpg)
```

- `.zh.md` 写全部字段;`.ja.md`、`.en.md` 只写 `title`、`summary`、`tags`(key 加翻译后的 label)和正文
- `id` 只写在中文版里,不展示。服务器靠它认出"这是同一篇文章",所以改文件名(网址)不会产生新文章
- `status: hidden`(或不写)表示隐藏:`lr publish` 会把它从服务器上移除,本地文件保留。改回 `published` 再发布就重新上线
- `media:` 区块由 `lr media upload` 自动追加,不用手写
- 中文版本必须存在,日文和英文版本可以没有

## 命令行工具 lr

在 IDEA 里运行 `app.liferecord.cli.Lr`,工作目录设为仓库根目录。

| 命令 | 作用 |
|---|---|
| `lr publish <文件或目录>...` | 解析、校验并同步:`published` 的文章发布到服务器,`hidden` 的从服务器移除。缺少 `id` 时自动生成并写回文件。失败时汇总列出,退出码非零。默认发布到本地;生产要加 `--prod` |
| `lr media upload <文件.md>...` | 上传文章里的本地图片和视频,并把引用和元数据写回 Markdown。加 `--private` 上传到私有 bucket,加 `--dry-run` 只做剥离和复检不上传 |
| `lr media verify` | 对比 bucket 里的对象和数据库里的媒体记录(尚未实现) |
| `lr check` | 检查内容仓库里是否混入了图片或视频(尚未实现) |

环境变量(放在你自己电脑上,不要写进仓库):

| 变量 | 用途 |
|---|---|
| `LR_API_BASE_LOCAL`、`LR_PUBLISH_TOKEN_LOCAL` | 发布到本地后端 |
| `LR_API_BASE_PROD`、`LR_PUBLISH_TOKEN_PROD` | 发布到生产(需 `--prod`) |
| `OSS_ENDPOINT`、`OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET` | 上传媒体用的子账号,只给 Put 和 List 权限,不给 Delete |
| `OSS_BUCKET_PUBLIC`、`OSS_BUCKET_PRIVATE` | 公开与私有 bucket 名称 |

## 本地开发

1. 启动 MySQL:
   ```bash
   cd deploy
   docker compose -f docker-compose.dev-infra.yml --env-file local.env up -d
   ```
   `deploy/local.env` 保存本地用的环境变量(已被 `.gitignore` 忽略),参考 `local.env.example`。
2. 在 IDEA 里运行后端 `app.liferecord.Application`(JDK 21),运行配置里的环境变量选择 `deploy/local.env`。
   - 默认端口 8080,健康检查 `http://localhost:8080/health`
   - `local.env` 里的 `SPRING_PROFILES_ACTIVE=dev` 会开启接口文档:`http://localhost:8080/swagger-ui.html`
3. 创建账号:新建运行配置,主类仍是 `Application`,Active profiles 填 `usercli`,Program arguments 填 `create-user --username 用户名 --role owner`,在控制台输入密码(至少 12 位)。
4. 前端:
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
   开发服务器 `http://localhost:5173`,`/api` 自动代理到 8080。
5. 发布测试内容:运行 `lr publish content-dev`(环境变量同样选 `deploy/local.env`)。

构建后端:`mvn -B package`,需要 JDK 21+ 和 Maven 3.9+。

## 目录结构

```
blog/
├── pom.xml                  # Maven 根聚合:模块 backend/core、backend/app、cli;统一管理依赖版本
├── backend/
│   ├── core/                # 纯 Java 库(不依赖 Spring),后端与 CLI 共用
│   │                        #   Slug、发生时间与精度、ULID/Storage_Key、可见性判定、
│   │                        #   Cursor、Markdown/Frontmatter 解析与输出、媒体引用写回、批量发布
│   └── app/                 # Spring Boot 应用(打包为 app.jar,也包含 User_CLI)
│       └── src/main/java/app/liferecord/
│           ├── auth/                # 登录、JWT、Publish_Token、登录限速
│           ├── content/visibility/  # 唯一的访问判定(VisibilityPolicy)
│           ├── content/query/       # 只读查询:Timeline、列表、详情
│           ├── content/write/       # PUT/DELETE 写入事务
│           ├── tag/                 # Tag 与各语言显示名
│           ├── search/              # 搜索(目前仅中文)
│           ├── feed/                # RSS 与 sitemap
│           ├── preview/             # 分享预览:向 index.html 注入 Open Graph 标签
│           ├── media/               # 媒体引用、Storage_Key、私有媒体签名链接
│           ├── usercli/             # 服务器上创建用户、修改密码的命令
│           ├── health/              # 健康检查
│           └── common/              # 异常映射、配置属性、客户端 IP、缓存、请求 ID
├── cli/                     # Publish_CLI(本地运行,命令 lr)
├── frontend/                # Vue 3 前端
│   └── src/{api,stores,composables,components,views,router,i18n,styles}
├── content-dev/             # 本地测试用的示例内容(已被 .gitignore 忽略)
├── deploy/                  # 本地基础设施、环境变量模板、上线准备清单(部署脚本待补)
├── docs/                    # 其他说明文档
├── .github/workflows/       # GitHub Actions(待补)
├── .kiro/
│   ├── specs/               # 需求(requirements)、设计(design)、任务(tasks)
│   ├── steering/            # 给 AI 助手的长期约定
│   └── hooks/               # AI 助手的自动化钩子
├── .editorconfig
└── .gitignore
```

文档约定:部署相关文档写在 `deploy/`,其余说明文档写在 `docs/`。

## 当前进度

**已完成**
- 后端:登录与权限、发布接口、Timeline、列表、详情、标签、搜索、RSS、sitemap、分享预览、媒体 URL 与签名链接
- 前端:时间线、详情、标签、搜索、登录、三语言、深色模式
- 命令行:`lr publish`、`lr media upload`

**还没做**
- 部署:Dockerfile、compose、Nginx 网关、GitHub Actions、部署与回滚脚本、备份与恢复脚本、运维手册
- 命令行:`lr media verify`、`lr check`
- 自动化测试和架构约束检查:按决定暂时跳过
- `backend/openapi.json`:前端的 API 类型目前是手写的,接口稳定后可导出生成

**还没在真实环境验证**
- 私有媒体的签名链接
- 公开图片的元数据剥离(建议用一张带 GPS 的照片先跑 `--dry-run`)
- 对象存储的上传

## 文档索引

| 文档 | 内容 |
|---|---|
| `.kiro/specs/life-record-site/` | 需求、设计、任务计划 |
| `deploy/preparation.md` | 上线前要准备的服务器、域名、存储,以及需要你回复的事项 |
| `docs/auth-models-notes.md` | 权限方案思考记录(RBAC、主体与身份、多租户) |
| `docs/cross-system-login-notes.md` | 两个系统联合登录的方案与取舍 |
| `docs/self-hosted-tunnel-notes.md` | 自建内网穿透(支付回调用),待办 |
| `docs/payment-starter-notes.md` | 自己写支付 Spring Boot Starter 的练习计划 |
