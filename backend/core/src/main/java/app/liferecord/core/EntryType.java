package app.liferecord.core;

import java.util.Optional;

/** Entry 的类型。 */
public enum EntryType {
    ARTICLE("article"),
    NOTE("note"),
    GALLERY("gallery"),
    MILESTONE("milestone"),
    DEMO("demo");

    private final String value;

    EntryType(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static Optional<EntryType> fromValue(String value) {
        for (EntryType t : values()) {
            if (t.value.equals(value)) {
                return Optional.of(t);
            }
        }
        return Optional.empty();
    }
}
