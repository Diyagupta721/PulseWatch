package com.pulsewatch;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class ApiController {
    private final MonitorRepo monitors;
    private final ResultRepo results;
    private final IncidentRepo incidents;
    private final UserRepo users;
    private final DailyRepo daily;
    private final CheckService checker;

    public ApiController(MonitorRepo monitors, ResultRepo results, IncidentRepo incidents, UserRepo users, DailyRepo daily, CheckService checker) {
        this.monitors = monitors;
        this.results = results;
        this.incidents = incidents;
        this.users = users;
        this.daily = daily;
        this.checker = checker;
    }

    public record NewMonitor(String name, String url, Integer intervalSeconds, String keyword,
                             String method, Integer expectedStatus, Integer timeoutSeconds) { }

    private Monitor own(Long id, Long uid) {
        return monitors.findById(id).filter(m -> uid.equals(m.userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Monitor not found"));
    }

    private List<CheckResult> recent(Long id) {
        List<CheckResult> l = new ArrayList<>(results.findTop60ByMonitorIdOrderByCheckedAtDesc(id));
        Collections.reverse(l);
        return l;
    }

    private void fill(Monitor m, NewMonitor b) {
        String url = b.url() == null ? "" : b.url().trim();
        try {
            UrlGuard.check(url);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Enter a public http(s) address that resolves, like https://example.com");
        }
        if (!url.equals(m.url)) {
            m.status = "PENDING";
            m.failures = 0;
            m.totalChecks = 0;
            m.successChecks = 0;
            m.sslExpiresAt = null;
            m.sslCheckedAt = null;
            m.sslAlerted = false;
            if (m.id != null) {
                incidents.findFirstByMonitorIdAndResolvedAtIsNull(m.id).ifPresent(i -> {
                    i.resolvedAt = Instant.now();
                    incidents.save(i);
                });
            }
        }
        m.url = url;
        m.name = (b.name() == null || b.name().isBlank()) ? url : b.name().trim();
        if (m.name.length() > 100) m.name = m.name.substring(0, 100);
        int every = b.intervalSeconds() == null ? 60 : b.intervalSeconds();
        m.intervalSeconds = Math.min(3600, Math.max(30, every));
        String k = b.keyword() == null ? "" : b.keyword().trim();
        m.keyword = k.isEmpty() ? null : (k.length() > 100 ? k.substring(0, 100) : k);
        String method = b.method() == null ? "GET" : b.method().trim().toUpperCase();
        if (!List.of("GET", "HEAD", "POST").contains(method))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Method must be GET, HEAD or POST");
        int expected = b.expectedStatus() == null ? 200 : b.expectedStatus();
        if (expected < 100 || expected > 599)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected status must be between 100 and 599");
        int timeout = b.timeoutSeconds() == null ? 10 : b.timeoutSeconds();
        if (timeout < 1 || timeout > 30)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Timeout must be between 1 and 30 seconds");
        m.method = method;
        m.expectedStatus = expected;
        m.timeoutSeconds = timeout;
        m.lastCheckedAt = null;
    }

    @GetMapping("/monitors")
    public List<Monitor> list(@RequestAttribute("uid") Long uid) {
        return monitors.findByUserIdOrderById(uid);
    }

    @PostMapping("/monitors")
    public Monitor add(@RequestAttribute("uid") Long uid, @RequestBody NewMonitor b) {
        Monitor m = new Monitor();
        m.userId = uid;
        fill(m, b);
        return monitors.save(m);
    }

    @PutMapping("/monitors/{id}")
    public Monitor edit(@RequestAttribute("uid") Long uid, @PathVariable Long id, @RequestBody NewMonitor b) {
        Monitor m = own(id, uid);
        fill(m, b);
        return monitors.save(m);
    }

    @DeleteMapping("/monitors/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestAttribute("uid") Long uid, @PathVariable Long id) {
        own(id, uid);
        results.deleteByMonitorId(id);
        daily.deleteByMonitorId(id);
        incidents.deleteByMonitorId(id);
        monitors.deleteById(id);
    }

    @PostMapping("/monitors/{id}/pause")
    public Monitor pause(@RequestAttribute("uid") Long uid, @PathVariable Long id) {
        Monitor m = own(id, uid);
        m.paused = !m.paused;
        return monitors.save(m);
    }

    @GetMapping("/monitors/{id}/results")
    public List<CheckResult> results(@RequestAttribute("uid") Long uid, @PathVariable Long id) {
        own(id, uid);
        return recent(id);
    }

    @GetMapping("/monitors/{id}/history")
    public List<CheckResult> history(@RequestAttribute("uid") Long uid, @PathVariable Long id) {
        own(id, uid);
        return results.findByMonitorIdAndCheckedAtAfterOrderByCheckedAtAsc(id, Instant.now().minus(Duration.ofHours(24)));
    }

    @GetMapping("/monitors/{id}/daily")
    public List<DailyStat> daily(@RequestAttribute("uid") Long uid, @PathVariable Long id) {
        own(id, uid);
        List<DailyStat> l = new ArrayList<>(daily.findTop30ByMonitorIdOrderByStatDateDesc(id));
        Collections.reverse(l);
        return l;
    }

    @PostMapping("/test-email")
    public Map<String, String> testEmail(@RequestAttribute("uid") Long uid) {
        checker.sendTest(uid);
        return Map.of("message", "Test email sent. Check your inbox.");
    }

    @GetMapping("/public/health")
    public Map<String, String> health() {
        return Map.of("status", "ok");
    }

    @GetMapping("/incidents")
    public List<Incident> incidents(@RequestAttribute("uid") Long uid) {
        return incidents.findTop20ByUserIdOrderByStartedAtDesc(uid);
    }

    @GetMapping("/public/status/{uid}")
    public Map<String, Object> status(@PathVariable Long uid) {
        User u = users.findById(uid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Status page not found"));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Monitor m : monitors.findByUserIdOrderById(uid)) {
            double up = m.totalChecks == 0 ? -1.0 : 100.0 * m.successChecks / m.totalChecks;
            list.add(Map.of("name", m.name, "status", m.paused ? "PAUSED" : m.status, "uptime", up,
                    "recent", recent(m.id).stream().map(r -> r.success).toList()));
        }
        return Map.of("owner", u.name, "monitors", list, "incidents", incidents.findTop20ByUserIdOrderByStartedAtDesc(uid));
    }
}
