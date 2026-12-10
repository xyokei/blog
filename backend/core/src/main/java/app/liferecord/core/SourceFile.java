package app.liferecord.core;

/** 一个待发布的 Markdown 文件:路径(用于显示与解析文件名)和全文。 */
public record SourceFile(String path, String content) {
}
