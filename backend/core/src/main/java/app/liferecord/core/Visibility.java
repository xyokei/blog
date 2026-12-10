package app.liferecord.core;

import java.util.Set;

/**
 * 可见性取值与统一访问判定。取值以字符串保存,新增 {@code owner} 不需要改表。
 * 未识别的取值按 {@code members} 处理。
 */
public final class Visibility {

    public static final String PUBLIC = "public";
    public static final String MEMBERS = "members";
    public static final String OWNER = "owner";

    /** 当前允许写入的取值(Req 7.1、7.3);{@code owner} 已识别但暂未启用。 */
    private static final Set<String> WRITABLE = Set.of(PUBLIC, MEMBERS);

    private Visibility() {
    }

    public static boolean isWritable(String visibility) {
        return visibility != null && WRITABLE.contains(visibility);
    }

    public static boolean decide(PrincipalKind kind, EntryStatus status, String visibility) {
        if (status != EntryStatus.PUBLISHED) {
            return kind == PrincipalKind.OWNER;
        }
        if (PUBLIC.equals(visibility)) {
            return true;
        }
        if (OWNER.equals(visibility)) {
            return kind == PrincipalKind.OWNER;
        }
        // members 以及任何未识别的取值
        return kind == PrincipalKind.MEMBER || kind == PrincipalKind.OWNER;
    }
}
