package pl.rbs.reservations.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/**
 * Wspólne komponenty: zegar (wstrzykiwany, aby testy mogły ustawić „teraz”),
 * zadania cykliczne i asynchroniczne nasłuchiwanie zdarzeń.
 */
@Configuration
@EnableScheduling
@EnableAsync
@EnableConfigurationProperties(AppProperties.class)
public class CoreConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
