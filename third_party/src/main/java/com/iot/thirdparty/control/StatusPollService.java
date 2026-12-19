package com.iot.thirdparty.control;

import com.iot.thirdparty.config.ThirdPartyProperties;
import com.iot.thirdparty.convert.PayloadConverter;
import com.iot.thirdparty.mapper.ThirdEndpointMapper;
import com.iot.thirdparty.model.ThirdControlMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.rest.VendorRestClient;
import com.iot.thirdparty.spi.DeviceSnapshot;
import com.iot.thirdparty.spi.VendorPullAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/** POLL_STATUS 反馈对账：按设备状态接口核对控制结果，超时由平台状态机统一判 TIMEOUT。 */
@Component
public class StatusPollService {

    private static final Logger log = LoggerFactory.getLogger(StatusPollService.class);
    private static final String DEFAULT_STATUS_METRIC = "valveSwitchState";

    private final FeedbackCorrelationStore store;
    private final ThirdEndpointMapper endpointMapper;
    private final List<VendorPullAdapter> adapters;
    private final VendorRestClient client;
    private final ControlFeedbackPublisher feedbackPublisher;
    private final ThirdPartyProperties properties;

    public StatusPollService(FeedbackCorrelationStore store, ThirdEndpointMapper endpointMapper,
                             List<VendorPullAdapter> adapters, VendorRestClient client,
                             ControlFeedbackPublisher feedbackPublisher, ThirdPartyProperties properties) {
        this.store = store;
        this.endpointMapper = endpointMapper;
        this.adapters = adapters;
        this.client = client;
        this.feedbackPublisher = feedbackPublisher;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "#{@thirdPartyProperties.controlPollIntervalSeconds * 1000}",
            initialDelay = 10000)
    public void reconcile() {
        for (FeedbackCorrelationStore.Pending expired : store.expired()) {
            if (ThirdControlMapping.MODE_POLL.equals(expired.getMode())) {
                feedbackPublisher.publish(expired, false, "vendor status poll timeout");
            }
            log.warn("third control feedback expired: vendor={} eventId={} mode={}",
                    expired.getVendorCode(), expired.getEventId(), expired.getMode());
        }
        long intervalMs = Math.max(1, properties.getControlPollIntervalSeconds()) * 1000L;
        for (FeedbackCorrelationStore.Pending pending : store.duePolls(intervalMs)) {
            store.markPolled(pending);
            try {
                ThirdEndpoint endpoint = endpointMapper.selectById(pending.getEndpointId());
                VendorPullAdapter adapter = adapters.stream()
                        .filter(a -> a.vendorCode().equalsIgnoreCase(pending.getVendorCode()))
                        .findFirst().orElse(null);
                if (endpoint == null || adapter == null) {
                    continue;
                }
                DeviceSnapshot snapshot = adapter.pull(endpoint, client).stream()
                        .filter(d -> pending.getExternalDeviceId() != null
                                && pending.getExternalDeviceId().equals(d.getExternalDeviceId()))
                        .findFirst().orElse(null);
                if (snapshot == null) {
                    continue;
                }
                String metric = pending.getStatusMetric() == null ? DEFAULT_STATUS_METRIC : pending.getStatusMetric();
                Double actual = PayloadConverter.toNumber(snapshot.getMetrics().get(metric));
                if (actual != null && matches(actual, pending.getDesiredValue())) {
                    feedbackPublisher.publish(pending, true, "vendor status matched: " + metric);
                    store.complete(pending);
                }
            } catch (RuntimeException e) {
                log.warn("poll vendor status failed: vendor={} eventId={} reason={}",
                        pending.getVendorCode(), pending.getEventId(), e.getMessage());
            }
        }
    }

    static boolean matches(double actual, Integer desired) {
        if (desired == null) {
            return false;
        }
        return Math.abs(actual - desired) < 0.01;
    }
}
