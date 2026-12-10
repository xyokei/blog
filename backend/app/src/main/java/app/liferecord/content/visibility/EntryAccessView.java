package app.liferecord.content.visibility;

import app.liferecord.core.EntryStatus;

/** 单个 Entry 参与访问判定所需的字段。 */
public record EntryAccessView(EntryStatus status, String visibility) {
}
