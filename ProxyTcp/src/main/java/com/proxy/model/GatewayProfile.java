package com.proxy.model;

public class GatewayProfile {
	  private String manufacturer; // Clear
	  private String gatewayNo; // Clear
	  private String hardwareVersion; // Clear
	  private String softwareVersion; // Clear
	  private String softwareVersion2; // Clear
	  private CodecVersion dispatcherProtocolVersion; // Not present in GatewayData
	  private CodecVersion serviceProtocolVersion; // GatewayData has CodecVersion
	  private String encoding; // GatewayData has CodecVersion
	  private Integer encryptionAlgorithm; // GatewayData has serviceDataCryptoAlgorithmId and
	  // TransportDataCryptoAlgorithmId, not clear which one
	  private String
	      encryptionKey; // GatewayData has TransportDataCryptoKey and ServiceDataCryptoKey, they both
	  // use integer isntead of string

}
