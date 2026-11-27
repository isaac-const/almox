package dev.almox.config;

import dev.almox.common.MutableClock;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfig {

    /** Relógio da aplicação, no fuso do negócio (define "hoje" para validade de lote e relatórios). */
    @Bean
    MutableClock clock(@Value("${almox.timezone:America/Fortaleza}") String zone) {
        return new MutableClock(ZoneId.of(zone));
    }

    @Bean
    OpenAPI openApi() {
        return new OpenAPI()
                .info(new Info().title("Almox API").version("0.1.0")
                        .description("Gestão de estoque: movimentações, lotes com validade (FEFO), reservas, compras e reposição."))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
