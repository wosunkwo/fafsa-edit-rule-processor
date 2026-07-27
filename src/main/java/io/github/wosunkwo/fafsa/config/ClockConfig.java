package io.github.wosunkwo.fafsa.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ClockConfig {

    /**
     * Time is a dependency like any other. Injecting a {@link Clock} keeps age calculations
     * deterministic under test and lets the deployed service's notion of "today" be pinned if an
     * aid-year cutover ever requires it.
     */
    @Bean
    public Clock systemClock() {
        return Clock.systemUTC();
    }
}
