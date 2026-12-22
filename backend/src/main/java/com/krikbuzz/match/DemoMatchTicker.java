package com.krikbuzz.match;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Keeps the demo match live: one ball about every 2 seconds, forever. */
@Component
@ConditionalOnProperty(name = "app.simulator-enabled", havingValue = "true")
public class DemoMatchTicker {
    private static final Logger log = LoggerFactory.getLogger(DemoMatchTicker.class);
    private final LiveMatchService live;

    public DemoMatchTicker(LiveMatchService live) {
        this.live = live;
    }

    // fixedDelay waits after each ball is saved, so slow saves never pile up.
    @Scheduled(initialDelay = 2000, fixedDelayString = "${app.ball-delay-ms}")
    public void tick() {
        try {
            live.bowl("demo");
        } catch (RuntimeException e) {
            log.warn("Could not bowl this ball, trying again: {}", e.getMessage());
        }
    }
}
