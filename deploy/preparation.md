# 上线准备清单:服务器、域名、存储

这份文档列出上线前需要准备的东西和需要你拍板的决定。每个"待确认"项后面有我推荐的默认做法,
你回复"同意默认"就按默认走,不同意的写在"你的答复"一栏。依据是 `.kiro/specs/life-record-site/design.md` 的 2.3、5、7 和 13 节。

## 1. 整体结构

```
浏览器 ──HTTPS──> 域名 ──> 服务器(宿主机 Nginx:证书 + 80/443)
                              └─> Gateway 容器(限速、拦爬虫、预览改写)127.0.0.1:8080
                                    ├─> Frontend 容器(静态页面)
                                    └─> Backend 容器 ──> MySQL 容器
图片/视频 ──────> 媒体域名(CDN / OSS 自定义域名) ──> 对象存储(公开 bucket / 私有 bucket)
你的电脑 ──lr publish──> 站点 API(文字内容) ;  ──lr media upload──> 对象存储(媒体文件,不经过服务器)
```

服务器只存数据库和文字内容的索引。媒体文件不经过服务器,所以服务器带宽和磁盘压力很小。

## 2. 服务器

| 项目 | 要求 / 推荐 | 你的答复 |
|---|---|---|
| 配置 | 2 核 4 GB 内存即可。内存预算见 design 7.6:MySQL 1.5G、后端 1.5G、其余约 0.5G | |
| 系统 | 常见的 Linux 发行版(Ubuntu 22.04 / Debian 12 等) | 当前系统是? |
| 软件 | Docker 与 Docker Compose v2、宿主机 Nginx、certbot(如果用 Let's Encrypt)、rclone(备份上传)、cron | 已装哪些? |
| 磁盘 | 数据库和本地备份会增长,建议至少 40 GB 可用。脚本不会自动删除本地备份 | |
| Swap | 建议额外配置 1 GB,`vm.swappiness=10`,作为内存不足时的缓冲 | |
| 端口 | 对公网只开放 22、80、443。3306 和 8080 不能对公网开放。腾讯云安全组和系统防火墙都要核对 | |
| 部署账号 | 建议单独建一个 `deploy` 用户,专门给 CI 部署用,只能操作 `/opt/lr`。不要用 root 部署 | 是否同意? |
| SSH | CI 用一把专用密钥登录。服务器的 `known_hosts` 指纹要固定下来,避免被中间人替换 | |
| 时区 | 备份定时任务按 `Asia/Shanghai` 凌晨 3 点。需要确认 cron 支持 `CRON_TZ`,不支持就改用 systemd timer | |

**上线前要先做的只读核查**(不修改服务器,结果决定 Nginx 怎么配):

```bash
ss -ltnp                                   # 谁占用了 80/443/8080/3306
nginx -T                                   # 现有站点配置、证书路径、client_max_body_size
certbot certificates                       # 证书归属和到期日
systemctl list-timers | grep certbot       # 续期定时器是否存在
docker ps -a && docker network ls          # 现有容器;有没有占用 172.28.0.0/24 的网络
ufw status verbose                         # 防火墙;同时看云厂商安全组
free -m && df -h                           # 内存和磁盘余量
dig 你的域名 && curl -I https://你的域名    # 前面有没有 CDN / WAF
```

把这些命令的输出发给我(注意不要包含密码、私钥或 `.env` 内容),我据此确定下面的 HTTPS 方案。

## 3. 域名与 HTTPS

需要三个域名(都用你已备案的主域名下的子域名即可):

| 用途 | 示例 | 说明 |
|---|---|---|
| 站点 | `blog.example.com` | 指向服务器。对应配置项 `SITE_BASE_URL` |
| 公开媒体 | `media.example.com` | 绑定到公开 bucket(可经 CDN)。对应 `MEDIA_PUBLIC_DOMAIN` |
| 私有媒体 | `private-media.example.com` | 绑定到私有 bucket,用于签名链接。对应 `MEDIA_PRIVATE_DOMAIN` |

注意事项:

- 域名结尾不要带 `/`,后端启动时会检查。
- 媒体域名如果要走国内 CDN,必须已备案。子域名通常随主域名备案,具体以云厂商控制台的提示为准。
- 站点必须全程 HTTPS。后端的登录和 members 内容依赖 `SITE_HTTPS=true`,没声明时登录接口直接返回 403。
- 媒体域名也要配 HTTPS 证书,否则 HTTPS 页面里的图片会被浏览器当作混合内容拦截。

**待确认:HTTPS 由谁终止**(design 2.3)

| 方案 | 做法 | 代价 |
|---|---|---|
| A(推荐) | 宿主机 Nginx 继续管 80/443 和证书,反代到 `127.0.0.1:8080` 的 Gateway 容器 | 现有 HTTPS 配置基本不动,风险最低 |
| B | Gateway 容器接管 80/443,宿主机 Nginx 停用 | 要迁移 TLS 配置,有短暂中断 |

| 待确认 | 推荐 | 你的答复 |
|---|---|---|
| 现有 HTTPS 是不是宿主机 Nginx 终止的? | 用上面的 `nginx -T` 确认 | |
| 服务器上还有没有别的网站共用 80/443? | 有的话必须用方案 A | |
| 站点域名前面有没有 CDN 或 WAF? | 有的话真实客户端 IP 要改用它传递的头,方案需要调整 | |
| 站点用哪个域名? | | |

## 4. 对象存储

默认提供者是阿里云 OSS(design OQ-6)。三个 bucket,三个只读/只写权限互相隔离的子账号:

### 4.1 Bucket

| Bucket | 读写 | 用途 |
|---|---|---|
| 公开 | 公共读,私有写。Referer 白名单设为你的站点域名 | 公开内容的图片和视频,绑定 `MEDIA_PUBLIC_DOMAIN` |
| 私有 | 私有读写 | members 内容的媒体,只能通过 1 小时有效的签名链接访问,绑定 `MEDIA_PRIVATE_DOMAIN` |
| 备份 | 私有 | 数据库每日备份。独立于媒体 bucket,生命周期规则只作用于 `db/` 前缀,保留 30 天 |

三个 bucket 都建在同一个地域,和服务器所在地域越近越好。

### 4.2 子账号(RAM 用户),权限最小化

| 账号 | 放在哪 | 权限 |
|---|---|---|
| A:后端签名用 | 服务器 `.env` | 仅私有 bucket 的 `GetObject`(用来算签名),没有任何写入和删除权限 |
| B:CLI 上传用 | **只放你自己电脑的环境变量**,不放服务器 | 公开和私有两个 bucket 的 `PutObject`、`ListBucket`,**不给 `DeleteObject`** |
| C:备份上传用 | 服务器的 rclone 配置(不在 `.env`) | 备份 bucket 的 `PutObject`,**不给删除** |

整个系统的设计原则是"没有任何自动流程能删除对象存储里的文件"。清理文件是你在控制台里手动做的事,而且要先确认有原件备份。

### 4.3 待确认

| 待确认 | 推荐 | 你的答复 |
|---|---|---|
| 用阿里云 OSS 吗?服务器好像在腾讯云(design 提到腾讯云安全组) | 代码实现的是阿里云 OSS。如果想用腾讯云 COS,需要重写 `MediaStorage` 和 CLI 上传适配器 | |
| 是否开 CDN? | 小站直接用 OSS 自定义域名就够;访问量大或要海外加速再加 CDN | |
| 防盗链 Referer 是否允许为空? | 允许。否则直接打开图片链接和部分 App 内置浏览器会失败。上线后用真实 bucket 实测再决定是否收紧(design OQ-8) | |
| 公开视频是否要剥离位置等元数据? | 本机装了 `ffmpeg` 就自动剥离,没装只警告不阻断。想强制就改配置 `video.strip-metadata=required`(design N1) | 本机有 ffmpeg 吗? |
| 照片和视频原件的第二份副本 | 这是你的手工职责(例如移动硬盘或另一个网盘),系统不负责 | |

## 5. GitHub 与镜像

| 项目 | 说明 | 你的答复 |
|---|---|---|
| 代码仓库 | monorepo,放在 GitHub。私有或公开都可以 | |
| 镜像仓库 | GitHub Container Registry(`ghcr.io`)。CI 构建后推送,部署时服务器用临时令牌拉取,拉完退出登录 | |
| CI 需要的 Secrets | 服务器 SSH 私钥、服务器地址、`known_hosts` 指纹。其余用 GitHub 自带的 `GITHUB_TOKEN` | |
| 触发规则 | 只改 `frontend/` 只构建前端镜像;只改 `backend/` 只构建后端镜像;改 `deploy/` 触发一次部署;只改 `cli/` 或文档不构建不部署 | |
| 内容发布 | 不走 CI。你在本地用 `lr publish` 直接调用站点 API | |

## 6. 内容仓库(文字内容)

- 单独建一个私有 Git 仓库,存放 Markdown 文章,不放图片和视频(`lr check` 会检查)。
- 推送到远端是你的手动操作。服务器上不保存任何 Git 凭据。
- 目录结构见 `content-dev/entries/` 里的示例:`entries/<年>/<slug>.<语言>.md`。
- 字段约定(Frontmatter)目前用的是 design 3.5 里的提案。你想改字段名随时告诉我,只会影响解析器和 CLI,不影响后端。

## 7. 环境变量

### 7.1 服务器 `/opt/lr/deploy/.env`(手工放置,不进仓库)

| 变量 | 说明 |
|---|---|
| `MYSQL_ROOT_PASSWORD`、`MYSQL_DATABASE`、`MYSQL_USER`、`MYSQL_PASSWORD` | 数据库。生产用户是 `lr_app`,不要用 root 连接应用 |
| `MYSQL_BACKUP_USER`、`MYSQL_BACKUP_PASSWORD` | 备份专用账号,只有 `SELECT, LOCK TABLES, SHOW VIEW, TRIGGER` |
| `JWT_SECRET` | 至少 32 字节的随机串,`openssl rand -base64 48` 生成 |
| `PUBLISH_TOKEN_SHA256` | 发布令牌的 SHA-256,逗号分隔,支持轮换。服务器只存哈希 |
| `SITE_BASE_URL`、`SITE_HTTPS` | 站点完整地址;生产必须显式设为 `true` |
| `MEDIA_PUBLIC_DOMAIN`、`MEDIA_PRIVATE_DOMAIN` | 两个媒体域名 |
| `OSS_SIGNER_ENDPOINT`、`OSS_SIGNER_ACCESS_KEY_ID`、`OSS_SIGNER_ACCESS_KEY_SECRET`、`OSS_SIGNER_BUCKET` | 子账号 A 和私有 bucket。endpoint 形如 `oss-cn-hangzhou.aliyuncs.com`;不是这个格式时再设 `OSS_SIGNER_REGION` |
| `BACKUP_BUCKET` | 备份 bucket 名称 |
| `GH_OWNER` | GitHub 用户或组织名,用来拼镜像地址 |

缺少任何必需变量时,compose 和后端都会在启动前失败,并且只列出变量名,不显示任何值。

### 7.2 你自己电脑上(发布用)

| 变量 | 说明 |
|---|---|
| `LR_API_BASE_PROD`、`LR_PUBLISH_TOKEN_PROD` | 生产站点地址和发布令牌明文。生产发布必须显式加 `--prod` |
| `OSS_ENDPOINT`、`OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET` | 子账号 B |
| `OSS_BUCKET_PUBLIC`、`OSS_BUCKET_PRIVATE` | 两个 bucket 名称 |

这些只放在你本机的环境变量里,不要写进内容仓库。

## 8. 备份与恢复

- 每天凌晨 3 点自动备份数据库,先放本地 `/var/backups/lr`,再上传到备份 bucket。
- 本地备份文件脚本永远不会删除。你需要定期手动清理,并留意磁盘。使用率超过 80% 时备份会告警,超过 95% 会拒绝运行。
- 云端保留 30 天,由 bucket 的生命周期规则实现,不是脚本删除的。
- **上线前必须成功做一次恢复演练**:下载备份、起临时栈导入、检查 `/health` 和 owner 账号、再用 `lr publish` 验证内容能重建。
- 文字内容的备份就是内容仓库本身。媒体原件的备份由你负责。

## 9. 需要你回复的事项汇总

按顺序回复即可,不确定的写"不确定",我会先给出核查办法:

1. 服务器:系统、配置、云厂商,已装软件。第 2 节的只读核查输出。
2. 域名:站点域名、两个媒体域名分别用什么。
3. HTTPS:现在由谁终止,服务器上还有没有别的网站。
4. 对象存储:用阿里云 OSS 吗?是否开 CDN?地域选哪里?
5. GitHub:仓库地址和公开还是私有。
6. 本机是否装了 `ffmpeg`。

拿到这些之后,我会依次做:Dockerfile、compose(本地和生产)、Gateway 的 Nginx 配置、`ci.yml`、`deploy.sh` 与 `rollback.sh`、备份与恢复脚本、`.env.example`、以及 runbook。
