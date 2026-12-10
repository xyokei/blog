package app.liferecord.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 不可变拷贝工具。与 List.copyOf/Map.copyOf 不同,允许元素为 null,由校验器报告而不是在构造时抛 NPE。 */
final class Immutables {
    private Immutables() {
    }

    static <T> List<T> list(List<T> in) {
        return in == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(in));
    }

    static <V> Map<String, V> map(Map<String, V> in) {
        return in == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(in));
    }
}
