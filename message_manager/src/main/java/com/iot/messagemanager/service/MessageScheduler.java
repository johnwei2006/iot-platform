package com.iot.messagemanager.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.function.IntSupplier;

/** 定时推送扫描器：恢复卡死投递、认领到期消息与到期重试。 */
@Component
public class MessageScheduler {

    private static final Logger log = LoggerFactory.getLogger(MessageScheduler.class);

    private final MessageService messageService;

    public MessageScheduler(MessageService messageService) {
        this.messageService = messageService;
    }

    @Scheduled(fixedDelayString = "${message.dispatch.poll-ms:5000}")
    public void poll() {
        runSafely("stale SENDING recovery", messageService::recoverStaleSending);
        runSafely("scheduled dispatch", messageService::dispatchScheduled);
        runSafely("due retry dispatch", messageService::dispatchDueRetries);
    }

    private void runSafely(String task, IntSupplier action) {
        try {
            int count = action.getAsInt();
            if (count > 0) {
                log.info("{}: processed {}", task, count);
            }
        } catch (Exception e) {
            log.error("{} failed", task, e);
        }
    }
}
