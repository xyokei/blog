package app.liferecord.content.write;

/** PUT 的结果。{@code changed} 为 false 表示内容哈希相同,没有写入任何数据。 */
public record PutResult(boolean created, boolean changed) {

    public String label() {
        return created ? "created" : changed ? "replaced" : "unchanged";
    }
}
