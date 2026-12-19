package com.iot.thirdparty.persist;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Date;

/** 原始报文留痕（Mongo proxy 库 third_raw_log，TTL 7 天），仅排障用，不参与业务。 */
@Component
public class RawLogWriter {

    private static final Logger log = LoggerFactory.getLogger(RawLogWriter.class);
    private static final int MAX_PAYLOAD = 65536;

    private final MongoTemplate mongoTemplate;

    public RawLogWriter(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public void write(String vendorCode, String gatewayCode, String direction,
                      String topicOrUrl, byte[] payload, String status, String error) {
        try {
            String text = payload == null ? "" : new String(payload, StandardCharsets.UTF_8);
            if (text.length() > MAX_PAYLOAD) {
                text = text.substring(0, MAX_PAYLOAD);
            }
            RawLog entry = new RawLog();
            entry.setVendorCode(vendorCode);
            entry.setGatewayCode(gatewayCode);
            entry.setDirection(direction);
            entry.setTopicOrUrl(topicOrUrl);
            entry.setPayload(text);
            entry.setStatus(status);
            entry.setError(error);
            entry.setReceivedAt(new Date());
            mongoTemplate.insert(entry);
        } catch (Exception e) {
            log.warn("raw log write failed: vendor={} reason={}", vendorCode, e.getMessage());
        }
    }

    @Document(collection = "third_raw_log")
    public static class RawLog {
        @Id
        private String id;
        private String vendorCode;
        private String gatewayCode;
        private String direction;
        private String topicOrUrl;
        private String payload;
        @Indexed(expireAfter = "7d")
        private Date receivedAt;
        private String status;
        private String error;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getVendorCode() { return vendorCode; }
        public void setVendorCode(String vendorCode) { this.vendorCode = vendorCode; }
        public String getGatewayCode() { return gatewayCode; }
        public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
        public String getDirection() { return direction; }
        public void setDirection(String direction) { this.direction = direction; }
        public String getTopicOrUrl() { return topicOrUrl; }
        public void setTopicOrUrl(String topicOrUrl) { this.topicOrUrl = topicOrUrl; }
        public String getPayload() { return payload; }
        public void setPayload(String payload) { this.payload = payload; }
        public Date getReceivedAt() { return receivedAt; }
        public void setReceivedAt(Date receivedAt) { this.receivedAt = receivedAt; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getError() { return error; }
        public void setError(String error) { this.error = error; }
    }
}
