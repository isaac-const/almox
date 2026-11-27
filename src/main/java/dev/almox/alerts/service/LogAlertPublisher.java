package dev.almox.alerts.service;

import dev.almox.alerts.domain.OutboxEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnMissingBean(value = AlertPublisher.class, ignored = LogAlertPublisher.class)
public class LogAlertPublisher implements AlertPublisher {
    private static final Logger log = LoggerFactory.getLogger("almox.alertas");

    @Override
    public void publish(OutboxEvent event) {
        log.warn("ALERTA {} produto={} {}", event.getType(), event.getAggregateId(), event.getPayload());
    }
}
