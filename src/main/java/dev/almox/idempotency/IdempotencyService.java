package dev.almox.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.almox.common.DomainException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Repetir uma requisição com a mesma {@code Idempotency-Key} devolve a resposta original, sem repetir o efeito
 * (essencial quando o cliente reenvia por causa de timeout). Mesma chave com outro conteúdo é erro.
 * A ação e o registro da chave acontecem na mesma transação: ou os dois valem ou nenhum.
 */
@Service
public class IdempotencyService {
    private final IdempotencyKeyRepository keys;
    private final ObjectMapper json;
    private final Clock clock;

    public IdempotencyService(IdempotencyKeyRepository keys, ObjectMapper json, Clock clock) {
        this.keys = keys;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public <T> T execute(String key, Object request, Class<T> responseType, Supplier<T> action) {
        if (key == null || key.isBlank()) return action.get();
        if (key.length() > 80) throw new DomainException.BusinessRule("Idempotency-Key longa demais (máximo 80)");
        String hash = hash(request);
        var existing = keys.findById(key);
        if (existing.isPresent()) {
            if (!existing.get().getRequestHash().equals(hash)) {
                throw new DomainException.Conflict("A Idempotency-Key já foi usada em uma requisição diferente");
            }
            try {
                return json.readValue(existing.get().getResponseJson(), responseType);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("resposta armazenada ilegível", e);
            }
        }
        T result = action.get();
        try {
            keys.saveAndFlush(new IdempotencyKey(key, hash, json.writeValueAsString(result), clock.instant()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("não foi possível armazenar a resposta", e);
        }
        return result;
    }

    private String hash(Object request) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(json.writeValueAsString(request).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException | JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
