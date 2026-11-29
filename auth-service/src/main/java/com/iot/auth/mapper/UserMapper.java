package com.iot.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.iot.auth.identity.User;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.Date;

public interface UserMapper extends BaseMapper<User> {

    /** 按主键直接更新，省掉 save() 中的 selectById 往返。 */
    @Update("UPDATE sys_user SET last_login_at = #{at} WHERE id = #{userId}")
    int updateLastLoginAt(@Param("userId") String userId, @Param("at") Date at);
}
