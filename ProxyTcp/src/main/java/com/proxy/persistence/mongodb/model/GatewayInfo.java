package com.proxy.persistence.mongodb.model;

import java.util.Date;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "gatewayInfo")
public class GatewayInfo {
	@Id
	private ObjectId id;	

	private String gatewayId;

	private String ip;

	private int port;

	private Date lastConnectedTime;

	private int status;

	private short transportProtocol;

	private short transportProtocolVersion;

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

	public String getGatewayId() {
		return gatewayId;
	}

	public void setGatewayId(String gatewayId) {
		this.gatewayId = gatewayId;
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

	public ObjectId getId() {
		return id;
	}

	public void setId(ObjectId id) {
		this.id = id;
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
	
	public static GatewayInfo fromGatewayInfo(com.proxy.persistence.model.GatewayInfo info) {
		GatewayInfo gateway = new GatewayInfo();
		gateway.setIp(info.getIp());
		gateway.setLastConnectedTime(info.getLastConnectedTime());
		gateway.setPort(info.getPort());
		gateway.setStatus(info.getStatus());
		gateway.setTransportProtocol(info.getTransportProtocol());
		gateway.setTransportProtocolVersion(info.getTransportProtocolVersion());
		gateway.setGatewayId(info.getGatewayId());
		return gateway;
	}
}
