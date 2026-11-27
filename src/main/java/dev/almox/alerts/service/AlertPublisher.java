package dev.almox.alerts.service;

import dev.almox.alerts.domain.OutboxEvent;

/** Destino dos eventos de alerta. A implementação padrão só registra em log; troque por e-mail, Slack, fila etc. */
public interface AlertPublisher {
    void publish(OutboxEvent event);
}
