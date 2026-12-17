# 自己写支付 Spring Boot Starter:练习计划

状态:计划阶段,作为练习项目以后单独做,不放进博客仓库。
相关记录:`self-hosted-tunnel-notes.md`(支付回调需要内网穿透)。

## 1. 目标

- 学习 Spring Boot starter 的写法:自动配置、配置属性、条件装配。
- 在官方 SDK 外面包一层,做出一个能用的支付 starter,接入支付宝和微信支付。
- 顺带把支付回调的处理流程研究清楚。

不是目标:做一个完整的支付平台或商城。

## 2. 现有选择(作为参照)

| 类型 | 选项 | 说明 |
|---|---|---|
| 官方 SDK | 微信支付 `wechatpay-java`(APIv3) | 验签、回调解密都有封装;本练习的底层依赖 |
| 官方 SDK | 支付宝 `alipay-sdk-java`、Alipay Easy SDK | 处理加签、验签、证书校验;有沙箱环境 |
| 社区 starter | WxJava 的 `wx-java-pay-spring-boot-starter` | 只管微信支付,用户多 |
| 社区聚合库 | IJPay | 封装微信、支付宝、银联等,有 Spring Boot 示例 |

写之前可以先读一读 WxJava 的 starter 和 IJPay 的结构,作为参考。
注意第三方 starter 对 Spring Boot 新版本(例如 4.x)的支持可能滞后,使用前看版本说明。

## 3. 项目结构(建议)

按 Spring Boot 官方推荐,starter 拆成两个模块:

```
pay-spring-boot/
├─ pay-spring-boot-autoconfigure/   # 自动配置、配置属性、核心接口与实现
└─ pay-spring-boot-starter/         # 只有 pom,聚合 autoconfigure 和需要的依赖
```

另外建一个独立的 demo 应用来引用这个 starter,用来联调。

## 4. starter 里放什么

| 部分 | 内容 |
|---|---|
| 配置属性 | `@ConfigurationProperties("pay")`:`pay.alipay.*`(appId、私钥、支付宝公钥或证书路径、网关地址、是否沙箱)、`pay.wechat.*`(商户号、API v3 密钥、商户证书序列号、私钥路径)、回调地址 |
| 自动配置 | 每个渠道一个配置类。用 `@ConditionalOnProperty`(配置了才启用)、`@ConditionalOnClass`(引入了 SDK 才启用)、`@ConditionalOnMissingBean`(允许使用方自己覆盖) |
| 统一接口 | 例如 `PayClient`:下单、查单、关单、退款、解析回调。支付宝、微信各一个实现,内部调用官方 SDK |
| 回调解析 | 输入原始请求(头和 body),输出验签通过后的统一结果对象(订单号、平台交易号、金额、状态);验签失败抛出明确的异常 |
| 注册方式 | Spring Boot 3 及以上:在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 中列出自动配置类 |
| 配置提示 | 引入 `spring-boot-configuration-processor`,让 IDE 能自动补全 `pay.*` 配置 |

不要放进 starter 的东西:订单表、订单状态流转、幂等记录、业务通知。这些属于使用方的业务项目。

## 5. 安全要点

- 私钥、API 密钥只从配置或环境变量读取,不写进代码和日志。
- 回调必须先验签再处理,验签失败直接拒绝。
- 金额以"分"为单位的整数处理,不用浮点数。
- 回调结果要和本地订单核对订单号与金额,不能只看状态字段。
- 回调会重复发送,业务侧要幂等:同一笔订单只处理一次。

## 6. 练习步骤

1. 读官方 SDK 的示例,搞清楚下单、回调各需要哪些配置。
2. 搭两个模块的骨架,先只做支付宝(有沙箱,最好测)。
3. 写配置属性和自动配置类,在 demo 应用里确认 Bean 按配置生效、按配置关闭。
4. 实现统一接口的支付宝版本:下单(网页或扫码)、查单、退款、回调解析。
5. 本地测试回调解析:自己构造回调请求,覆盖验签失败、重复回调、金额不一致、订单不存在等情况。
6. 搭好内网穿透,用支付宝沙箱走一遍真实的下单、支付、回调。
7. 加上微信支付的实现。微信支付 APIv3 一般没有沙箱,通常要用真实商户号以小金额实测(以官方文档为准)。
8. 整理成文档:配置项说明、使用示例、踩过的坑。

## 7. 待研究的问题

- 支付宝"公钥模式"和"证书模式"的区别,starter 两种都支持还是只选一种。
- 微信支付平台证书的自动下载与更新,和新的"微信支付公钥"模式。
- 统一接口的抽象程度:各渠道差异较大(参数、回调格式、退款流程),抽象太多反而难用。
- 多商户号的支持:一个应用接多个商户时,配置和 Bean 怎么组织。
- 是否需要提供一个默认的回调接口(Controller),还是只提供解析能力,由使用方自己写接口。
