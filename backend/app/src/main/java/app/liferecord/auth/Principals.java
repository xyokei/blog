package app.liferecord.auth;

/** 主体能力的小工具。 */
public final class Principals {

    private Principals() {
    }

    /** 只有已登录的 Member/Owner 能拿到私有媒体的 Signed_URL。Visitor 与 Publish_Token 不能。 */
    public static boolean canSignPrivateMedia(Principal p) {
        return p instanceof Principal.Member || p instanceof Principal.Owner;
    }
}
