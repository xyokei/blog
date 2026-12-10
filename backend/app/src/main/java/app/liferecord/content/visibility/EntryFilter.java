package app.liferecord.content.visibility;

/**
 * 查询用的可见性过滤条件。构造函数包私有,只有 {@link VisibilityPolicy} 的实现能创建,
 * 其他代码无法绕过判定。SQL 谓词在 Mapper XML 中按 scope 展开,所有取值都是常量。
 * <ul>
 *   <li>VISITOR:{@code status='published' AND visibility='public'}(白名单)</li>
 *   <li>MEMBER:{@code status='published' AND visibility <> 'owner'}(未识别取值按 members 处理)</li>
 *   <li>OWNER:无限制</li>
 * </ul>
 */
public final class EntryFilter {

    private final Scope scope;

    EntryFilter(Scope scope) {
        this.scope = scope;
    }

    public Scope scope() {
        return scope;
    }

    /** 供 MyBatis OGNL 表达式使用({@code filter.visitor})。 */
    public boolean isVisitor() {
        return scope == Scope.VISITOR;
    }

    public boolean isMember() {
        return scope == Scope.MEMBER;
    }

    public boolean isOwner() {
        return scope == Scope.OWNER;
    }
}
