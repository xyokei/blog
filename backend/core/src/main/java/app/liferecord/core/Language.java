package app.liferecord.core;

import java.util.Optional;

/** 内容语言,仅 zh、ja、en。 */
public enum Language {
    ZH("zh"),
    JA("ja"),
    EN("en");

    /** 当前唯一允许的原文语言(Req 9.5)。 */
    public static final Language ORIGINAL = ZH;

    private final String code;

    Language(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static Optional<Language> fromCode(String code) {
        for (Language l : values()) {
            if (l.code.equals(code)) {
                return Optional.of(l);
            }
        }
        return Optional.empty();
    }
}
