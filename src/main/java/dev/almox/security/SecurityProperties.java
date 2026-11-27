package dev.almox.security;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "almox.security")
public class SecurityProperties {
    /** Segredo HS256 do JWT: mínimo de 32 caracteres. Defina por variável de ambiente em produção. */
    @Size(min = 32, message = "almox.security.jwt-secret precisa ter 32+ caracteres")
    private String jwtSecret;
    @Min(1)
    private int tokenTtlMinutes = 60;

    public String getJwtSecret() { return jwtSecret; }
    public void setJwtSecret(String jwtSecret) { this.jwtSecret = jwtSecret; }
    public int getTokenTtlMinutes() { return tokenTtlMinutes; }
    public void setTokenTtlMinutes(int tokenTtlMinutes) { this.tokenTtlMinutes = tokenTtlMinutes; }
}
