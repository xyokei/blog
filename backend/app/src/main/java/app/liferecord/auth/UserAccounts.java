package app.liferecord.auth;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** users 表的访问。登录与 User_CLI 共用。 */
@Repository
public class UserAccounts {

    private final UserMapper mapper;
    private final Clock clock;

    public UserAccounts(UserMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    public Optional<UserEntity> findByUsername(String username) {
        return Optional.ofNullable(mapper.selectOne(new QueryWrapper<UserEntity>().eq("username", username)));
    }

    public void create(String username, String passwordHash, String role) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        UserEntity u = new UserEntity();
        u.username = username;
        u.passwordHash = passwordHash;
        u.role = role;
        u.createdAt = now;
        u.updatedAt = now;
        mapper.insert(u);
    }

    /** @return 是否更新了一行 */
    public boolean updatePassword(String username, String passwordHash) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        return mapper.update(null, new UpdateWrapper<UserEntity>()
                .eq("username", username)
                .set("password_hash", passwordHash)
                .set("updated_at", now)) > 0;
    }
}
