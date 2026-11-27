package dev.almox.reservation.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Libera o estoque de reservas que passaram da validade. Cada reserva em sua própria transação. */
@Component
public class ReservationExpirer {
    private static final Logger log = LoggerFactory.getLogger(ReservationExpirer.class);
    private final ReservationService service;

    public ReservationExpirer(ReservationService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${almox.reservations.expire-poll-ms:30000}")
    public void tick() {
        expireDue();
    }

    public int expireDue() {
        int n = 0;
        for (Long id : service.dueIds()) {
            try {
                if (service.expire(id)) n++;
            } catch (RuntimeException e) {
                log.warn("não foi possível expirar a reserva {}: {}", id, e.getMessage());
            }
        }
        return n;
    }
}
