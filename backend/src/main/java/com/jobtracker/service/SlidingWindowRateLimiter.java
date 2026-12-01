package com.jobtracker.service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class SlidingWindowRateLimiter {
    private static final int MAX_KEYS = 10_000;
    private final Map<String, ArrayDeque<Instant>> windows = new LinkedHashMap<>(16, 0.75f, true);

    public synchronized boolean allow(String key, int limit, long windowSeconds) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(windowSeconds);
        ArrayDeque<Instant> requests = windows.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        while (!requests.isEmpty() && !requests.peekFirst().isAfter(cutoff)) {
            requests.removeFirst();
        }
        if (requests.size() >= limit) {
            return false;
        }
        requests.addLast(now);
        evictExpiredAndOverflow(cutoff);
        return true;
    }

    private void evictExpiredAndOverflow(Instant cutoff) {
        Iterator<Map.Entry<String, ArrayDeque<Instant>>> iterator = windows.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, ArrayDeque<Instant>> entry = iterator.next();
            ArrayDeque<Instant> requests = entry.getValue();
            while (!requests.isEmpty() && !requests.peekFirst().isAfter(cutoff)) {
                requests.removeFirst();
            }
            if (requests.isEmpty()) {
                iterator.remove();
            }
        }
        while (windows.size() > MAX_KEYS) {
            iterator = windows.entrySet().iterator();
            iterator.next();
            iterator.remove();
        }
    }
}
