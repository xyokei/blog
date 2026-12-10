package app.liferecord.core;

import java.util.List;

/**
 * Markdown 解析结果。{@code errors} 非空时 {@code document} 为 null。
 * {@code warnings} 为已忽略的内容,格式 {@code file:line: message}。
 */
public record ParseResult(EntryDocument document, List<DocumentError> errors, List<String> warnings) {

    public ParseResult {
        errors = List.copyOf(errors);
        warnings = List.copyOf(warnings);
    }

    public boolean isOk() {
        return errors.isEmpty();
    }
}
