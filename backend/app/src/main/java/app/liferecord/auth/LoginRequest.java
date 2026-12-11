package app.liferecord.auth;

/** 登录请求体。不记录、不回显。 */
public record LoginRequest(String username, String password) {
    @Override
    public String toString() {
        return "LoginRequest[username=" + username + ", password=****]";
    }
}
