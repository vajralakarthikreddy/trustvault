package com.trustvault.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.trustvault.config.VaultProperties;

/**
 * Slows down password guessing (threat T09). Two sliding windows:
 * <ul>
 *   <li>per email + IP (default 5 failures / 15 min), the normal lock-out, and</li>
 *   <li>per email from any IP (default 20 / 15 min), so rotating IP addresses does not help.</li>
 * </ul>
 * State is in memory: a restart clears it, which is acceptable for a single instance.
 */
@Component
public class LoginThrottle {

    private static final int MAX_TRACKED_KEYS = 50_000;

    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();
    private final int maxPerEmailAndIp;
    private final int maxPerEmail;
    private final Duration window;

    public LoginThrottle(VaultProperties props) {
        this.maxPerEmailAndIp = props.throttleMaxFailures() > 0 ? props.throttleMaxFailures() : 5;
        this.maxPerEmail = props.throttleMaxFailuresPerEmail() > 0 ? props.throttleMaxFailuresPerEmail() : 20;
        this.window = props.throttleWindow() != null ? props.throttleWindow() : Duration.ofMinutes(15);
    }

    public boolean isLocked(String email, String ip) {
        Instant now = Instant.now();
        return recent(pairKey(email, ip), now) >= maxPerEmailAndIp || recent(emailKey(email), now) >= maxPerEmail;
    }

    public void recordFailure(String email, String ip) {
        if (failures.size() > MAX_TRACKED_KEYS) {
            failures.clear();
        }
        add(pairKey(email, ip));
        add(emailKey(email));
    }

    public void reset(String email, String ip) {
        failures.remove(pairKey(email, ip));
    }

    /** For tests. */
    public void clear() {
        failures.clear();
    }

    private int recent(String key, Instant now) {
        Deque<Instant> times = failures.get(key);
        if (times == null) {
            return 0;
        }
        synchronized (times) {
            Instant cutoff = now.minus(window);
            while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) {
                times.pollFirst();
            }
            return times.size();
        }
    }

    private void add(String key) {
        Deque<Instant> times = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (times) {
            times.addLast(Instant.now());
        }
    }

    private static String pairKey(String email, String ip) {
        return "p|" + email + "|" + ip;
    }

    private static String emailKey(String email) {
        return "e|" + email;
    }
}
