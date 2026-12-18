package com.iot.platform.repository.device;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.iot.platform.model.DeviceCtrl;

import java.util.List;
import java.util.Optional;

/** 控制设备数据访问接口。 */
public interface DeviceCtrlRepository {

    Optional<DeviceCtrl> findByDeviceCode(String deviceCode);

    List<DeviceCtrl> findByNodeCode(String nodeCode);

    List<DeviceCtrl> findAll();

    List<DeviceCtrl> findAll(Wrapper<DeviceCtrl> wrapper);

    /**
     * 按机构编码前缀查询（含下级机构，机构码 6-2-2 层级）。
     *
     * @param orgCode 机构码前缀；为空（null/空串）时返回空列表，避免 LIKE ''%' 退化为全量
     */
    List<DeviceCtrl> findByOrgCodePrefix(String orgCode);

    boolean existsByCode(String code, String excludeId);

    String maxCodeByPrefix(String prefix);

    Optional<DeviceCtrl> findById(String id);

    DeviceCtrl save(DeviceCtrl device);

    /** 控制设备在线状态跟随节点：节点上报可达时把其下离线设备批量置在线。 */
    int markOnlineByNodeCode(String nodeCode);

    /** 控制设备在线状态跟随节点：节点离线时把其下在线设备批量置离线。 */
    int markOfflineByNodeCodes(java.util.Collection<String> nodeCodes);

    void deleteById(String id);
}
