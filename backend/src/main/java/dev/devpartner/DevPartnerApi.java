package dev.devpartner;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * This is where the DevPartner backend starts.
 * <p>Responsibility — Start Spring Boot so it can connect the application components and accept
 * requests.
 */
@SpringBootApplication
@EnableScheduling
public class DevPartnerApi {
    public static void main(String[] args) {
        SpringApplication.run(DevPartnerApi.class, args);
    }
}
