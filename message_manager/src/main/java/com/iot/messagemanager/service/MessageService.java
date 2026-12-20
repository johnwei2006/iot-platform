package com.iot.messagemanager.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.api.message.DeliveryVO;
import com.iot.api.message.MessageVO;
import com.iot.api.message.Receiver;
import com.iot.api.message.SendMessageRequest;
import com.iot.messagemanager.channel.ChannelSendResult;
import com.iot.messagemanager.channel.DeliveryContext;
import com.iot.messagemanager.channel.MessageChannel;
import com.iot.messagemanager.mapper.MsgDeliveryMapper;
import com.iot.messagemanager.mapper.MsgMessageEventMapper;
import com.iot.messagemanager.mapper.MsgMessageMapper;
import com.iot.messagemanager.mapper.MsgReceiverMapper;
import com.iot.messagemanager.mapper.MsgTemplateMapper;
import com.iot.messagemanager.mapper.SysMessageMapper;
import com.iot.messagemanager.mapper.SysUserRefMapper;
import com.iot.messagemanager.model.MsgDelivery;
import com.iot.messagemanager.model.MsgMessage;
import com.iot.messagemanager.model.MsgMessageEvent;
import com.iot.messagemanager.model.MsgReceiver;
import com.iot.messagemanager.model.MsgTemplate;
import com.iot.messagemanager.model.SysMessage;
import com.iot.messagemanager.model.SysUserRef;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** 消息创建、渠道分发、状态回执与阅读回执。 */
@Service
public class MessageService {

    private static final List<Integer> RETRY_MINUTES = Arrays.asList(1, 5, 30);

    private final MsgMessageMapper messageMapper;
    private final MsgReceiverMapper receiverMapper;
    private final MsgDeliveryMapper deliveryMapper;
    private final MsgTemplateMapper templateMapper;
    private final MsgMessageEventMapper eventMapper;
    private final SysMessageMapper sysMessageMapper;
    private final SysUserRefMapper sysUserRefMapper;
    private final ObjectMapper objectMapper;
    private final Map<String, MessageChannel> channels;

    @Value("${message.dispatch.max-attempts:3}")
    private int maxAttempts;

    @Value("${message.dispatch.batch-size:100}")
    private int batchSize;

    /** 超过该时长仍停留在 SENDING 的投递视为进程崩溃残留，允许重新认领。 */
    @Value("${message.dispatch.stale-sending-minutes:10}")
    private int staleSendingMinutes;

    public MessageService(MsgMessageMapper messageMapper,
                          MsgReceiverMapper receiverMapper,
                          MsgDeliveryMapper deliveryMapper,
                          MsgTemplateMapper templateMapper,
                          MsgMessageEventMapper eventMapper,
                          SysMessageMapper sysMessageMapper,
                          SysUserRefMapper sysUserRefMapper,
                          ObjectMapper objectMapper,
                          List<MessageChannel> channelList) {
        this.messageMapper = messageMapper;
        this.receiverMapper = receiverMapper;
        this.deliveryMapper = deliveryMapper;
        this.templateMapper = templateMapper;
        this.eventMapper = eventMapper;
        this.sysMessageMapper = sysMessageMapper;
        this.sysUserRefMapper = sysUserRefMapper;
        this.objectMapper = objectMapper;
        this.channels = channelList.stream()
                .collect(Collectors.toMap(MessageChannel::code, c -> c, (a, b) -> a, LinkedHashMap::new));
    }

    @Transactional
    public MessageVO create(SendMessageRequest request, String creator, String orgCode) {
        if (request == null || !StringUtils.hasText(request.getProductCode())
                || !StringUtils.hasText(request.getBizType()) || !StringUtils.hasText(request.getBizId())) {
            throw new IllegalArgumentException("productCode / bizType / bizId 不能为空");
        }
        // system 类消息没有明确接收人，按所属机构对机构内所有用户开放，不落接收人记录。
        boolean hasReceivers = request.getReceivers() != null && !request.getReceivers().isEmpty();
        List<String> messageChannels = normalizeChannels(request.getChannels());
        if (hasReceivers && messageChannels.isEmpty()) {
            throw new IllegalArgumentException("channels 不能为空");
        }

        // 只有调用方显式给出幂等键时才跨请求去重；默认键带随机后缀，避免同业务再次触发被吞掉。
        String key = normalizeIdempotencyKey(request);
        MsgMessage existing = messageMapper.selectOne(
                Wrappers.<MsgMessage>lambdaQuery().eq(MsgMessage::getIdempotencyKey, key));
        if (existing != null) {
            return toVO(existing);
        }

        LocalDateTime now = LocalDateTime.now();
        MsgMessage message = new MsgMessage();
        message.setId(UUID.randomUUID().toString());
        message.setProductCode(request.getProductCode());
        message.setBizType(request.getBizType());
        message.setBizId(request.getBizId());
        message.setTitle(request.getTitle());
        message.setContent(request.getContent());
        message.setTemplateCode(request.getTemplateCode());
        message.setTemplateParams(toJson(request.getTemplateParams() == null ? Map.of() : request.getTemplateParams()));
        message.setSendTime(request.getSendTime());
        // 无接收人时没有渠道投递目标，直接进入 SENT；机构内用户按 orgCode 在列表中可见。
        if (!hasReceivers) {
            message.setStatus("SENT");
        } else {
            message.setStatus(request.getSendTime() == null || !request.getSendTime().isAfter(now)
                    ? "SENDING" : "SCHEDULED");
        }
        // 用户令牌里的机构优先，避免请求体伪造 orgCode；内部服务调用无令牌机构时回退请求体。
        message.setOrgCode(StringUtils.hasText(orgCode) ? orgCode : request.getOrgCode());
        message.setCreator(creator);
        message.setIdempotencyKey(key);
        message.setCreatedAt(now);
        message.setUpdatedAt(now);
        try {
            messageMapper.insert(message);
        } catch (DuplicateKeyException e) {
            // 并发同键创建：唯一索引胜出者入库，落败者回读已存在记录，不把并发冲突暴露成 500。
            MsgMessage winner = messageMapper.selectOne(
                    Wrappers.<MsgMessage>lambdaQuery().eq(MsgMessage::getIdempotencyKey, key));
            if (winner != null) {
                return toVO(winner);
            }
            throw e;
        }
        recordEvent(message.getId(), null, null, message.getStatus(), creator);

        if (hasReceivers) {
            for (Receiver receiver : request.getReceivers()) {
                createReceiverAndDeliveries(message, receiver, messageChannels, request, now);
            }
        }

        if ("SENDING".equals(message.getStatus())) {
            dispatchAfterCommit(message);
        }
        return toVO(message);
    }

    private void createReceiverAndDeliveries(MsgMessage message, Receiver receiver,
                                             List<String> messageChannels, SendMessageRequest request,
                                             LocalDateTime now) {
        if (receiver == null) {
            return;
        }
        String openid = receiver.getOpenid();
        String phone = receiver.getPhone();
        String dingTalkUserId = receiver.getDingTalkUserId();
        if (StringUtils.hasText(receiver.getUserId())) {
            SysUserRef ref = sysUserRefMapper.findById(receiver.getUserId());
            if (ref != null) {
                if (!StringUtils.hasText(openid)) openid = ref.getOpenid();
                if (!StringUtils.hasText(phone)) phone = ref.getPhone();
            }
        }
        MsgReceiver saved = new MsgReceiver();
        saved.setId(UUID.randomUUID().toString());
        saved.setMessageId(message.getId());
        saved.setUserId(receiver.getUserId());
        saved.setOpenid(openid);
        saved.setPhone(phone);
        saved.setDingTalkUserId(dingTalkUserId);
        saved.setChannels(toJson(receiver.getChannels() == null ? Map.of() : receiver.getChannels()));
        saved.setCreatedAt(now);
        receiverMapper.insert(saved);

        List<String> receiverChannels = receiver.getChannels() == null || receiver.getChannels().isEmpty()
                ? messageChannels : normalizeChannels(receiver.getChannels());
        for (String channel : receiverChannels) {
            MsgDelivery delivery = new MsgDelivery();
            delivery.setId(UUID.randomUUID().toString());
            delivery.setMessageId(message.getId());
            delivery.setReceiverId(saved.getId());
            delivery.setChannel(channel);
            MsgTemplate template = findTemplate(request.getTemplateCode(), channel);
            delivery.setTemplateId(template == null ? null : template.getProviderTemplateId());
            Map<String, Object> payload = new HashMap<>();
            payload.put("content", request.getContent());
            payload.put("params", request.getTemplateParams());
            payload.put("templateSchema", template == null ? null : template.getParamSchema());
            delivery.setPayload(toJson(payload));
            delivery.setStatus("PENDING");
            delivery.setAttempts(0);
            delivery.setCreatedAt(now);
            delivery.setUpdatedAt(now);
            deliveryMapper.insert(delivery);
        }
    }

    private MsgTemplate findTemplate(String templateCode, String channel) {
        if (!StringUtils.hasText(templateCode)) {
            return null;
        }
        return templateMapper.selectOne(Wrappers.<MsgTemplate>lambdaQuery()
                .eq(MsgTemplate::getCode, templateCode)
                .eq(MsgTemplate::getChannel, channel)
                .eq(MsgTemplate::getEnabled, true)
                .last("LIMIT 1"));
    }

    /** 立即分发所有到期且尚未被认领的投递记录。 */
    public void dispatchAll(MsgMessage message) {
        if (message == null) {
            return;
        }
        // 重新读取：提交后到分发前可能已被 cancel，不能拿旧对象继续投递。
        MsgMessage current = messageMapper.selectById(message.getId());
        if (current == null || "CANCELLED".equals(current.getStatus())
                || "SCHEDULED".equals(current.getStatus())) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<MsgDelivery> deliveries = deliveryMapper.selectList(Wrappers.<MsgDelivery>lambdaQuery()
                .eq(MsgDelivery::getMessageId, current.getId())
                .in(MsgDelivery::getStatus, "PENDING", "QUEUED")
                .and(w -> w.isNull(MsgDelivery::getNextRetryAt)
                        .or().le(MsgDelivery::getNextRetryAt, now)));
        for (MsgDelivery delivery : deliveries) {
            if (!claimDelivery(delivery.getId(), "PENDING", "QUEUED")) {
                continue;
            }
            delivery.setStatus("SENDING");
            dispatchClaimed(delivery, current);
        }
        refreshMessageStatus(current);
    }

    /** 条件更新认领：多实例/多线程只有一个能把 PENDING/QUEUED 改成 SENDING。 */
    private boolean claimDelivery(String deliveryId, String... fromStatuses) {
        return deliveryMapper.update(null, Wrappers.<MsgDelivery>update()
                .set("status", "SENDING")
                .set("updated_at", LocalDateTime.now())
                .eq("id", deliveryId)
                .in("status", Arrays.asList(fromStatuses))) > 0;
    }

    /** 分发已认领投递；结束状态同样条件更新，避免覆盖 cancel 或已恢复的卡死记录。 */
    private void dispatchClaimed(MsgDelivery delivery, MsgMessage message) {
        MsgReceiver receiver = receiverMapper.selectById(delivery.getReceiverId());
        MessageChannel channel = channels.get(delivery.getChannel());
        DeliveryContext context = new DeliveryContext();
        context.setMessage(message);
        context.setReceiver(receiver);
        context.setDelivery(delivery);
        context.setContent(message.getContent());
        context.setTemplateId(delivery.getTemplateId());
        context.setTemplateSchema((String) fromJson(delivery.getPayload()).get("templateSchema"));
        context.setParams(fromJson(message.getTemplateParams()));

        ChannelSendResult result;
        if (channel == null) {
            result = ChannelSendResult.fail("channel not implemented: " + delivery.getChannel());
        } else {
            try {
                result = channel.send(context);
            } catch (Exception e) {
                result = ChannelSendResult.fail(String.valueOf(e.getMessage()));
            }
        }

        String from = delivery.getStatus();
        LocalDateTime now = LocalDateTime.now();
        int attempts = (delivery.getAttempts() == null ? 0 : delivery.getAttempts()) + 1;
        var update = Wrappers.<MsgDelivery>update()
                .set("attempts", attempts)
                .set("updated_at", now)
                .eq("id", delivery.getId())
                .eq("status", "SENDING");
        String toStatus;
        if (result.isSuccess()) {
            toStatus = "SENT";
            update.set("status", toStatus)
                    .set("provider_msg_id", result.getProviderMsgId())
                    .set("sent_at", now)
                    .set("fail_reason", null)
                    .set("next_retry_at", null);
        } else if (attempts < maxAttempts) {
            toStatus = "PENDING";
            int index = Math.min(attempts - 1, RETRY_MINUTES.size() - 1);
            update.set("status", toStatus)
                    .set("fail_reason", truncate(result.getFailReason()))
                    .set("next_retry_at", now.plusMinutes(RETRY_MINUTES.get(index)));
        } else {
            toStatus = "FAILED";
            update.set("status", toStatus)
                    .set("fail_reason", truncate(result.getFailReason()))
                    .set("next_retry_at", null);
        }
        if (deliveryMapper.update(null, update) > 0) {
            delivery.setStatus(toStatus);
            delivery.setAttempts(attempts);
            recordEvent(message.getId(), delivery.getId(), from, toStatus, "system");
        }
    }

    /** 定时扫描：到期消息原子转 SENDING 后分发；认领失败说明其他实例已处理。 */
    public int dispatchScheduled() {
        List<MsgMessage> due = messageMapper.selectList(Wrappers.<MsgMessage>lambdaQuery()
                .eq(MsgMessage::getStatus, "SCHEDULED")
                .le(MsgMessage::getSendTime, LocalDateTime.now())
                .last("LIMIT " + batchSize));
        int dispatched = 0;
        for (MsgMessage message : due) {
            int rows = messageMapper.update(null, Wrappers.<MsgMessage>update()
                    .set("status", "SENDING")
                    .set("updated_at", LocalDateTime.now())
                    .eq("id", message.getId())
                    .eq("status", "SCHEDULED"));
            if (rows == 0) {
                continue;
            }
            message.setStatus("SENDING");
            dispatchAll(message);
            dispatched++;
        }
        return dispatched;
    }

    /** 补偿扫描：认领到期重试以及从未分发的投递，避免 next_retry_at 写入后无人消费。 */
    public int dispatchDueRetries() {
        List<MsgDelivery> due = deliveryMapper.selectList(Wrappers.<MsgDelivery>lambdaQuery()
                .in(MsgDelivery::getStatus, "PENDING", "QUEUED")
                .and(w -> w.isNull(MsgDelivery::getNextRetryAt)
                        .or().le(MsgDelivery::getNextRetryAt, LocalDateTime.now()))
                .orderByAsc(MsgDelivery::getNextRetryAt)
                .last("LIMIT " + batchSize));
        Set<String> messageIds = new LinkedHashSet<>();
        for (MsgDelivery delivery : due) {
            MsgMessage message = messageMapper.selectById(delivery.getMessageId());
            if (message == null || "CANCELLED".equals(message.getStatus())
                    || "SCHEDULED".equals(message.getStatus())) {
                continue;
            }
            if (!claimDelivery(delivery.getId(), "PENDING", "QUEUED")) {
                continue;
            }
            delivery.setStatus("SENDING");
            dispatchClaimed(delivery, message);
            messageIds.add(message.getId());
        }
        for (String messageId : messageIds) {
            refreshMessageStatus(messageMapper.selectById(messageId));
        }
        return due.size();
    }

    /** 进程崩溃残留的 SENDING 投递重新置为 PENDING，交给下一轮到期扫描。 */
    public int recoverStaleSending() {
        LocalDateTime staleBefore = LocalDateTime.now().minusMinutes(Math.max(1, staleSendingMinutes));
        List<MsgDelivery> stale = deliveryMapper.selectList(Wrappers.<MsgDelivery>lambdaQuery()
                .eq(MsgDelivery::getStatus, "SENDING")
                .le(MsgDelivery::getUpdatedAt, staleBefore)
                .last("LIMIT " + batchSize));
        int recovered = 0;
        for (MsgDelivery delivery : stale) {
            recovered += deliveryMapper.update(null, Wrappers.<MsgDelivery>update()
                    .set("status", "PENDING")
                    .set("next_retry_at", LocalDateTime.now())
                    .set("updated_at", LocalDateTime.now())
                    .eq("id", delivery.getId())
                    .eq("status", "SENDING")
                    .le("updated_at", staleBefore));
        }
        return recovered;
    }

    /** 渠道 HTTP 调用不得留在数据库事务内：提交后再分发。无事务环境（单测）直接分发。 */
    private void dispatchAfterCommit(MsgMessage message) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchAll(message);
                }
            });
        } else {
            dispatchAll(message);
        }
    }

    /** 内部服务调用：服务级鉴权已通过，不做用户级可见性过滤。 */
    public void retry(String messageId) {
        retry(messageId, null, null, true);
    }

    /** 重试失败投递： attempts 清零后重新分发。 */
    @Transactional
    public void retry(String messageId, String subject, String orgCode, boolean superAdmin) {
        MsgMessage message = messageMapper.selectById(messageId);
        if (message == null || "CANCELLED".equals(message.getStatus())) {
            return;
        }
        requireVisible(message, receiversOf(messageId), subject, orgCode, superAdmin);
        LocalDateTime now = LocalDateTime.now();
        List<MsgDelivery> failed = deliveryMapper.selectList(Wrappers.<MsgDelivery>lambdaQuery()
                .eq(MsgDelivery::getMessageId, messageId)
                .in(MsgDelivery::getStatus, "FAILED", "EXPIRED"));
        for (MsgDelivery delivery : failed) {
            deliveryMapper.update(null, Wrappers.<MsgDelivery>update()
                    .set("status", "PENDING")
                    .set("attempts", 0)
                    .set("fail_reason", null)
                    .set("next_retry_at", now)
                    .set("updated_at", now)
                    .eq("id", delivery.getId())
                    .in("status", "FAILED", "EXPIRED"));
        }
        messageMapper.update(null, Wrappers.<MsgMessage>update()
                .set("status", "SENDING")
                .set("updated_at", now)
                .eq("id", messageId)
                .ne("status", "CANCELLED"));
        message.setStatus("SENDING");
        dispatchAfterCommit(message);
    }

    /** 内部服务调用：服务级鉴权已通过，不做用户级可见性过滤。 */
    public void cancel(String messageId) {
        cancel(messageId, null, null, true);
    }

    @Transactional
    public void cancel(String messageId, String subject, String orgCode, boolean superAdmin) {
        MsgMessage message = messageMapper.selectById(messageId);
        if (message == null || "SENT".equals(message.getStatus()) || "CANCELLED".equals(message.getStatus())) {
            return;
        }
        requireVisible(message, receiversOf(messageId), subject, orgCode, superAdmin);
        LocalDateTime now = LocalDateTime.now();
        int rows = messageMapper.update(null, Wrappers.<MsgMessage>update()
                .set("status", "CANCELLED")
                .set("updated_at", now)
                .eq("id", messageId)
                .ne("status", "SENT"));
        if (rows == 0) {
            return;
        }
        recordEvent(messageId, null, message.getStatus(), "CANCELLED", "user");
        // 含 SENDING：在途发送完成后也不能把已取消消息改回 SENT。
        deliveryMapper.update(null, Wrappers.<MsgDelivery>update()
                .set("status", "FAILED")
                .set("fail_reason", "cancelled")
                .set("next_retry_at", null)
                .set("updated_at", now)
                .eq("message_id", messageId)
                .in("status", "PENDING", "QUEUED", "SENDING"));
    }

    /** 阅读回执：更新投递状态，WEB 渠道同步更新 sys_message.read_at。 */
    @Transactional
    public void markRead(String deliveryId, String userId, String orgCode, boolean superAdmin) {
        MsgDelivery delivery = deliveryMapper.selectById(deliveryId);
        if (delivery == null || delivery.getReadAt() != null) {
            return;
        }
        MsgMessage message = messageMapper.selectById(delivery.getMessageId());
        requireVisible(message, receiversOf(delivery.getMessageId()), userId, orgCode, superAdmin);
        LocalDateTime now = LocalDateTime.now();
        String from = delivery.getStatus();
        delivery.setReadAt(now);
        delivery.setStatus("READ");
        delivery.setUpdatedAt(now);
        deliveryMapper.updateById(delivery);
        recordEvent(delivery.getMessageId(), delivery.getId(), from, "READ", userId);
        if ("WEB".equals(delivery.getChannel()) && StringUtils.hasText(delivery.getProviderMsgId())) {
            SysMessage sysMessage = sysMessageMapper.selectById(delivery.getProviderMsgId());
            if (sysMessage != null && sysMessage.getReadAt() == null) {
                sysMessage.setReadAt(now);
                sysMessageMapper.updateById(sysMessage);
            }
        }
    }

    /** 内部服务调用：服务级鉴权已通过，不做用户级可见性过滤。 */
    public MessageVO get(String messageId) {
        return get(messageId, null, null, true);
    }

    public MessageVO get(String messageId, String subject, String orgCode, boolean superAdmin) {
        MsgMessage message = messageMapper.selectById(messageId);
        if (message == null) {
            throw new IllegalArgumentException("消息不存在");
        }
        requireVisible(message, receiversOf(messageId), subject, orgCode, superAdmin);
        return toVO(message);
    }

    public List<MessageVO> list(String productCode, String bizType, String bizId, String status,
                                String orgCode, String subject, boolean superAdmin) {
        var wrapper = Wrappers.<MsgMessage>lambdaQuery();
        if (StringUtils.hasText(productCode)) wrapper.eq(MsgMessage::getProductCode, productCode);
        if (StringUtils.hasText(bizType)) wrapper.eq(MsgMessage::getBizType, bizType);
        if (StringUtils.hasText(bizId)) wrapper.eq(MsgMessage::getBizId, bizId);
        if (StringUtils.hasText(status)) wrapper.eq(MsgMessage::getStatus, status);
        wrapper.orderByDesc(MsgMessage::getCreatedAt).last("LIMIT 200");
        List<MsgMessage> messages = messageMapper.selectList(wrapper);
        if (superAdmin) {
            return messages.stream().map(this::toVO).collect(Collectors.toList());
        }
        if (messages.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> ids = messages.stream().map(MsgMessage::getId).collect(Collectors.toList());
        Map<String, List<MsgReceiver>> receiversByMessage = receiverMapper.selectList(
                        Wrappers.<MsgReceiver>lambdaQuery().in(MsgReceiver::getMessageId, ids))
                .stream().collect(Collectors.groupingBy(MsgReceiver::getMessageId));
        return messages.stream()
                .filter(m -> isVisible(m, receiversByMessage.getOrDefault(m.getId(), Collections.emptyList()),
                        subject, orgCode, false))
                .map(this::toVO)
                .collect(Collectors.toList());
    }

    private List<MsgReceiver> receiversOf(String messageId) {
        return receiverMapper.selectList(Wrappers.<MsgReceiver>lambdaQuery()
                .eq(MsgReceiver::getMessageId, messageId));
    }

    /**
     * 可见性规则：超管全部可见；否则若消息指定了用户接收人，只有这些接收人可见；
     * 未指定用户接收人时按消息所属机构过滤。
     */
    private boolean isVisible(MsgMessage message, List<MsgReceiver> receivers,
                              String subject, String orgCode, boolean superAdmin) {
        if (superAdmin) {
            return true;
        }
        if (message == null || !StringUtils.hasText(subject)) {
            return false;
        }
        boolean hasUserReceiver = receivers.stream()
                .anyMatch(r -> StringUtils.hasText(r.getUserId()));
        if (hasUserReceiver) {
            return receivers.stream().anyMatch(r -> subject.equals(r.getUserId()));
        }
        return StringUtils.hasText(orgCode) && orgCode.equals(message.getOrgCode());
    }

    private void requireVisible(MsgMessage message, List<MsgReceiver> receivers,
                                String subject, String orgCode, boolean superAdmin) {
        if (!isVisible(message, receivers, subject, orgCode, superAdmin)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权访问该消息");
        }
    }

    public List<SysMessage> inbox(String userId, String type, Boolean unread) {
        var wrapper = Wrappers.<SysMessage>lambdaQuery().eq(SysMessage::getUserId, userId);
        if (StringUtils.hasText(type)) {
            wrapper.eq(SysMessage::getType, type);
        }
        if (Boolean.TRUE.equals(unread)) {
            wrapper.isNull(SysMessage::getReadAt);
        }
        return sysMessageMapper.selectList(wrapper
                .orderByDesc(SysMessage::getCreatedAt)
                .last("LIMIT 200"));
    }

    /** 前端按站内信 id 标记已读：同步回填 msg_delivery.read_at。 */
    @Transactional
    public void markInboxRead(String sysMessageId, String userId, String orgCode, boolean superAdmin) {
        SysMessage sysMessage = sysMessageMapper.selectById(sysMessageId);
        if (sysMessage == null) {
            throw new IllegalArgumentException("站内消息不存在");
        }
        if (!superAdmin && !userId.equals(sysMessage.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权操作该消息");
        }
        MsgDelivery delivery = deliveryMapper.selectOne(Wrappers.<MsgDelivery>lambdaQuery()
                .eq(MsgDelivery::getProviderMsgId, sysMessageId)
                .last("LIMIT 1"));
        if (delivery != null && delivery.getReadAt() == null) {
            markRead(delivery.getId(), userId, orgCode, superAdmin);
            return;
        }
        if (sysMessage.getReadAt() == null) {
            sysMessage.setReadAt(LocalDateTime.now());
            sysMessageMapper.updateById(sysMessage);
        }
    }

    public long unreadCount(String userId) {
        return sysMessageMapper.selectCount(Wrappers.<SysMessage>lambdaQuery()
                .eq(SysMessage::getUserId, userId)
                .isNull(SysMessage::getReadAt));
    }

    private void refreshMessageStatus(MsgMessage message) {
        if (message == null || "CANCELLED".equals(message.getStatus())
                || "SCHEDULED".equals(message.getStatus())) {
            return;
        }
        String messageId = message.getId();
        List<MsgDelivery> deliveries = deliveryMapper.selectList(
                Wrappers.<MsgDelivery>lambdaQuery().eq(MsgDelivery::getMessageId, messageId));
        if (deliveries.isEmpty()) {
            // 无接收人的机构公告没有投递记录，到期后直接收敛为 SENT。
            if ("SENDING".equals(message.getStatus())) {
                int rows = messageMapper.update(null, Wrappers.<MsgMessage>update()
                        .set("status", "SENT")
                        .set("updated_at", LocalDateTime.now())
                        .eq("id", messageId)
                        .ne("status", "CANCELLED"));
                if (rows > 0) {
                    message.setStatus("SENT");
                    recordEvent(messageId, null, null, "SENT", "system");
                }
            }
            return;
        }
        boolean pending = deliveries.stream().anyMatch(d ->
                "PENDING".equals(d.getStatus()) || "QUEUED".equals(d.getStatus()));
        boolean failed = deliveries.stream().anyMatch(d ->
                "FAILED".equals(d.getStatus()) || "EXPIRED".equals(d.getStatus()));
        boolean sent = deliveries.stream().anyMatch(d ->
                "SENT".equals(d.getStatus()) || "DELIVERED".equals(d.getStatus()) || "READ".equals(d.getStatus()));
        String status = "SENDING";
        if (!pending) {
            if (sent && failed) status = "PARTIAL";
            else if (sent) status = "SENT";
            else if (failed) status = "FAILED";
        }
        if (!status.equals(message.getStatus())) {
            int rows = messageMapper.update(null, Wrappers.<MsgMessage>update()
                    .set("status", status)
                    .set("updated_at", LocalDateTime.now())
                    .eq("id", messageId)
                    .ne("status", "CANCELLED"));
            if (rows > 0) {
                message.setStatus(status);
                recordEvent(messageId, null, null, status, "system");
            }
        }
    }

    private void recordEvent(String messageId, String deliveryId, String from, String to, String operator) {
        MsgMessageEvent event = new MsgMessageEvent();
        event.setId(UUID.randomUUID().toString());
        event.setMessageId(messageId);
        event.setDeliveryId(deliveryId);
        event.setFromStatus(from);
        event.setToStatus(to);
        event.setOperator(operator);
        event.setCreatedAt(LocalDateTime.now());
        eventMapper.insert(event);
    }

    private List<String> normalizeChannels(List<String> channels) {
        if (channels == null) {
            return new ArrayList<>();
        }
        return channels.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .map(String::toUpperCase)
                .distinct()
                .collect(Collectors.toList());
    }

    private MessageVO toVO(MsgMessage message) {
        MessageVO vo = new MessageVO();
        vo.setMessageId(message.getId());
        vo.setStatus(message.getStatus());
        vo.setProductCode(message.getProductCode());
        vo.setBizType(message.getBizType());
        vo.setBizId(message.getBizId());
        vo.setTitle(message.getTitle());
        vo.setContent(message.getContent());
        vo.setSendTime(message.getSendTime());
        vo.setCreatedAt(message.getCreatedAt());
        List<MsgDelivery> deliveries = deliveryMapper.selectList(
                Wrappers.<MsgDelivery>lambdaQuery().eq(MsgDelivery::getMessageId, message.getId()));
        vo.setDeliveries(deliveries.stream().map(d -> {
            DeliveryVO dv = new DeliveryVO();
            dv.setId(d.getId());
            dv.setChannel(d.getChannel());
            dv.setStatus(d.getStatus());
            dv.setProviderMsgId(d.getProviderMsgId());
            dv.setSentAt(d.getSentAt());
            dv.setReadAt(d.getReadAt());
            dv.setFailReason(d.getFailReason());
            return dv;
        }).collect(Collectors.toList()));
        return vo;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> fromJson(String json) {
        if (!StringUtils.hasText(json)) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    /** 显式幂等键去重；缺省键带随机后缀以支持同业务再次触发，超长键哈希后适配 128 列宽。 */
    private static String normalizeIdempotencyKey(SendMessageRequest request) {
        String key = StringUtils.hasText(request.getIdempotencyKey())
                ? request.getIdempotencyKey().trim()
                : request.getProductCode() + ":" + request.getBizType() + ":" + request.getBizId()
                        + ":" + UUID.randomUUID().toString().replace("-", "");
        return key.length() <= 128 ? key : "h:" + sha256Hex(key);
    }

    private static String sha256Hex(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >> 4) & 0xf, 16));
                sb.append(Character.forDigit(b & 0xf, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 1000 ? value.substring(0, 1000) : value;
    }
}
