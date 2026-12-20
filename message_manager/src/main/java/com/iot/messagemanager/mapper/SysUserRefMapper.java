package com.iot.messagemanager.mapper;

import com.iot.messagemanager.model.SysUserRef;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysUserRefMapper {

    @Select("SELECT id, openid, phone FROM sys_user WHERE id = #{userId} LIMIT 1")
    SysUserRef findById(@Param("userId") String userId);
}
