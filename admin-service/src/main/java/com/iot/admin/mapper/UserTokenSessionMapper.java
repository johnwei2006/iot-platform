package com.iot.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.iot.admin.access.ForceLogoutSession;
import com.iot.admin.access.UserTokenSession;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 强制退出列表：有效 JWT 会话（ACTIVE 且未过期）分页查询。 */
public interface UserTokenSessionMapper extends BaseMapper<UserTokenSession> {

    @Select("""
            <script>
            SELECT id AS jti, user_id AS userId, username, org_code AS orgCode,
                   client_id AS clientId, device_id AS deviceId, user_ip AS userIp,
                   issued_at AS issuedAt, expires_at AS expiresAt,
                   last_seen_at AS lastAccessTime, status
            FROM sys_user_token_session
            WHERE status = 'ACTIVE' AND expires_at &gt; NOW()
            <if test="username != null and username != ''">
              AND username LIKE CONCAT('%', #{username}, '%')
            </if>
            <if test="orgScope != null and orgScope != ''">
              AND org_code LIKE CONCAT(#{orgScope}, '%')
            </if>
            ORDER BY last_seen_at DESC
            LIMIT #{offset}, #{size}
            </script>
            """)
    List<ForceLogoutSession> selectSessions(@Param("username") String username,
                                            @Param("orgScope") String orgScope,
                                            @Param("offset") long offset,
                                            @Param("size") int size);

    @Select("""
            <script>
            SELECT COUNT(*) FROM sys_user_token_session
            WHERE status = 'ACTIVE' AND expires_at &gt; NOW()
            <if test="username != null and username != ''">
              AND username LIKE CONCAT('%', #{username}, '%')
            </if>
            <if test="orgScope != null and orgScope != ''">
              AND org_code LIKE CONCAT(#{orgScope}, '%')
            </if>
            </script>
            """)
    long countSessions(@Param("username") String username, @Param("orgScope") String orgScope);
}
