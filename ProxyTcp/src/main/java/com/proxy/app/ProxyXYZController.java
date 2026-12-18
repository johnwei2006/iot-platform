package com.proxy.app;

import java.util.List;

import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import com.proxy.persistence.DownlinkMessageService;
import com.proxy.persistence.UplinkMessageService;
import com.proxy.persistence.GatewayInfoService;

@Controller
public class ProxyXYZController {

	@Autowired
	GatewayInfoService gatewayInfoService;
	
	@Autowired
	DownlinkMessageService downlinkMessageService;
	
	@Autowired
	UplinkMessageService uplinkMessageService;

	@RequestMapping("/DownlinkMessages/delete/{gatewayId}/{messageId}")
	@ResponseBody
	@Produces({MediaType.APPLICATION_JSON})
	public int deleteDownlinkMessage(@PathVariable String gatewayId, @PathVariable long messageId) {
		return downlinkMessageService.deleteDownlinkMessageByMessageId(gatewayId, messageId);
	}

	@RequestMapping("/UplinkMessages/delete/{gatewayId}/{messageId}")
	@ResponseBody
	@Produces({MediaType.APPLICATION_JSON})
	public int deleteUplinkMessages(@PathVariable String gatewayId, @PathVariable long messageId) {
		return uplinkMessageService.deleteUplinkMessageStatus(gatewayId, messageId);
	}

	@RequestMapping("/UplinkMessages/delete/{gatewayId}")
	@ResponseBody
	@Produces({MediaType.APPLICATION_JSON})
	public int deleteUplinkMessagesByGateway(@PathVariable String gatewayId) {
		return uplinkMessageService.deleteUplinkMessageStatusByGateway(gatewayId);
	}

	@RequestMapping("/GatewayInfos/delete/{gatewayId}")
	@ResponseBody
	@Produces({MediaType.APPLICATION_JSON})
	public int deleteGatewayInfo(@PathVariable String gatewayId) {
		return gatewayInfoService.deleteGatewayInfo(gatewayId);
	}
}
