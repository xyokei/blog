# Life Record Site

单一所有者的个人"人生记录"网站:以时间线记录文章、短笔记、照片/视频集、里程碑和 Demo 链接。

- 后端:Java 21 + Spring Boot 4(模块化单体),MyBatis-Plus + MySQL 8 + Flyway
- 前端:Vue 3 + TypeScript + Vite + Vue Router + Pinia + Tailwind(SPA)
- 内容的事实来源是另一个私有仓库(Content_Repo)里的 Markdown 文件,数据库只是可重建的索引
- 媒体文件只存放在云存储,服务器只保存引用

需求、设计与任务计划见 `.kiro/specs/life-record-site/`。

## 目录结构

```
blog/
├── pom.xml                  # Maven 根聚合:模块 backend/core、backend/app、cli;统一管理依赖版本
├── backend/
│   ├── core/                # 纯 Java 库(不依赖 Spring),后端与 CLI 共用
│   │                        #   Slug、发生时间与精度、ULID/Storage_Key、可见性判定、
│   │                        #   Cursor、Markdown/Frontmatter 解析与输出、发布载荷校验
│   └── app/                 # Spring Boot 应用(打包为 app.jar,也包含 User_CLI)
│       └── src/main/java/app/liferecord/
│           ├── auth/                # 登录、JWT、Publish_Token、登录限速
│           ├── content/visibility/  # 唯一的访问判定(VisibilityPolicy)
│           ├── content/query/       # 只读查询:Timeline、列表、详情、Tag 筛选
│           ├── content/write/       # PUT/DELETE 写入事务
│           ├── tag/                 # Tag 与各语言显示名
│           ├── search/              # 搜索(本期仅中文)
│           ├── feed/                # RSS 与 sitemap
│           ├── preview/             # 分享预览:向 index.html 注入 Open Graph 标签
│           ├── media/               # 媒体引用、Storage_Key、私有媒体签名链接
│           ├── usercli/             # 服务器上创建用户、修改密码的命令
│           ├── health/              # 健康检查
│           └── common/              # 异常映射、配置属性、客户端 IP、缓存、请求 ID
├── cli/                     # Publish_CLI(本地运行,命令 lr):media upload / publish / media verify / check
├── frontend/                # Vue 3 前端(待搭建)
├── deploy/                  # 部署:docker compose、Nginx 网关配置、部署/回滚/备份/恢复脚本,以及部署文档
├── docs/                    # 其他说明文档(架构、开发指南、选型记录等)
├── .github/workflows/       # GitHub Actions:测试、构建镜像推送 ghcr.io、SSH 部署
├── .kiro/
│   ├── specs/               # 需求(requirements)、设计(design)、任务(tasks)
│   ├── steering/            # 给 AI 助手的长期约定(如文档存放位置)
│   └── hooks/               # AI 助手的自动化钩子
├── .editorconfig            # 统一编辑器的编码、换行、缩进
└── .gitignore
```

文档约定:部署相关文档写在 `deploy/`,其余说明文档写在 `docs/`。

## 本地构建

需要 JDK 21+ 和 Maven 3.9+。在仓库根目录执行:

```bash
mvn -B verify
```
