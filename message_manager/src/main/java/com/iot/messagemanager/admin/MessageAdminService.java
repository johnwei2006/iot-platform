package com.iot.messagemanager.admin;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.messagemanager.mapper.MsgDeliveryMapper;
import com.iot.messagemanager.mapper.MsgMessageEventMapper;
import com.iot.messagemanager.mapper.MsgMessageMapper;
import com.iot.messagemanager.mapper.MsgReceiverMapper;
import com.iot.messagemanager.model.MsgDelivery;
import com.iot.messagemanager.model.MsgMessage;
import com.iot.messagemanager.model.MsgMessageEvent;
import com.iot.messagemanager.model.MsgReceiver;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 消息监控与统计：全部数据来自 message_manager 自身表，避免跨服务拼接。 */
@Service
public class MessageAdminService {

    private static final Set<String> SENT_STATUSES = Set.of("SENT", "DELIVERED", "READ");
    private static final Set<String> FAILED_STATUSES = Set.of("FAILED", "EXPIRED");

    private final MsgMessageMapper messageMapper;
    private final MsgReceiverMapper receiverMapper;
    private final MsgDeliveryMapper deliveryMapper;
    private final MsgMessageEventMapper eventMapper;

    public MessageAdminService(MsgMessageMapper messageMapper, MsgReceiverMapper receiverMapper,
                               MsgDeliveryMapper deliveryMapper, MsgMessageEventMapper eventMapper) {
        this.messageMapper = messageMapper;
        this.receiverMapper = receiverMapper;
        this.deliveryMapper = deliveryMapper;
        this.eventMapper = eventMapper;
    }

    /** 消息监控列表：按机构/业务/状态/调用人/时间筛选，附接收人与投递汇总。 */
    public Map<String, Object> pageMessages(int page, int size, String orgCode, String productCode,
                                            String bizType, String status, String creator,
                                            LocalDateTime startTime, LocalDateTime endTime) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(size, 200));
        var query = Wrappers.<MsgMessage>lambdaQuery()
                .eq(StringUtils.hasText(orgCode), MsgMessage::getOrgCode, orgCode)
                .eq(StringUtils.hasText(productCode), MsgMessage::getProductCode, productCode)
                .eq(StringUtils.hasText(bizType), MsgMessage::getBizType, bizType)
                .eq(StringUtils.hasText(status), MsgMessage::getStatus, status)
                .like(StringUtils.hasText(creator), MsgMessage::getCreator, creator)
                .ge(startTime != null, MsgMessage::getCreatedAt, startTime)
                .le(endTime != null, MsgMessage::getCreatedAt, endTime)
                .orderByDesc(MsgMessage::getCreatedAt);
        Page<MsgMessage> result = messageMapper.selectPage(new Page<>(safePage, safeSize), query);
        List<MsgMessage> records = result.getRecords();
        List<String> ids = records.stream().map(MsgMessage::getId)
                .filter(StringUtils::hasText).toList();
        List<MsgDelivery> deliveries = ids.isEmpty() ? List.of()
                : deliveryMapper.selectList(Wrappers.<MsgDelivery>lambdaQuery()
                        .in(MsgDelivery::getMessageId, ids));

        Map<String, Set<String>> receiversByMessage = new HashMap<>();
        Map<String, Long> sentByMessage = new HashMap<>();
        Map<String, Long> failedByMessage = new HashMap<>();
        for (MsgDelivery delivery : deliveries) {
            String messageId = delivery.getMessageId();
            receiversByMessage.computeIfAbsent(messageId, key -> new HashSet<>()).add(delivery.getReceiverId());
            if (SENT_STATUSES.contains(delivery.getStatus())) {
                sentByMessage.merge(messageId, 1L, Long::sum);
            }
            if (FAILED_STATUSES.contains(delivery.getStatus())) {
                failedByMessage.merge(messageId, 1L, Long::sum);
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (MsgMessage message : records) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("messageId", message.getId());
            row.put("orgCode", message.getOrgCode());
            row.put("productCode", message.getProductCode());
            row.put("bizType", message.getBizType());
            row.put("bizId", message.getBizId());
            row.put("title", message.getTitle());
            row.put("status", message.getStatus());
            row.put("creator", message.getCreator());
            row.put("templateCode", message.getTemplateCode());
            row.put("sendTime", message.getSendTime());
            row.put("createdAt", message.getCreatedAt());
            row.put("receiverCount", receiversByMessage.getOrDefault(message.getId(), Set.of()).size());
            row.put("sentCount", sentByMessage.getOrDefault(message.getId(), 0L));
            row.put("failedCount", failedByMessage.getOrDefault(message.getId(), 0L));
            rows.add(row);
        }

        Map<String, Object> resultMap = new LinkedHashMap<>();
        resultMap.put("records", rows);
        resultMap.put("total", result.getTotal());
        resultMap.put("page", safePage);
        resultMap.put("size", safeSize);
        resultMap.put("pages", result.getPages());
        return resultMap;
    }

    /** 消息详情：消息主记录 + 接收人 + 逐渠道投递 + 状态流水。 */
    public Map<String, Object> detail(String messageId) {
        MsgMessage message = messageMapper.selectById(messageId);
        if (message == null) {
            throw new IllegalArgumentException("消息不存在");
        }
        List<MsgReceiver> receivers = receiverMapper.selectList(Wrappers.<MsgReceiver>lambdaQuery()
                .eq(MsgReceiver::getMessageId, messageId));
        List<MsgDelivery> deliveries = deliveryMapper.selectList(Wrappers.<MsgDelivery>lambdaQuery()
                .eq(MsgDelivery::getMessageId, messageId));
        List<MsgMessageEvent> events = eventMapper.selectList(Wrappers.<MsgMessageEvent>lambdaQuery()
                .eq(MsgMessageEvent::getMessageId, messageId)
                .orderByAsc(MsgMessageEvent::getCreatedAt));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("message", message);
        result.put("receivers", receivers);
        result.put("deliveries", deliveries);
        result.put("events", events);
        return result;
    }

    /** 统计总览：按机构 / 业务类型 / 用户 / 通知方式 / 状态分组。 */
    public Map<String, Object> stats(String orgCode, LocalDateTime startTime, LocalDateTime endTime) {
        LocalDateTime end = endTime == null ? LocalDateTime.now() : endTime;
        LocalDateTime start = startTime == null ? end.minusDays(7) : startTime;
        List<MsgMessage> messages = messageMapper.selectList(Wrappers.<MsgMessage>lambdaQuery()
                .ge(MsgMessage::getCreatedAt, start)
                .le(MsgMessage::getCreatedAt, end)
                .eq(StringUtils.hasText(orgCode), MsgMessage::getOrgCode, orgCode)
                .last("LIMIT 10000"));
        List<String> ids = messages.stream().map(MsgMessage::getId)
                .filter(StringUtils::hasText).toList();
        List<MsgReceiver> receivers = ids.isEmpty() ? List.of()
                : receiverMapper.selectList(Wrappers.<MsgReceiver>lambdaQuery()
                        .in(MsgReceiver::getMessageId, ids).last("LIMIT 100000"));
        List<MsgDelivery> deliveries = ids.isEmpty() ? List.of()
                : deliveryMapper.selectList(Wrappers.<MsgDelivery>lambdaQuery()
                        .in(MsgDelivery::getMessageId, ids).last("LIMIT 100000"));

        long sent = deliveries.stream().filter(d -> SENT_STATUSES.contains(d.getStatus())).count();
        long failed = deliveries.stream().filter(d -> FAILED_STATUSES.contains(d.getStatus())).count();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("start", start);
        result.put("end", end);
        result.put("totalMessages", messages.size());
        result.put("totalReceivers", receivers.size());
        result.put("totalDeliveries", deliveries.size());
        result.put("sentCount", sent);
        result.put("failedCount", failed);
        result.put("successRate", deliveries.isEmpty() ? 0.0
                : Math.round(sent * 10000.0 / deliveries.size()) / 100.0);
        result.put("byOrg", counts(messages.stream().map(m -> text(m.getOrgCode(), "UNKNOWN"))));
        result.put("byType", counts(messages.stream().map(m -> text(m.getBizType(), "UNKNOWN"))));
        result.put("byStatus", counts(messages.stream().map(m -> text(m.getStatus(), "UNKNOWN"))));
        result.put("byUser", counts(receivers.stream().map(r -> text(r.getUserId(), "UNKNOWN"))));
        result.put("byChannel", counts(deliveries.stream().map(d -> text(d.getChannel(), "UNKNOWN"))));
        return result;
    }

    private static List<Map<String, Object>> counts(Stream<String> values) {
        return values.collect(Collectors.groupingBy(key -> key, Collectors.counting()))
                .entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(entry -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("name", entry.getKey());
                    item.put("count", entry.getValue());
                    return item;
                })
                .collect(Collectors.toList());
    }

    private static String text(String value, String fallback) {
        return StringUtils.hasText(value) ? value : fallback;
    }
}
