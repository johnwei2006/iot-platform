package com.proxy.persistence.h2.model;

import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "GatewayInfo")
public class GatewayInfo {
	@Id
	@GeneratedValue(strategy = GenerationType.AUTO)
	@Column(name="id")
	private Integer id;	
	
	@Column(name = "gatewayId")
	private String gatewayId;
	
	@Column(name = "ip")
	private String ip;
	
	@Column(name = "port")
	private int port;
	
	@Column(name = "lastConnectedTime")
	private Date lastConnectedTime;
	
	@Column(name = "status")
	private int status;
	
	@Column(name = "transportProtocol")
	private short transportProtocol;

	@Column(name = "transportProtocolVersion")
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

	public Integer getId() {
		return id;
	}

	public void setId(Integer id) {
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
