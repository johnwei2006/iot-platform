package com.proxy.persistence.mongodb;

import java.util.Date;
import java.util.List;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Profile;

import com.mongodb.client.result.DeleteResult;
import com.mongodb.client.result.UpdateResult;
import com.proxy.persistence.mongodb.model.UplinkMessage;

@Service
@Profile("mongo")
public class UplinkMessageRepositoryImpl implements UplinkMessageRepositoryCustom{
    private static final Logger logger = LoggerFactory.getLogger(UplinkMessageRepositoryImpl.class);

    @Resource
    private MongoOperations mongoTemplate;

    /** 稀疏唯一索引：历史无 dedupKey 的文档不参与，迁移清理后再补齐。 */
    @PostConstruct
    public void ensureDedupIndex() {
        try {
            mongoTemplate.indexOps(UplinkMessage.class).ensureIndex(
                    new Index().on("dedupKey", Sort.Direction.ASC)
                            .named("uplink_dedup_key_idx")
                            .unique()
                            .sparse());
        } catch (Exception e) {
            logger.error("Failed to ensure unique dedupKey index; refusing to start with unsafe dedup", e);
            throw new IllegalStateException("Ensure unique dedupKey index failed", e);
        }
    }

    public UplinkMessage queryUplinkMessage(String gatewayId, long messageId) {
        Query query = new Query(Criteria.where("gatewayId").is(gatewayId).and("messageId").is(messageId));
        
        List<UplinkMessage> gateways = mongoTemplate.find(query, UplinkMessage.class);
        return gateways == null ? null : (gateways.size() == 0 ? null : gateways.get(0));
	}

    public UplinkMessage queryUplinkMessageByEventId(String gatewayId, long eventId) {
        Query query = new Query(Criteria.where("gatewayId").is(gatewayId).and("eventId").is(eventId));

        List<UplinkMessage> messages = mongoTemplate.find(query, UplinkMessage.class);
        return messages == null ? null : (messages.size() == 0 ? null : messages.get(0));
	}

    public boolean tryClaimUplinkMessage(com.proxy.persistence.model.UplinkMessage uplink) {
        UplinkMessage message = UplinkMessage.fromUplinkMessage(uplink);
        try {
            mongoTemplate.insert(message);
            return true;
        } catch (DataIntegrityViolationException duplicate) {
            return false;
        }
    }

    @Override
    public boolean markUplinkMessagePublished(String dedupKey) {
        Query query = new Query(Criteria.where("dedupKey").is(dedupKey));
        Update update = new Update().set("publishStatus",
                com.proxy.persistence.model.UplinkMessage.PUBLISH_STATUS_PUBLISHED);
        UpdateResult result = mongoTemplate.updateFirst(query, update, UplinkMessage.class);
        return result.getMatchedCount() > 0;
    }

    @Override
    public int deleteUplinkMessageByDedupKey(String dedupKey) {
        Query query = new Query(Criteria.where("dedupKey").is(dedupKey));
        DeleteResult result = mongoTemplate.remove(query, UplinkMessage.class);
        return (int) result.getDeletedCount();
    }

    @Override
    public List<UplinkMessage> queryPendingUplinkMessages() {
        Query query = new Query(Criteria.where("publishStatus")
                .is(com.proxy.persistence.model.UplinkMessage.PUBLISH_STATUS_PENDING));
        return mongoTemplate.find(query, UplinkMessage.class);
    }

    public int saveUplinkMessage(com.proxy.persistence.model.UplinkMessage uplink) {
    	UplinkMessage message = UplinkMessage.fromUplinkMessage(uplink);
    	message = mongoTemplate.save(message);
    	if (message == null)
    		return 0;
    	return 1;
    }
	public int deleteUplinkMessage(String gatewayId, long messageId) {
        Query query = new Query(Criteria.where("gatewayId").is(gatewayId).and("messageId").is(messageId));
        DeleteResult result = mongoTemplate.remove(query, UplinkMessage.class);
        return (int)result.getDeletedCount();
	}

	public int deleteUplinkMessageByGateway(String gatewayId) {
        Query query = new Query(Criteria.where("gatewayId").is(gatewayId));
        DeleteResult result = mongoTemplate.remove(query, UplinkMessage.class);
        return (int)result.getDeletedCount();
	}
	
	public int deleteUplinkMessageLaterThanTime(Date receivedTime) {
        Query query = new Query(Criteria.where("receivedTime").lt(receivedTime));
        DeleteResult result = mongoTemplate.remove(query, UplinkMessage.class);
        return (int)result.getDeletedCount();
	}

	public List<UplinkMessage> queryAllUplinkMessages(){
        return mongoTemplate.findAll(UplinkMessage.class);
	}
}
