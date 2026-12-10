package com.iot.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.iot.auth.session.UserTokenSession;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

/** 会话注册表写入与状态更新。 */
public interface UserTokenSessionMapper extends BaseMapper<UserTokenSession> {

    @Update("UPDATE sys_user_token_session SET status = 'REVOKED', revoke_reason = #{reason}, "
            + "revoke_at = #{at}, updated_at = #{at} WHERE id = #{jti} AND status = 'ACTIVE'")
    int revoke(@Param("jti") String jti, @Param("reason") String reason, @Param("at") Date at);

    @Update("UPDATE sys_user_token_session SET status = 'REVOKED', revoke_reason = #{reason}, "
            + "revoke_at = #{at}, updated_at = #{at} "
            + "WHERE user_id = #{userId} AND status = 'ACTIVE'")
    int revokeAllByUser(@Param("userId") String userId, @Param("reason") String reason, @Param("at") Date at);

    @Update("UPDATE sys_user_token_session SET last_seen_at = #{at}, updated_at = #{at} "
            + "WHERE id = #{jti} AND status = 'ACTIVE'")
    int touch(@Param("jti") String jti, @Param("at") Date at);

    @Delete("DELETE FROM sys_user_token_session WHERE expires_at < #{cutoff}")
    int deleteExpired(@Param("cutoff") Date cutoff);
}
