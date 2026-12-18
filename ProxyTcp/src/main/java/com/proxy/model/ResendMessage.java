package com.proxy.model;

public class ResendMessage {
	private String gatewayId;
	private String messageByteHex;

	public String getGatewayId() {
		return gatewayId;
	}

	public void setGatewayId(String gatewayId) {
		this.gatewayId = gatewayId;
	}
	public String getMessageByteHex() {
		return messageByteHex;
	}

	public void setMessageByteHex(String messageByteHex) {
		this.messageByteHex = messageByteHex;
	}

}
