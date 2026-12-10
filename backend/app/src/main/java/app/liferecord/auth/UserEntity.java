package app.liferecord.auth;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/** 对应表 users。 */
@TableName("users")
public class UserEntity {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String username;
    public String passwordHash;
    public String role;
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
}
