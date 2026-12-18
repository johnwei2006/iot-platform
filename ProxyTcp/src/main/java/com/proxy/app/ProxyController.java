package com.proxy.app;

import java.util.Date;
import java.util.List;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import com.proxy.model.DownlinkTransportMessage;
import com.proxy.model.ResendMessage;
import com.proxy.model.ServiceRequest;
import com.proxy.model.ServiceResponse;
import com.proxy.persistence.DownlinkMessageService;
import com.proxy.persistence.UplinkMessageService;
import com.proxy.persistence.GatewayInfoService;
import com.proxy.persistence.model.DownlinkMessage;
import com.proxy.persistence.model.UplinkMessage;
import com.proxy.persistence.model.GatewayInfo;
import com.proxy.netty.ChannelRegistry;
import com.proxy.transport.ResendDownlinkProcessor;
import com.proxy.transport.TransportDownlinkProcessor;
import com.proxy.utils.ShowFlakeIdGanerator;

@Controller
public class ProxyController {

	private final Logger logger = LoggerFactory.getLogger(this.getClass());

	@Autowired
	TransportDownlinkProcessor transportDownlinkProcessor;
	
	@Autowired
	GatewayInfoService gatewayInfoService;
	
	@Autowired
	DownlinkMessageService downlinkMessageService;
	
	@Autowired
	UplinkMessageService uplinkMessageService;

	@Autowired
	ResendDownlinkProcessor resendDownlinkProcessor;

	@Autowired
	private ChannelRegistry channelRegistry;

	@RequestMapping("/ping/{pong}")
	@ResponseBody
	public String hello(@PathVariable String pong) {
		return pong;
	}
	
	@RequestMapping("/downlink")
	@ResponseBody
	@Produces({MediaType.APPLICATION_JSON})
	@Consumes({MediaType.APPLICATION_JSON})
	public ServiceResponse downlink(@RequestBody ServiceRequest message) {
		if (message.getEventId() <= 0) {
			logger.error("Invalid downlink eventId=" + message.getEventId()
					+ " for gateway " + message.getGatewayId() + ", must be in [1, "
					+ Integer.MAX_VALUE + "]");
			ServiceResponse errorResponse = new ServiceResponse();
			errorResponse.setStatus(Constants.STATUS_ERROR);
			errorResponse.setErrorCode(Constants.SEND_FAILURE_ERROR_CODE_OTHER);
			errorResponse.setMessage("Invalid eventId: must be between 1 and " + Integer.MAX_VALUE);
			errorResponse.setGatewayId(message.getGatewayId());
			errorResponse.setEventId(message.getEventId());
			return errorResponse;
		}
		long before = System.currentTimeMillis();
		logger.info("Proxy Controller start to process downlink message eventId=" + message.getEventId() + " for " + message.getGatewayId());
		
		DownlinkTransportMessage transportMessage = new DownlinkTransportMessage();
		transportMessage.setEventId(message.getEventId());

		ShowFlakeIdGanerator snowFlake = new ShowFlakeIdGanerator(2, 3);
		transportMessage.setMessageId(snowFlake.nextMessageId());
		transportMessage.setMessageCreationTime(new Date());
		transportMessage.setServiceData(message.getServiceData());
		transportMessage.setServiceDataEncoding(message.getServiceDataEncoding());
		transportMessage.setServiceDataProtocolVersion(message.getServiceDataProtocolVersion());
		transportMessage.setServiceDataEncryption(message.getServiceEncryption());
		transportMessage.setServiceType(message.getServiceType());
		transportMessage.setServiceVersion(message.getServiceVersion());
		transportMessage.setGatewayId(message.getGatewayId());
		transportMessage.setNodeId(message.getNodeId());
		
		ServiceResponse response = transportDownlinkProcessor.process(transportMessage);
		long after = System.currentTimeMillis();
		logger.info("Spend " + (after - before) + " millisecond to process the downlink message from " + message.getGatewayId() + " for service type " + message.getServiceType() + " with event id " + message.getEventId());;
		return response;
		
	}
	
	@RequestMapping("/resendDownlink")
	@ResponseBody
	@Consumes({MediaType.APPLICATION_JSON})
	@Produces({MediaType.APPLICATION_JSON})
	public ServiceResponse resendDownlink(@RequestBody ResendMessage message) {
		ServiceResponse serviceResponse = new ServiceResponse();
		GatewayInfo gatewayStatus = gatewayInfoService.queryGatewayInfo(message.getGatewayId());
		if (gatewayStatus == null) {
			logger.error("No terminal information found for gateway:" + message.getGatewayId());
			serviceResponse.setStatus(Constants.STATUS_ERROR);
			serviceResponse.setMessage("No terminal information found for " + message.getGatewayId() + ", please check!");
			return serviceResponse;
		}
		if (!channelRegistry.getOnlineGatewayIds().contains(message.getGatewayId())) {
			logger.warn("gateway " + message.getGatewayId() + " is not online, skip manual resend");
			serviceResponse.setStatus(Constants.STATUS_ERROR);
			serviceResponse.setMessage("gateway " + message.getGatewayId() + " is not online, cannot resend now");
			return serviceResponse;
		}

		DownlinkMessage downlinkSendStatus = new DownlinkMessage();
		downlinkSendStatus.setIp(gatewayStatus.getIp());
		downlinkSendStatus.setPort(gatewayStatus.getPort());
		downlinkSendStatus.setMessageBytes(message.getMessageByteHex().getBytes());
		downlinkSendStatus.setMessageTime(new Date());
		
		resendDownlinkProcessor.resend(downlinkSendStatus);
		serviceResponse.setStatus(Constants.STATUS_SUCCESS);
		
		return serviceResponse;
	}

	@RequestMapping("/DownlinkMessages")
	@ResponseBody
	@Produces({MediaType.APPLICATION_JSON})
	public List<DownlinkMessage> queryAllNotAckRecords() {
		return downlinkMessageService.queryAllNotAckRecords();
	}

	@RequestMapping("/UplinkMessages")
	@ResponseBody
	@Produces({MediaType.APPLICATION_JSON})
	public List<UplinkMessage> queryAllUplinkMessages() {
		return uplinkMessageService.queryAllUplinkMessages();
	}

	@RequestMapping("/GatewayInfos")
	@ResponseBody
	@Produces({MediaType.APPLICATION_JSON})
	public List<GatewayInfo> queryAllGatewayInfo() {
		List<GatewayInfo> gateways = gatewayInfoService.getAllGatewayInfo();
		if (gateways != null) {
			// GatewayInfo 表只是最近一次上行快照；真实在线状态以当前 TCP Channel 为准
			for (GatewayInfo info : gateways) {
				info.setStatus(channelRegistry.isGatewayOnline(info.getGatewayId())
						? GatewayInfo.STATUS_ONLINE : GatewayInfo.STATUS_OFFLINE);
			}
		}
		return gateways;
	}

	@RequestMapping("/GatewayInfos/{gatewayId}")
	@ResponseBody
	@Produces({MediaType.APPLICATION_JSON})
	public GatewayInfo queryGatewayInfo(@PathVariable("gatewayId") String gatewayId) {
		GatewayInfo info = gatewayInfoService.queryGatewayInfo(gatewayId);
		if (info != null) {
			info.setStatus(channelRegistry.isGatewayOnline(gatewayId)
					? GatewayInfo.STATUS_ONLINE : GatewayInfo.STATUS_OFFLINE);
		}
		return info;
	}
}
