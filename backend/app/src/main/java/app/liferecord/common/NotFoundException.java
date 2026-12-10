package app.liferecord.common;

/**
 * 资源不存在或对当前访问者不可见。两种情况必须不可区分,因此异常不携带任何可回显的信息;
 * 真实原因只写入服务器日志。
 */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String logReason) {
        super(logReason);
    }
}
