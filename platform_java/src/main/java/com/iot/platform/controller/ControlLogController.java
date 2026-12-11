package com.iot.platform.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.common.ApiResponse;
import com.iot.platform.model.ControlLog;
import com.iot.platform.repository.ControlLogRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 控制记录列表与详情（来源、设备反馈、执行结果）。 */
@RestController
@RequestMapping("/api/control/logs")
public class ControlLogController {

    @Autowired
    private ControlLogRepository logRepository;

    @GetMapping
    public ApiResponse<?> list(@RequestParam(required = false) String deviceId,
                               @RequestParam(required = false) String ruleId,
                               @RequestParam(required = false) String result,
                               @RequestParam(required = false) String source) {
        var wrapper = Wrappers.<ControlLog>lambdaQuery();
        if (deviceId != null && !deviceId.isEmpty()) wrapper.eq(ControlLog::getDeviceId, deviceId);
        if (ruleId != null && !ruleId.isEmpty()) wrapper.eq(ControlLog::getRuleId, ruleId);
        if (result != null && !result.isEmpty()) wrapper.eq(ControlLog::getResult, result);
        if (source != null && !source.isEmpty()) wrapper.eq(ControlLog::getSource, source);
        wrapper.orderByDesc(ControlLog::getCreatedAt);
        return ApiResponse.success(logRepository.findAll(wrapper));
    }

    @GetMapping("/{id}")
    public ApiResponse<?> get(@PathVariable String id) {
        return logRepository.findById(id)
                .map(l -> ApiResponse.success((Object) l))
                .orElseGet(() -> ApiResponse.fail(404, "记录不存在"));
    }
}
