package app.liferecord.content.visibility;

import app.liferecord.auth.Principal;

/** 唯一的访问判定入口。列表、Timeline、详情、搜索、RSS、sitemap、Tag 计数、预览和媒体签发都经由它。 */
public interface VisibilityPolicy {

    /** 详情、预览、媒体签发。 */
    boolean canView(Principal principal, EntryAccessView entry);

    /** 列表、Timeline、搜索、Tag 计数。 */
    EntryFilter filterFor(Principal principal);

    /** RSS 与 sitemap 固定使用,无论请求是否带凭据。 */
    EntryFilter visitorFilter();
}
