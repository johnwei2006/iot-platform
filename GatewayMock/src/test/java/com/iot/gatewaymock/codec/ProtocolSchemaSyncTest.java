package com.iot.gatewaymock.codec;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/** 自带 schema 必须与 platform_java 的生产 schema 字节级一致（平台文件不存在时跳过，保证工程独立可测）。 */
public class ProtocolSchemaSyncTest {

    @Test
    public void localSchemaMatchesPlatformSchema() throws Exception {
        byte[] local;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("protocol-schemas.json")) {
            assertTrue(in != null, "GatewayMock classpath must contain protocol-schemas.json");
            local = in.readAllBytes();
        }

        Path platformSchema = Paths.get("../platform_java/src/main/resources/protocol-schemas.json");
        Assumptions.assumeTrue(Files.exists(platformSchema), "platform_java schema not available in this build context");
        assertArrayEquals(Files.readAllBytes(platformSchema.toAbsolutePath()), local,
                "GatewayMock schema must match platform_java protocol-schemas.json byte for byte");
    }
}
