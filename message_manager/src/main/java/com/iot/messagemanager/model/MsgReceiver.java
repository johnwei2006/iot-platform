package com.iot.messagemanager.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("msg_receiver")
public class MsgReceiver {
    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("message_id")
    private String messageId;
    @TableField("user_id")
    private String userId;
    private String openid;
    private String phone;
    @TableField("ding_talk_user_id")
    private String dingTalkUserId;
    private String channels;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
