package com.iot.platform.repository.gateway;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.GatewayMapper;
import com.iot.platform.model.Gateway;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class GatewayRepositoryImpl implements GatewayRepository {

    private final GatewayMapper mapper;

    public GatewayRepositoryImpl(GatewayMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<Gateway> findByDeviceId(String deviceId) {
        return Optional.ofNullable(mapper.selectOne(
                Wrappers.<Gateway>lambdaQuery().eq(Gateway::getDeviceId, deviceId)));
    }

    @Override
    public List<Gateway> findByStatus(String status) {
        return mapper.selectList(Wrappers.<Gateway>lambdaQuery().eq(Gateway::getStatus, status));
    }

    @Override
    public List<Gateway> findAll() {
        return mapper.selectList(Wrappers.emptyWrapper());
    }

    @Override
    public List<Gateway> findAll(Wrapper<Gateway> wrapper) {
        return mapper.selectList(wrapper);
    }

    @Override
    public List<Gateway> findByOrgCodePrefix(String orgCode) {
        if (orgCode == null || orgCode.trim().isEmpty()) {
            return List.of();
        }
        return mapper.selectList(Wrappers.<Gateway>lambdaQuery()
                .likeRight(Gateway::getOrgCode, orgCode.trim()));
    }

    @Override
    public boolean existsByCode(String code, String excludeId) {
        boolean excluded = excludeId != null && !excludeId.isBlank();
        return mapper.selectCount(Wrappers.<Gateway>lambdaQuery()
                .eq(Gateway::getDeviceId, code)
                .ne(excluded, Gateway::getId, excludeId)) > 0;
    }

    @Override
    public String maxCodeByPrefix(String prefix) {
        List<Gateway> rows = mapper.selectList(Wrappers.<Gateway>lambdaQuery()
                .likeRight(Gateway::getDeviceId, prefix)
                .orderByDesc(Gateway::getDeviceId)
                .last("LIMIT 1"));
        return rows.isEmpty() ? null : rows.get(0).getDeviceId();
    }

    @Override
    public Optional<Gateway> findById(String id) {
        return Optional.ofNullable(mapper.selectById(id));
    }

    @Override
    public Gateway save(Gateway device) {
        if (device.getId() == null || device.getId().isEmpty()) {
            device.setId(UUID.randomUUID().toString());
        }
        if (mapper.selectById(device.getId()) == null) {
            mapper.insert(device);
        } else {
            mapper.updateById(device);
        }
        return device;
    }

    @Override
    public int bindOrg(String gatewayCode, String orgCode, String ownerUserId) {
        com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Gateway> wrapper =
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<>();
        wrapper.set("org_code", orgCode)
                .set("owner_user_id", ownerUserId)
                .set("updated_at", new Date())
                .eq("gateway_code", gatewayCode)
                .and(w -> w.isNull("org_code").or().eq("org_code", ""));
        return mapper.update(null, wrapper);
    }

    @Override
    public int markOfflineStale(Date cutoff) {
        return mapper.update(null, Wrappers.<Gateway>lambdaUpdate()
                .set(Gateway::getStatus, "OFFLINE")
                .set(Gateway::getUpdatedAt, new Date())
                .eq(Gateway::getStatus, "ONLINE")
                .lt(Gateway::getLastSeen, cutoff));
    }

    @Override
    public void deleteById(String id) {
        mapper.deleteById(id);
    }
}
