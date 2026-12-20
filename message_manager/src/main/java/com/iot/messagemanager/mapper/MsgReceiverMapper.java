package com.iot.messagemanager.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.iot.messagemanager.model.MsgReceiver;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MsgReceiverMapper extends BaseMapper<MsgReceiver> {
}
