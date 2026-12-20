package com.iot.messagemanager.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.iot.messagemanager.model.SysMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysMessageMapper extends BaseMapper<SysMessage> {

    /** 告警行由 platform 提前写入，WEB 渠道投递时复用，避免生成重复收件箱记录。 */
    @Select("SELECT * FROM sys_message WHERE type = 'ALARM' AND ref_id = #{refId} "
            + "AND user_id = #{userId} LIMIT 1")
    SysMessage findAlarmByRefAndUser(@Param("refId") String refId, @Param("userId") String userId);
}
