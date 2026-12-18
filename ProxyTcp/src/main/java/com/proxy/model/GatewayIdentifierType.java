package com.proxy.model;

public class GatewayIdentifierType {
	  public final static GatewayIdentifierType VIN = new GatewayIdentifierType(0, "VIN");
	  public final static GatewayIdentifierType DRIVE_ID = new GatewayIdentifierType(1, "DRIVE_ID");
	  public final static GatewayIdentifierType EQUIPMENT_ID = new GatewayIdentifierType(2, "EQUIPMENT_ID");
	  public final static GatewayIdentifierType EQUIPMENT_SERIAL = new GatewayIdentifierType(3, "EQUIPMENT_SERIAL");
	  public final static GatewayIdentifierType EXTERNAL_GATEWAY_ID = new GatewayIdentifierType(4, "EXTERNAL_GATEWAY_ID");

	  private final int type;
	  private final String text;

	  private GatewayIdentifierType(final int type, final String text) {
	    this.type = type;
	    this.text = text;
	  }

	  public int getType() {
	    return type;
	  }

	  public static GatewayIdentifierType getFromType(final int type) {
	    GatewayIdentifierType gatewayIdentifierType = null;
	    if (VIN.getType() == type) {
	      gatewayIdentifierType = VIN;
	    } else if (DRIVE_ID.getType() == type) {
	      gatewayIdentifierType = DRIVE_ID;
	    } else if (EQUIPMENT_ID.getType() == type) {
	      gatewayIdentifierType = EQUIPMENT_ID;
	    } else if (EQUIPMENT_SERIAL.getType() == type) {
	      gatewayIdentifierType = EQUIPMENT_SERIAL;
	    } else if (EXTERNAL_GATEWAY_ID.getType() == type) {
	      gatewayIdentifierType = EXTERNAL_GATEWAY_ID;
	    } else {
	      throw new IllegalArgumentException("Unknown gateway identifier type: " + type);
	    }
	    return gatewayIdentifierType;
	  }

	  public int hashCode() {
	    final int prime = 31;
	    int result = 1;
	    result = prime * result + type;
	    return result;
	  }

	  public boolean equals(final Object obj) {
	    if (this == obj)
	      return true;
	    if (obj == null)
	      return false;
	    if (getClass() != obj.getClass())
	      return false;
	    final GatewayIdentifierType other = (GatewayIdentifierType) obj;
	    if (type != other.type)
	      return false;
	    return true;
	  }

	  public String toString() {
	    return text;
	  }

}
