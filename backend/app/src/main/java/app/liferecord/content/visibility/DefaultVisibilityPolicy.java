package app.liferecord.content.visibility;

import app.liferecord.auth.Principal;
import app.liferecord.core.PrincipalKind;
import app.liferecord.core.Visibility;
import org.springframework.stereotype.Component;

@Component
public class DefaultVisibilityPolicy implements VisibilityPolicy {

    private static final EntryFilter VISITOR = new EntryFilter(Scope.VISITOR);
    private static final EntryFilter MEMBER = new EntryFilter(Scope.MEMBER);
    private static final EntryFilter OWNER = new EntryFilter(Scope.OWNER);

    @Override
    public boolean canView(Principal principal, EntryAccessView entry) {
        return Visibility.decide(kindOf(principal), entry.status(), entry.visibility());
    }

    @Override
    public EntryFilter filterFor(Principal principal) {
        return switch (kindOf(principal)) {
            case VISITOR -> VISITOR;
            case MEMBER -> MEMBER;
            case OWNER -> OWNER;
        };
    }

    @Override
    public EntryFilter visitorFilter() {
        return VISITOR;
    }

    /** PublishClient 的读取与 Visitor 同等处理。 */
    private static PrincipalKind kindOf(Principal p) {
        return switch (p) {
            case Principal.Owner o -> PrincipalKind.OWNER;
            case Principal.Member m -> PrincipalKind.MEMBER;
            case Principal.Visitor v -> PrincipalKind.VISITOR;
            case Principal.PublishClient c -> PrincipalKind.VISITOR;
        };
    }
}
