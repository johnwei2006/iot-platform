package com.proxy.transport;

import java.util.Date;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.nio.charset.StandardCharsets;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.google.gson.Gson;
import com.proxy.app.Constants;
import com.proxy.app.Constants.Status;
import com.proxy.auth.GatewayAuthConstants;
import com.proxy.auth.GatewayAuthService;
import com.proxy.codec.DecodeException;
import com.proxy.codec.MessageCodeHandler;
import com.proxy.handler.DownlinkProcessor;
import com.proxy.handler.UplinkHandler;
import com.proxy.handler.UplinkProcessor;
import com.proxy.model.CommonTransportMessage;
import com.proxy.model.DownlinkTransportMessage;
import com.proxy.model.Message;
import com.proxy.model.MessageHeader;
import com.proxy.model.ServiceRequest;
import com.proxy.model.UplinkTransportMessage;
import com.proxy.persistence.DownlinkMessageService;
import com.proxy.persistence.UplinkMessageService;
import com.proxy.persistence.GatewayInfoService;
import com.proxy.persistence.model.DownlinkMessage;
import com.proxy.persistence.model.UplinkMessage;
import com.proxy.netty.ChannelRegistry;
import com.proxy.persistence.model.GatewayInfo;
import com.proxy.utils.ByteUtil;
import com.proxy.utils.HexConvert;
import com.proxy.utils.MD5Util;
import com.proxy.utils.TimeToLiveHandler;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.WebResource;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;

@Service
public class TransportUplinkProcessor implements UplinkProcessor {
	private final Logger logger = LoggerFactory.getLogger(this.getClass());

	@Autowired
	Environment environment;

	@Autowired
	private TransportDownlinkProcessor transportDownlinkProcessor;

	@Autowired
	private MessageCodeHandler messageCodeHandler;

	@Autowired
	private TimeToLiveHandler timeToLiveHandler;

	@Autowired
	private GatewayInfoService gatewayInfoService;

	@Autowired
	private GatewayAuthService gatewayAuthService;

	@Autowired
	private DownlinkMessageService downlinkMessageService;

	@Autowired
	private UplinkMessageService uplinkMessageService;
	
	@Autowired
	ResendDownlinkProcessor resendDownlinkProcessor;
	
	@Autowired
	private RabbitTemplate rabbitTemplate;

	private static final String UPLINK_EXCHANGE = "iot.exchange";
	private static final String UPLINK_ROUTING_KEY = "proxy.uplink";
	
    @Autowired
    private LinkedBlockingQueue<Message> receiveQueue;

    @Autowired
    private ChannelRegistry channelRegistry;
    
	private volatile boolean isRunning = true; // 安全关闭线程

	private static final long SHUTDOWN_JOIN_TIMEOUT_MS = 5000L;

	/** 新报文发布与 PENDING 补偿共用，避免同一 dedupKey 并发双发。 */
	private final Object pendingPublishLock = new Object();

	private final Gson mqGson = com.proxy.utils.JsonUtils.gson();

	private Thread uplinkProcessThread;
	
	public void startup() {
		try {
			uplinkProcessThread = new Thread(new UplinkProcessThread(), "Uplink-Process-Thread");
			uplinkProcessThread.start();
		} catch (final Exception e) {
			logger.error("Failed to initialize UplinkProcessThread");
			throw new RuntimeException(e);
		}		
	}

	@PreDestroy
	public void shutdown() {
		isRunning = false;
		Thread thread = uplinkProcessThread;
		if (thread != null) {
			thread.interrupt();
			try {
				thread.join(SHUTDOWN_JOIN_TIMEOUT_MS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				logger.warn("Interrupted while waiting for Uplink-Process-Thread to stop");
			}
		}
	}
	
	private class UplinkProcessThread implements Runnable {
		public void run() {
            while (isRunning) {
                try {
                    // take() 会阻塞，直到有消息 → 不浪费CPU
                    Message message = receiveQueue.take();
                    //Message message = receiveQueue.poll();

                    if(message != null) {
                    // 日志 + 处理（同一个队列取出的消息）
	                    logger.info(" -> 处理消息: ip={}, port={}, 数据长度={}",
	                            message.getIp(),
	                            message.getPort(),
	                            message.getPayload() == null ? 0 : message.getPayload().length);
	
	                    // 真正处理
	                    process(message);
                    } 
   					//wait(10);
                } catch (InterruptedException e) {
                    logger.info("消费线程被中断，退出循环");
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception e) {
                    logger.error("消息处理异常", e);
                }
            }
		}
	}
	
    public void putMessage2ReceiveQueue(Message uplinkMessage) {
    	if(uplinkMessage != null) {
    		receiveQueue.offer(uplinkMessage);
    	}
    }
    
	public void process(Message uplinkMessage) {
		final Message uplinkMsg = uplinkMessage;
		long before = System.currentTimeMillis();
		final byte[] completeMessage = uplinkMessage.getPayload();

		if (completeMessage == null) {
			logger.info("From " + uplinkMsg.getIp() + ":" + uplinkMsg.getPort() + ",  the uplink message is null: " + uplinkMessage.getIp() + ":" + uplinkMessage.getPort());
		}

		UplinkTransportMessage decodedUplinkTransportMessage = null;
		logger.debug("TransportUplinkProcessor process data from " + uplinkMsg.getIp() + ":" + uplinkMsg.getPort() + " size:" + completeMessage.length);
		try {
			// decode the coming transport message
			decodedUplinkTransportMessage = decodeUplinkTransportMessage(uplinkMsg, completeMessage);
		} catch (DecodeException e) {
			logger.error("From " + uplinkMsg.getIp() + ":" + uplinkMsg.getPort() + ",  Error to decode the coming message, " + e.getMessage());
			logger.error("Decode error message:" + e.getMessage());
			logger.error("Coming message:" + HexConvert.toHexString(completeMessage));
			return;
		} catch(Exception err) {
			err.printStackTrace();
			logger.error(err.getMessage());
		}
		logger.info("Received message from " + uplinkMsg.getIp() + ":" + uplinkMsg.getPort() + " size:" + completeMessage.length + "\r\n&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&&");
		logger.info("Gateway Id      : " + decodedUplinkTransportMessage.getGatewayId());
		logger.info("Node    Id      : " + decodedUplinkTransportMessage.getNodeId());
		logger.info("Service type    : " + decodedUplinkTransportMessage.getServiceType());
		logger.info("Service version : " + decodedUplinkTransportMessage.getServiceVersion());
		logger.info("Message Id      : " + decodedUplinkTransportMessage.getMessageId());
		logger.info("Event   Id      : " + decodedUplinkTransportMessage.getEventId());		
		logger.info("Message size    : " + completeMessage.length);
		logger.info("ServiceData size: " + decodedUplinkTransportMessage.getServiceDataSize());
		//logger.info("Event Id: " + decodedUplinkTransportMessage.getEventId());
		
		// ===== 网关认证（传输版本 2）=====
		// 0x69 认证请求本身不经 token 校验，但认证响应需要下行通道，先绑定再处理。
		if (decodedUplinkTransportMessage.getServiceType() == GatewayAuthConstants.SERVICE_TYPE_GATEWAY_AUTH_REQUEST) {
			gatewayAuthService.recordConnection(decodedUplinkTransportMessage.getGatewayId(), uplinkMessage.getIp(), uplinkMessage.getPort());
			channelRegistry.bindGateway(decodedUplinkTransportMessage.getGatewayId(), uplinkMessage.getIp(), uplinkMessage.getPort());
			handleGatewayAuthRequest(decodedUplinkTransportMessage, uplinkMessage);
			return;
		}

		// 非认证报文先校验 token：未认证报文不得覆盖 Channel 绑定或制造 ONLINE 事件
		boolean tokenValid = gatewayAuthService.validateToken(decodedUplinkTransportMessage.getGatewayId(),
				decodedUplinkTransportMessage.getToken(), uplinkMessage.getIp(), uplinkMessage.getPort());
		if (!tokenValid) {
			if (decodedUplinkTransportMessage.getServiceType() == Constants.SERVICETYPE_ACK) {
				// 网关 ACK 校验失败仅记录丢弃，不回 NAK，避免 ACK 风暴
				logger.warn("Gateway ACK rejected (unauthenticated or invalid token): gatewayId="
						+ decodedUplinkTransportMessage.getGatewayId() + ", ip=" + uplinkMessage.getIp() + ":" + uplinkMessage.getPort()
						+ ", messageId=" + decodedUplinkTransportMessage.getMessageId());
				return;
			}
			int nakCode = gatewayAuthService.hasActiveSession(decodedUplinkTransportMessage.getGatewayId())
					? GatewayAuthConstants.NAK_CODE_TOKEN_INVALID
					: GatewayAuthConstants.NAK_CODE_NOT_AUTHENTICATED;
			logger.warn("Gateway uplink rejected (token check failed, nakCode=" + nakCode + "): gatewayId="
					+ decodedUplinkTransportMessage.getGatewayId() + ", ip=" + uplinkMessage.getIp() + ":" + uplinkMessage.getPort()
					+ ", serviceType=" + decodedUplinkTransportMessage.getServiceType()
					+ ", messageId=" + decodedUplinkTransportMessage.getMessageId());
			try {
				sendNakMessage(decodedUplinkTransportMessage, nakCode);
			} catch (Exception e) {
				logger.error("Failed to send NAK to gateway: gatewayId={}, nakCode={}, error={}",
						decodedUplinkTransportMessage.getGatewayId(), nakCode, e.getMessage(), e);
			}
			return;
		}

		// 认证通过后再记录连接事件和绑定 Channel，避免伪造 gatewayId 污染下行路由
		gatewayAuthService.recordConnection(decodedUplinkTransportMessage.getGatewayId(), uplinkMessage.getIp(), uplinkMessage.getPort());
		channelRegistry.bindGateway(decodedUplinkTransportMessage.getGatewayId(), uplinkMessage.getIp(), uplinkMessage.getPort());
		logGatewayConnectStatus(decodedUplinkTransportMessage.getGatewayId(), uplinkMessage.getIp(), uplinkMessage.getPort(), decodedUplinkTransportMessage.getHeader());

		// ack message which comes from gateway, it will stop the process after deleting the send record
		if (decodedUplinkTransportMessage.getServiceType() == Constants.SERVICETYPE_ACK) {
			logger.info("Received ack message from " + decodedUplinkTransportMessage.getGatewayId() + " for service type " + decodedUplinkTransportMessage.getServiceType() + " with message id " + decodedUplinkTransportMessage.getMessageId());
			try {
				dealAckMessage(decodedUplinkTransportMessage);
			} catch (Exception e) {
				// 删除失败保留下行记录，交由下行重发继续补偿，不影响本条 ACK 的接收流程。
				logger.error("Failed to delete acked downlink message: gatewayId={}, messageId={}, error={}",
						decodedUplinkTransportMessage.getGatewayId(), decodedUplinkTransportMessage.getMessageId(), e.getMessage(), e);
			}
			long after = System.currentTimeMillis();
			logger.info("Spend " + (after - before) + " millisecond to process ack message from vin " + decodedUplinkTransportMessage.getGatewayId()  + " with messge id " + decodedUplinkTransportMessage.getMessageId());
		} else {
			try {
				logger.debug("Try to send ack message to gateway : " + decodedUplinkTransportMessage.getGatewayId() + " for service type " + decodedUplinkTransportMessage.getServiceType() + " with message id " + decodedUplinkTransportMessage.getMessageId());
				sendAckMessage(decodedUplinkTransportMessage);
			} catch (Exception e) {
				logger.error("Failed to send ack message to gateway : " + decodedUplinkTransportMessage.getGatewayId() + " for service type " + decodedUplinkTransportMessage.getServiceType() + " with message id " + decodedUplinkTransportMessage.getMessageId());
				logger.error("Error message : " + e.getMessage());
			}
	
		// TTL 过期不再转发；ACK 已回复，设备无需重传
		// if (timeToLiveHandler.hasExpired(decodedUplinkTransportMessage)) {
		// 	logger.warn("Dropped expired uplink message: gatewayId={}, eventId={}, messageId={}",
		// 			decodedUplinkTransportMessage.getGatewayId(), decodedUplinkTransportMessage.getEventId(),
		// 			decodedUplinkTransportMessage.getMessageId());
		// 	return;
		// }

		String serviceProxy = environment.getProperty(Constants.SERVICEPROXY);
		if (serviceProxy == null) {
			logger.error("Couldn't find the service proxy, please setting " + Constants.SERVICEPROXY);
			return;
		}

		ServiceRequest serviceRequest = new ServiceRequest();
		serviceRequest.setGatewayId(decodedUplinkTransportMessage.getGatewayId());
		serviceRequest.setNodeId(decodedUplinkTransportMessage.getNodeId());
		serviceRequest.setMessageId(decodedUplinkTransportMessage.getMessageId());
		serviceRequest.setEventId(decodedUplinkTransportMessage.getEventId());
		serviceRequest.setServiceDataEncoding(decodedUplinkTransportMessage.getServiceDataEncoding());
		serviceRequest.setServiceDataProtocolVersion(decodedUplinkTransportMessage.getServiceDataProtocolVersion());
		serviceRequest.setServiceEncryption(decodedUplinkTransportMessage.getServiceDataEncryption());
		serviceRequest.setServiceType(decodedUplinkTransportMessage.getServiceType());
		serviceRequest.setServiceVersion(decodedUplinkTransportMessage.getServiceVersion());
		serviceRequest.setServiceData(decodedUplinkTransportMessage.getServiceData());

		// PENDING -> PUBLISHED：先原子占位，再发布 MQ。发布失败释放占位，允许设备重传；
		// 发布成功但确认失败时保留 PENDING，由补偿任务继续发布。
		String requestJsonString = mqGson.toJson(serviceRequest);
		UplinkMessage claim = new UplinkMessage();
		claim.setGatewayId(decodedUplinkTransportMessage.getGatewayId());
		claim.setMessageId(decodedUplinkTransportMessage.getMessageId());
		claim.setEventId(decodedUplinkTransportMessage.getEventId());
		claim.setReceivedTime(new Date());
		claim.setDedupKey(UplinkMessage.buildDedupKey(decodedUplinkTransportMessage.getGatewayId(),
				decodedUplinkTransportMessage.getEventId(), decodedUplinkTransportMessage.getMessageId()));
		claim.setPublishStatus(UplinkMessage.PUBLISH_STATUS_PENDING);
		claim.setServiceRequestJson(requestJsonString);

		synchronized (pendingPublishLock) {
			boolean claimed = uplinkMessageService.tryClaimUplinkMessage(claim);
			if (!claimed) {
				logger.debug("From " + uplinkMsg.getIp() + ":" + uplinkMsg.getPort()
						+ ", received duplicated message from gateway : " + decodedUplinkTransportMessage.getGatewayId()
						+ " for service type " + decodedUplinkTransportMessage.getServiceType()
						+ " with message id " + decodedUplinkTransportMessage.getMessageId()
						+ ", dedupKey=" + claim.getDedupKey());
				return;
			}

			try {
				//logger.info("try to call mq with gatewayId: {}, reqeust: {}", decodedUplinkTransportMessage.getGatewayId(), requestJsonString);
				callMQService(requestJsonString, decodedUplinkTransportMessage.getGatewayId());
			} catch (Exception e) {
				logger.error("Failed to publish uplink to MQ, releasing dedup claim: gatewayId={}, eventId={}, messageId={}, dedupKey={}",
						decodedUplinkTransportMessage.getGatewayId(), decodedUplinkTransportMessage.getEventId(),
						decodedUplinkTransportMessage.getMessageId(), claim.getDedupKey(), e);
				try {
					uplinkMessageService.deleteUplinkMessageByDedupKey(claim.getDedupKey());
				} catch (Exception deleteEx) {
					logger.warn("Failed to release dedup claim; PENDING compensation will retry: dedupKey={}",
							claim.getDedupKey(), deleteEx);
				}
				return;
			}

			try {
				if (!uplinkMessageService.markUplinkMessagePublished(claim.getDedupKey())) {
					logger.warn("Failed to confirm PUBLISHED status; PENDING compensation will retry: dedupKey={}",
							claim.getDedupKey());
				}
			} catch (Exception e) {
				logger.warn("Failed to confirm PUBLISHED status; PENDING compensation will retry: dedupKey={}",
						claim.getDedupKey(), e);
			}
		}
		long after = System.currentTimeMillis();
		logger.debug("Spend " + (after - before) + " millisecond to process the uplink message from " + decodedUplinkTransportMessage.getGatewayId() + " for service type " + decodedUplinkTransportMessage.getServiceType() + " with message id " + decodedUplinkTransportMessage.getMessageId());
		}
		
	}

	private void callMQService(String requestJsonString, String gatewayId) {
		try {
			logger.info("Call MQ Service : " + requestJsonString);
			MessagePostProcessor postProcessor = message -> {
				message.getMessageProperties().setContentType("application/json");
				return message;
			};
			rabbitTemplate.convertAndSend(UPLINK_EXCHANGE, UPLINK_ROUTING_KEY,
					requestJsonString.getBytes(StandardCharsets.UTF_8), postProcessor);
			logger.info("Published uplink ServiceRequest to " + UPLINK_EXCHANGE + "/" + UPLINK_ROUTING_KEY + " for gateway " + gatewayId);
		} catch (Exception e) {
			logger.error("Failed to publish uplink ServiceRequest to MQ for gateway "
					+ gatewayId + ": " + e.getMessage(), e);
			throw new RuntimeException("Failed to publish uplink ServiceRequest to MQ", e);
		}
	}

	/** 补偿发布：处理上次已占位但未确认 PUBLISHED 的记录。 */
	@Scheduled(fixedDelayString = "${uplink.pending-retry-ms:60000}")
	public void retryPendingUplinkMessages() {
		List<UplinkMessage> pending;
		try {
			pending = uplinkMessageService.queryPendingUplinkMessages();
		} catch (Exception e) {
			logger.error("Failed to query PENDING uplink messages for compensation", e);
			return;
		}
		if (pending == null || pending.isEmpty()) {
			return;
		}

		for (UplinkMessage item : pending) {
			String dedupKey = item.getDedupKey();
			String requestJsonString = item.getServiceRequestJson();
			if (dedupKey == null || requestJsonString == null || requestJsonString.isEmpty()) {
				logger.warn("Dropping invalid PENDING uplink record without dedupKey or payload: gatewayId={}, dedupKey={}",
						item.getGatewayId(), dedupKey);
				deletePendingClaim(dedupKey);
				continue;
			}

			synchronized (pendingPublishLock) {
				try {
					//logger.info("try to call mq with gatewayId: {}, reqeust: {}", item.getGatewayId(), requestJsonString);
					callMQService(requestJsonString, item.getGatewayId());
				} catch (Exception e) {
					logger.error("Failed to retry PENDING uplink message: gatewayId={}, dedupKey={}",
							item.getGatewayId(), dedupKey, e);
					continue;
				}
				try {
					if (!uplinkMessageService.markUplinkMessagePublished(dedupKey)) {
						logger.warn("PENDING uplink republished but PUBLISHED confirmation failed: dedupKey={}", dedupKey);
					}
				} catch (Exception e) {
					logger.warn("PENDING uplink republished but PUBLISHED confirmation failed: dedupKey={}", dedupKey, e);
				}
			}
		}
	}

	private void deletePendingClaim(String dedupKey) {
		if (dedupKey == null) {
			return;
		}
		try {
			uplinkMessageService.deleteUplinkMessageByDedupKey(dedupKey);
		} catch (Exception e) {
			logger.warn("Failed to delete invalid PENDING uplink claim: dedupKey={}", dedupKey, e);
		}
	}
	
	private void callWebService(String url, ServiceRequest serviceRequest) {
		try {
			ClientConfig config = new DefaultClientConfig();
			Client client = Client.create(config);
			WebResource webResource = client.resource(url);
			ClientResponse response = webResource.type("application/json").post(ClientResponse.class,serviceRequest);
			response.getStatus();
		} catch (Exception e) {
			e.printStackTrace();
			logger.error("Error to call the backend service, gateway:" + serviceRequest.getGatewayId() + ",service type:" + serviceRequest.getServiceType());
			logger.error(e.getMessage());
		}
	}

	private int logGatewayConnectStatus(String gatewayId, String ip, int port, MessageHeader header) {
		GatewayInfo status = new GatewayInfo();
		status.setGatewayId(gatewayId);
		status.setLastConnectedTime(new Date());
		status.setIp(ip);
		status.setPort(port);
		status.setStatus(GatewayInfo.STATUS_ONLINE);
		status.setTransportProtocol(header.getTransportDataEncoding());
		status.setTransportProtocolVersion(header.getTransportVersion());
		return gatewayInfoService.updateGatewayStatus(status);
	}

	private UplinkTransportMessage decodeUplinkTransportMessage(Message uplinkMsg, byte[] payload) throws DecodeException{
		MessageHeader header = new MessageHeader();
		UplinkTransportMessage decodedUplinkTransportMessage = null;

		if (payload.length < header.getMESSAGE_HEADER_LENGTH() + header.getTRANSPORT_CRC_SIZE()) {
			//logger.info("From " + uplinkMsg.getIp() + ":" + uplinkMsg.getPort() + "(payload.length=" + payload.length + "<" + header.getMESSAGE_HEADER_LENGTH());
			throw new DecodeException(DecodeException.ERRORCODE_LENGTH_LESS_THEN_HEADER, "(payload.length=" + payload.length + "<" + header.getMESSAGE_HEADER_LENGTH());
		}

		header.setTransportDataEncoding(payload[header.getTRANSPORT_ENCODING_INDEX()]);
		header.setTransportVersion(payload[header.getTRANSPORT_VERSION_INDEX()]);

		byte[] transportDataLengthBytes = new byte[header.getTRANSPORT_LENGTH_SIZE()];
    	System.arraycopy(payload, header.getTRANSPORT_LENGTH_INDEX(), transportDataLengthBytes, 0, header.getTRANSPORT_LENGTH_SIZE());
		header.setTransportDataLength(ByteUtil.byte2BigArray2Short(transportDataLengthBytes));

		// the length of message is less than the length of TransportData
		if ((payload.length - header.getMESSAGE_HEADER_LENGTH()) < header.getTransportDataLength() + header.getTRANSPORT_CRC_SIZE()) {
			//logger.info("From " + uplinkMsg.getIp() + ":" + uplinkMsg.getPort() + "(payload.length-header.length=" + (payload.length - header.getMESSAGE_HEADER_LENGTH()) + ")!=(transport.length=" + header.getTransportDataLength() + ")");
			throw new DecodeException(DecodeException.ERRORCODE_LENGTH_LESS_THEN_HEADER, "(payload.length-header.length=" + (payload.length - header.getMESSAGE_HEADER_LENGTH()) + ")!=(transport.length=" + header.getTransportDataLength() + ")");
		}

		//transport + service
		byte[] transportPlusServiceBytes = new byte[header.getTransportDataLength()]; 
		System.arraycopy(payload, header.getMESSAGE_HEADER_LENGTH(), transportPlusServiceBytes, 0, header.getTransportDataLength());

		//transport only
		byte[] transportMessageBytes = new byte[UplinkTransportMessage.TRANSPORT_PART_FIX_LENGTH];
		System.arraycopy(payload, header.getMESSAGE_HEADER_LENGTH(), transportMessageBytes, 0, UplinkTransportMessage.TRANSPORT_PART_FIX_LENGTH);
		try {
			decodedUplinkTransportMessage = messageCodeHandler.decodeUplinkRawMessage(header, transportMessageBytes);
			logger.debug("Decoded transport data, message id			:" + decodedUplinkTransportMessage.getMessageId());
			logger.debug("Decoded transport data, event   id			:" + decodedUplinkTransportMessage.getEventId());
			logger.debug("Decoded transport data, message gatewayId	:" + decodedUplinkTransportMessage.getGatewayId());
			logger.debug("Decoded transport data, service type		:" + decodedUplinkTransportMessage.getServiceType());
			logger.debug("Decoded transport data, message time		:" + decodedUplinkTransportMessage.getMessageCreationTime());			
		} catch (Exception err) {
			throw new DecodeException(DecodeException.ERRORCODE_SIGNATURE_LENGTH_INCORRECT, "(payload.length-header.length-transport.length=" + (payload.length - header.getMESSAGE_HEADER_LENGTH() - (int) header.getTransportDataLength()) + ")!=(signature.length=16)");
		}
		//System.arraycopy(payload, (payload.length - header.getSignatureLength()), signatureBytes, 0, (int) header.getSignatureLength());

		// check if the signature of the message equals the result of the signature of the messageBody, this means the messageBody has not been modified during the transportation
		byte[] crcMessageBody = new byte[(payload.length - header.getTRANSPORT_CRC_SIZE())];
		System.arraycopy(payload, 0, crcMessageBody, 0, (payload.length - header.getTRANSPORT_CRC_SIZE()));
		byte resultSignature = MD5Util.calculate_checksum(crcMessageBody);
		if(resultSignature != payload[payload.length - header.getTRANSPORT_CRC_SIZE()]) {
		//if (!HexConvert.toHexString(resultSignature).equals(HexConvert.toHexString(signatureBytes))) {
			logger.error("From " + uplinkMsg.getIp() + ":" + uplinkMsg.getPort() + "(gateway signature=" + resultSignature + ")!=(proxy signature=" + payload[payload.length - header.getTRANSPORT_CRC_SIZE()] + ")");
			throw new DecodeException(DecodeException.ERRORCODE_SIGNATURE_NOT_SAME, "(gateway signature=" + resultSignature + ")!=(proxy signature=" + payload[payload.length - header.getTRANSPORT_CRC_SIZE()] + ")");
		}

		//int serviceDataLength = payload.length - header.getMESSAGE_HEADER_LENGTH() - header.getTransportDataLength() - (int) header.getTRANSPORT_CRC_SIZE();
		int serviceDataLength = header.getTransportDataLength() - UplinkTransportMessage.TRANSPORT_PART_FIX_LENGTH;
		
		byte[] serviceData = new byte[serviceDataLength];
		if (serviceDataLength > 0) {
			System.arraycopy(payload, (header.getMESSAGE_HEADER_LENGTH() + UplinkTransportMessage.TRANSPORT_PART_FIX_LENGTH),serviceData, 0, serviceDataLength);
		}

		decodedUplinkTransportMessage.setHeader(header);
		decodedUplinkTransportMessage.setPackageSize(payload.length);
		decodedUplinkTransportMessage.setServiceData(serviceData);
		decodedUplinkTransportMessage.setServiceDataSize(serviceDataLength);
		
		return decodedUplinkTransportMessage;
	}

	private void sendAckMessage(UplinkTransportMessage decodedUplinkTransportMessage) {
		DownlinkTransportMessage downlinkMsg = new DownlinkTransportMessage();
		downlinkMsg.setHeader(decodedUplinkTransportMessage.getHeader());
		downlinkMsg.setGatewayId(decodedUplinkTransportMessage.getGatewayId());
		downlinkMsg.setNodeId(decodedUplinkTransportMessage.getNodeId());
		downlinkMsg.setMessageCreationTime(decodedUplinkTransportMessage.getMessageCreationTime());
		downlinkMsg.setMessageId(decodedUplinkTransportMessage.getMessageId());
		downlinkMsg.setServiceType(Constants.SERVICETYPE_ACK);
		downlinkMsg.setServiceVersion(decodedUplinkTransportMessage.getServiceVersion());
		downlinkMsg.setServiceDataEncoding(decodedUplinkTransportMessage.getServiceDataEncoding());
		downlinkMsg.setServiceDataProtocolVersion(decodedUplinkTransportMessage.getServiceDataProtocolVersion());
		downlinkMsg.setServiceDataEncryption(decodedUplinkTransportMessage.getServiceDataEncryption());
		downlinkMsg.setEventId(decodedUplinkTransportMessage.getEventId());
		downlinkMsg.setServiceData(null);
		transportDownlinkProcessor.process(downlinkMsg);
	}

	/**
	 * 处理网关认证请求：校验 gateway_id + 预共享密钥，签发/拒绝 token 并回认证响应。
	 * 响应 serviceData：result(1) + token(4，成功时)；token 字段成功时为新 token。
	 */
	private void handleGatewayAuthRequest(UplinkTransportMessage authRequest, Message rawMsg) {
		logger.info("Gateway auth request: gatewayId=" + authRequest.getGatewayId()
				+ ", ip=" + rawMsg.getIp() + ":" + rawMsg.getPort());
		GatewayAuthService.AuthResult result = gatewayAuthService.handleAuthRequest(
				authRequest.getGatewayId(), authRequest.getServiceData(), rawMsg.getIp(), rawMsg.getPort());

		DownlinkTransportMessage authResponse = new DownlinkTransportMessage();
		authResponse.setHeader(authRequest.getHeader());
		authResponse.setGatewayId(authRequest.getGatewayId());
		authResponse.setNodeId(authRequest.getNodeId());
		authResponse.setMessageCreationTime(new Date());
		authResponse.setMessageId(authRequest.getMessageId());
		authResponse.setServiceType(GatewayAuthConstants.SERVICE_TYPE_GATEWAY_AUTH_RESPONSE);
		authResponse.setServiceVersion(authRequest.getServiceVersion());
		authResponse.setServiceDataEncoding(Constants.ENCODINGTYPE_BYTE);
		authResponse.setServiceDataProtocolVersion(authRequest.getServiceDataProtocolVersion());
		authResponse.setServiceDataEncryption(authRequest.getServiceDataEncryption());
		authResponse.setEventId(authRequest.getEventId());

		if (result.success) {
			// 认证成功即落一条在线快照，这样 /GatewayInfos 能看到已认证但尚未发业务报文的网关
			try {
				logGatewayConnectStatus(authRequest.getGatewayId(), rawMsg.getIp(), rawMsg.getPort(), authRequest.getHeader());
			} catch (Exception e) {
				logger.error("Failed to record online gateway status after auth: gatewayId={}, error={}",
						authRequest.getGatewayId(), e.getMessage(), e);
			}
			authResponse.setToken(result.token);
			byte[] serviceData = new byte[1 + CommonTransportMessage.TOKEN_LENGTH];
			serviceData[0] = (byte) GatewayAuthConstants.AUTH_RESULT_SUCCESS;
			System.arraycopy(result.token, 0, serviceData, 1, CommonTransportMessage.TOKEN_LENGTH);
			authResponse.setServiceData(serviceData);
		} else {
			authResponse.setServiceData(new byte[] { (byte) result.code });
		}

		try {
			transportDownlinkProcessor.process(authResponse);
			logger.info("Gateway auth response sent: gatewayId=" + authRequest.getGatewayId()
					+ ", result=" + (result.success ? "SUCCESS" : "code=" + result.code));
		} catch (Exception e) {
			logger.error("Failed to send auth response to gateway: gatewayId=" + authRequest.getGatewayId()
					+ ", error=" + e.getMessage());
		}
	}

	/**
	 * 发送错误 ACK（NAK）：serviceType=0，serviceData 为 1 字节错误码。
	 */
	private void sendNakMessage(UplinkTransportMessage decodedUplinkTransportMessage, int nakCode) {
		DownlinkTransportMessage nakMsg = new DownlinkTransportMessage();
		nakMsg.setHeader(decodedUplinkTransportMessage.getHeader());
		nakMsg.setGatewayId(decodedUplinkTransportMessage.getGatewayId());
		nakMsg.setNodeId(decodedUplinkTransportMessage.getNodeId());
		nakMsg.setMessageCreationTime(new Date());
		nakMsg.setMessageId(decodedUplinkTransportMessage.getMessageId());
		nakMsg.setServiceType(Constants.SERVICETYPE_ACK);
		nakMsg.setServiceVersion(decodedUplinkTransportMessage.getServiceVersion());
		nakMsg.setServiceDataEncoding(decodedUplinkTransportMessage.getServiceDataEncoding());
		nakMsg.setServiceDataProtocolVersion(decodedUplinkTransportMessage.getServiceDataProtocolVersion());
		nakMsg.setServiceDataEncryption(decodedUplinkTransportMessage.getServiceDataEncryption());
		nakMsg.setEventId(decodedUplinkTransportMessage.getEventId());
		nakMsg.setServiceData(new byte[] { (byte) nakCode });
		transportDownlinkProcessor.process(nakMsg);
	}

	private void dealAckMessage(UplinkTransportMessage decodedUplinkTransportMessage) {
		int deletedCount = downlinkMessageService.deleteDownlinkMessageByMessageId(decodedUplinkTransportMessage.getGatewayId(), decodedUplinkTransportMessage.getMessageId());
//		DownlinkMessage status = downlinkMessageService.getDownlinkMessageByMessageId(decodedUplinkTransportMessage.getGatewayIdentifier(), decodedUplinkTransportMessage.getMessageId());
//		if (status != null) {
//			int deletedCount = downlinkMessageService.deleteDownlinkMessageByMessageId(decodedUplinkTransportMessage.getGatewayIdentifier(), decodedUplinkTransportMessage.getMessageId());
//		} else {
		if (deletedCount == 0) {
			logger.info("Can't find the corresponding messageid in platform, message id = "  + decodedUplinkTransportMessage.getMessageId());
			logger.info("vin = "  + decodedUplinkTransportMessage.getGatewayId());
			//logger.info("eventId = "  + decodedUplinkTransportMessage.getEventId());
		}
	}

	private void resendGatewayDownlinkMessages(String  gatewayId) {
		GatewayInfo gatewayInfo = gatewayInfoService.queryGatewayInfo(gatewayId);
		if(gatewayInfo != null) {
			//1. query all the downlink messages for this gateway
			List<DownlinkMessage> cachedDownlinkMessageList = downlinkMessageService.findGatewayDownlinkMessagesExceptStatus(gatewayInfo.getGatewayId(), Status.FAILED);
					
			//2. resend the downlink message
			int size = cachedDownlinkMessageList == null ? 0 : cachedDownlinkMessageList.size();
			logger.info("Cached downlink message size = " + size + " for gateway: " +  gatewayInfo.getGatewayId());
			for(int i = 0; i < size; i ++) {
				cachedDownlinkMessageList.get(i).setIp(gatewayInfo.getIp());
				cachedDownlinkMessageList.get(i).setPort(gatewayInfo.getPort());
				logger.info("Send downlink message index : " + (i + 1));
				resendDownlinkProcessor.resend(cachedDownlinkMessageList.get(i));
				try {
					Thread.sleep(500);
				}catch(Exception err) {}
			}
		}
	}
}