package com.iot.thirdparty.control;

import com.iot.thirdparty.mq.ThirdUplinkMessage;
import com.iot.thirdparty.mq.ThirdUplinkPublisher;
import org.springframework.stereotype.Component;

/** 把厂商控制结果合成为 0x1A 语义的 third.uplink FEEDBACK。 */
@Component
public class ControlFeedbackPublisher {

    private final ThirdUplinkPublisher publisher;

    public ControlFeedbackPublisher(ThirdUplinkPublisher publisher) {
        this.publisher = publisher;
    }

    public void publish(FeedbackCorrelationStore.Pending pending, boolean success, String message) {
        publish(pending, success, message, pending == null ? null : pending.getValue());
    }

    public void publish(FeedbackCorrelationStore.Pending pending, boolean success,
                        String message, Integer value) {
        if (pending == null) {
            return;
        }
        ThirdUplinkMessage uplink = new ThirdUplinkMessage();
        uplink.setGatewayCode(pending.getGatewayCode());
        uplink.setVendorCode(pending.getVendorCode());
        uplink.setExternalDeviceId(pending.getExternalDeviceId());
        uplink.setEventType(ThirdUplinkMessage.EVENT_FEEDBACK);
        uplink.setTs(System.currentTimeMillis());
        uplink.setNodeCode(pending.getNodeCode());

        ThirdUplinkMessage.Feedback feedback = new ThirdUplinkMessage.Feedback();
        feedback.setEventId(pending.getEventId());
        feedback.setDeviceCode(pending.getDeviceCode());
        feedback.setNodeCode(pending.getNodeCode());
        feedback.setChannel(pending.getChannel() == null ? 1 : pending.getChannel());
        feedback.setChannelResult(success ? 1 : 0);
        feedback.setStatus(success ? 1 : 0);
        feedback.setValue(value);
        feedback.setMessage(message);
        uplink.setFeedback(feedback);

        publisher.publish(uplink);
    }
}
