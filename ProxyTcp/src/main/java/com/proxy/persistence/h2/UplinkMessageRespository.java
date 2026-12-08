package com.proxy.persistence.h2;

import java.util.Date;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.proxy.persistence.h2.model.UplinkMessage;

@Repository
public interface UplinkMessageRespository extends JpaRepository<UplinkMessage,Integer>{

	@Query(value = "select v from UplinkMessage v where v.messageId = :messageId and v.deviceId = :deviceId")
	UplinkMessage queryUplinkMessage(@Param("deviceId") String deviceId, @Param("messageId") long messageId);

	@Query(value = "select v from UplinkMessage v where v.eventId = :eventId and v.deviceId = :deviceId")
	UplinkMessage queryUplinkMessageByEventId(@Param("deviceId") String deviceId, @Param("eventId") long eventId);
	
	@Query(value = "select v from UplinkMessage v")
	List<UplinkMessage> queryAllUplinkMessages();

	@Transactional
	@Modifying
	@Query(value = "delete UplinkMessage v where v.deviceId = :deviceId and v.messageId = :messageId")
	int deleteUplinkMessage(@Param("deviceId") String deviceId, @Param("messageId") long messageId);

	@Transactional
	@Modifying
	@Query(value = "delete UplinkMessage v where v.deviceId = :deviceId")
	int deleteUplinkMessageByVehicle(@Param("deviceId") String deviceId);
	
	@Transactional
	@Modifying
	@Query(value = "delete UplinkMessage v where v.receivedTime <= :receivedTime")
	int deleteUplinkMessageLaterThanTime(@Param("receivedTime") Date receivedTime);

	@Query(value = "select v from UplinkMessage v where v.dedupKey = :dedupKey")
	UplinkMessage queryUplinkMessageByDedupKey(@Param("dedupKey") String dedupKey);

	@Query(value = "select v from UplinkMessage v where v.publishStatus = :publishStatus")
	List<UplinkMessage> queryUplinkMessagesByPublishStatus(@Param("publishStatus") String publishStatus);

	@Transactional
	@Modifying
	@Query(value = "update UplinkMessage v set v.publishStatus = :publishStatus where v.dedupKey = :dedupKey")
	int markUplinkMessagePublished(@Param("dedupKey") String dedupKey, @Param("publishStatus") String publishStatus);

	@Transactional
	@Modifying
	@Query(value = "delete UplinkMessage v where v.dedupKey = :dedupKey")
	int deleteUplinkMessageByDedupKey(@Param("dedupKey") String dedupKey);

}
