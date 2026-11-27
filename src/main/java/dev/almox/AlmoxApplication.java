package dev.almox;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AlmoxApplication {
    public static void main(String[] args) {
        SpringApplication.run(AlmoxApplication.class, args);
    }
}
