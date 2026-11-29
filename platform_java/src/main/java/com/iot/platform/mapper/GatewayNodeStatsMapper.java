package com.iot.platform.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** 网关节点维度聚合统计：一次 SQL 统计多个节点的传感器/控制设备数量，替代 N+1 循环查询。 */
public interface GatewayNodeStatsMapper {

    @Select("<script>SELECT node_code AS nodeCode, COUNT(*) AS cnt FROM iot_sensor " +
            "WHERE is_deleted = 0 AND node_code IN " +
            "<foreach collection='codes' item='c' open='(' separator=',' close=')'>#{c}</foreach> " +
            "GROUP BY node_code</script>")
    List<Map<String, Object>> countSensorsByNodeCodes(@Param("codes") List<String> codes);

    @Select("<script>SELECT node_code AS nodeCode, COUNT(*) AS cnt FROM iot_device_ctrl " +
            "WHERE is_deleted = 0 AND node_code IN " +
            "<foreach collection='codes' item='c' open='(' separator=',' close=')'>#{c}</foreach> " +
            "GROUP BY node_code</script>")
    List<Map<String, Object>> countDevicesByNodeCodes(@Param("codes") List<String> codes);
}
