package com.iot.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.iot.admin.access.ForceLogoutSession;
import com.iot.admin.access.UserAccess;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface UserAccessMapper extends BaseMapper<UserAccess> {

    /** 强制退出列表：按 用户+IP+地址 聚合，最近访问时间倒序。 */
    @Select("""
            <script>
            SELECT a.user_id AS userId, u.username AS username, a.org_code AS orgCode,
                   o.name AS orgName, a.user_ip AS userIp, a.address AS address,
                   MAX(a.updated_time) AS lastAccessTime
            FROM sys_user_access a
            LEFT JOIN sys_user u ON u.id = a.user_id COLLATE utf8mb4_general_ci
            LEFT JOIN sys_org o ON o.code = a.org_code COLLATE utf8mb4_general_ci
            <where>
              <if test="username != null and username != ''">
                AND u.username LIKE CONCAT('%', #{username}, '%')
              </if>
              <if test="orgScope != null and orgScope != ''">
                AND a.org_code LIKE CONCAT(#{orgScope}, '%')
              </if>
            </where>
            GROUP BY a.user_id, u.username, a.org_code, o.name, a.user_ip, a.address
            ORDER BY MAX(a.updated_time) DESC
            LIMIT #{offset}, #{size}
            </script>
            """)
    List<ForceLogoutSession> selectSessions(@Param("username") String username,
                                            @Param("orgScope") String orgScope,
                                            @Param("offset") long offset,
                                            @Param("size") int size);

    @Select("""
            <script>
            SELECT COUNT(*) FROM (
              SELECT 1 FROM sys_user_access a
              LEFT JOIN sys_user u ON u.id = a.user_id COLLATE utf8mb4_general_ci
              <where>
                <if test="username != null and username != ''">
                  AND u.username LIKE CONCAT('%', #{username}, '%')
                </if>
                <if test="orgScope != null and orgScope != ''">
                  AND a.org_code LIKE CONCAT(#{orgScope}, '%')
                </if>
              </where>
              GROUP BY a.user_id, a.org_code, a.user_ip, a.address
            ) t
            </script>
            """)
    long countSessions(@Param("username") String username, @Param("orgScope") String orgScope);
}
