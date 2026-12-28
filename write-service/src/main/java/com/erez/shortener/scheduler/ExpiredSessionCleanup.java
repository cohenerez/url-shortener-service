package com.erez.shortener.scheduler;

import com.erez.shortener.repository.SessionRepository;
import java.time.Clock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExpiredSessionCleanup {

    private final SessionRepository sessions;
    private final Clock clock;

    public ExpiredSessionCleanup(SessionRepository sessions, Clock clock) {
        this.sessions = sessions;
        this.clock = clock;
    }

    @Scheduled(cron = "${shortener.cleanup.cron}")
    public void run() {
        sessions.deleteExpired(clock.instant());
    }
}
