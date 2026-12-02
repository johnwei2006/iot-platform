package com.iot.platform.service.protocol;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 下行协议 service 注册表：controller 按 serviceType 查找对应协议 service。 */
@Component
public class ProtocolDownlinkServiceRegistry {

    private final Map<Integer, DownlinkProtocolService> services = new HashMap<Integer, DownlinkProtocolService>();

    @Autowired
    public ProtocolDownlinkServiceRegistry(ObjectProvider<DownlinkProtocolService> provider) {
        this(provider == null ? Collections.<DownlinkProtocolService>emptyList()
                : provider.orderedStream().collect(Collectors.<DownlinkProtocolService>toList()));
    }

    public ProtocolDownlinkServiceRegistry(List<DownlinkProtocolService> services) {
        if (services == null) {
            return;
        }
        for (DownlinkProtocolService service : new ArrayList<DownlinkProtocolService>(services)) {
            if (service == null || service.serviceType() == null) {
                continue;
            }
            int code = service.serviceType().getCode();
            DownlinkProtocolService previous = this.services.put(code, service);
            if (previous != null) {
                throw new IllegalStateException("duplicate downlink protocol service for " + code);
            }
        }
    }

    public DownlinkProtocolService find(int serviceType) {
        return services.get(serviceType);
    }

    public Collection<DownlinkProtocolService> all() {
        return Collections.unmodifiableCollection(services.values());
    }
}
