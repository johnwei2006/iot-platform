package com.proxy.persistence.model;

import java.util.Date;

public class GatewayInfo {

	public static final int STATUS_OFFLINE = 0;
	public static final int STATUS_ONLINE = 1;

	private String gatewayId;

	private String ip;

	private int port;

	private Date lastConnectedTime;

	private int status;

	private short transportProtocol;

	private short transportProtocolVersion;

	public String getGatewayId() {
		return gatewayId;
	}

	public void setGatewayId(String gatewayId) {
		this.gatewayId = gatewayId;
	}

	public String getIp() {
		return ip;
	}

	public void setIp(String ip) {
		this.ip = ip;
	}

	public int getPort() {
		return port;
	}

	public void setPort(int port) {
		this.port = port;
	}

	public Date getLastConnectedTime() {
		return lastConnectedTime;
	}

	public void setLastConnectedTime(Date lastConnectedTime) {
		this.lastConnectedTime = lastConnectedTime;
	}

	public int getStatus() {
		return status;
	}

	public void setStatus(int status) {
		this.status = status;
	}

	public short getTransportProtocol() {
		return transportProtocol;
	}

	public void setTransportProtocol(short transportProtocol) {
		this.transportProtocol = transportProtocol;
	}

	public short getTransportProtocolVersion() {
		return transportProtocolVersion;
	}

	public void setTransportProtocolVersion(short transportProtocolVersion) {
		this.transportProtocolVersion = transportProtocolVersion;
	}
	
	public com.proxy.persistence.model.GatewayInfo toGatewayInfo(){
		com.proxy.persistence.model.GatewayInfo info = new com.proxy.persistence.model.GatewayInfo();
		info.setIp(ip);
		info.setLastConnectedTime(lastConnectedTime);
		info.setPort(port);
		info.setStatus(status);
		info.setTransportProtocol(transportProtocol);
		info.setTransportProtocolVersion(transportProtocolVersion);
		info.setGatewayId(gatewayId);
		return info;
	}
	
	public GatewayInfo fromGatewayInfo(com.proxy.persistence.model.GatewayInfo info) {
		this.setIp(info.getIp());
		this.setLastConnectedTime(info.getLastConnectedTime());
		this.setPort(info.getPort());
		this.setStatus(info.getStatus());
		this.setTransportProtocol(info.getTransportProtocol());
		this.setTransportProtocolVersion(info.getTransportProtocolVersion());
		this.setGatewayId(info.getGatewayId());
		return this;
	}
}
