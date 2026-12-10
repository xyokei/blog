package app.liferecord.auth;

import java.util.Set;

/** 请求的访问主体。这里只定义类型,解析逻辑见 PrincipalResolver。 */
public sealed interface Principal {

    /** 未登录,或携带了过期/无效的 JWT。 */
    record Visitor() implements Principal {
    }

    record Member(String username) implements Principal {
    }

    record Owner(String username) implements Principal {
    }

    /** 持有 Publish_Token 的发布客户端。读取时与 Visitor 同等处理。 */
    record PublishClient(Set<String> scopes) implements Principal {
        public PublishClient {
            scopes = Set.copyOf(scopes);
        }
    }
}
