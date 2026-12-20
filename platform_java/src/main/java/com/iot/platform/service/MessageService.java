package com.iot.platform.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.model.Message;
import com.iot.platform.repository.MessageRepository;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;

/** 站内消息：列表筛选（待办/未读/全部）、已读、未读角标。 */
@Service
public class MessageService {

    private final MessageRepository messageRepository;

    public MessageService(MessageRepository messageRepository) {
        this.messageRepository = messageRepository;
    }

    public List<Message> listByUser(String userId, String type, Boolean unread) {
        var wrapper = Wrappers.<Message>lambdaQuery().eq(Message::getUserId, userId);
        if (type != null && !type.isEmpty()) {
            wrapper.eq(Message::getType, type);
        }
        if (Boolean.TRUE.equals(unread)) {
            wrapper.isNull(Message::getReadAt);
        }
        wrapper.orderByDesc(Message::getCreatedAt);
        return messageRepository.findAll(wrapper);
    }

    public long unreadCount(String userId) {
        return messageRepository.count(Wrappers.<Message>lambdaQuery()
                .eq(Message::getUserId, userId)
                .isNull(Message::getReadAt));
    }

    public Message markRead(String id, String userId) {
        Message m = messageRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("消息不存在"));
        if (!userId.equals(m.getUserId())) {
            throw new IllegalStateException("无权操作该消息");
        }
        if (m.getReadAt() == null) {
            m.setReadAt(new Date());
            messageRepository.save(m);
        }
        return m;
    }
}