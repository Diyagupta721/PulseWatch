package com.pulsewatch;

import jakarta.annotation.PreDestroy;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class CheckService {

    private final MonitorRepo monitors;
    private final ResultRepo results;
    private final IncidentRepo incidents;
    private final UserRepo users;
    private final DailyRepo daily;
    private final Live live;
    private final ObjectProvider<JavaMailSender> mail;
    private final String from;
    private final String dashboardUrl;

    private final ExecutorService pool = Executors.newFixedThreadPool(20);
    private final Set<Long> running = ConcurrentHashMap.newKeySet();

    private final CloseableHttpClient http = SecureHttpClient.create();

    private record FetchResult(int statusCode, boolean keywordMatched) { }

    public CheckService(
            MonitorRepo monitors,
            ResultRepo results,
            IncidentRepo incidents,
            UserRepo users,
            DailyRepo daily,
            Live live,
            ObjectProvider<JavaMailSender> mail,
            @Value("${spring.mail.username:}") String from,
            @Value("${pulsewatch.dashboard-url:}") String dashboardUrl) {

        this.monitors = monitors;
        this.results = results;
        this.incidents = incidents;
        this.users = users;
        this.daily = daily;
        this.live = live;
        this.mail = mail;
        this.from = from;
        this.dashboardUrl = dashboardUrl;
    }

    @Scheduled(fixedDelay = 5000)
    public void tick() {

        Instant now = Instant.now();

        for (Monitor m : monitors.findAll()) {

            boolean due = m.lastCheckedAt == null
                    || m.lastCheckedAt.plusSeconds(m.intervalSeconds).isBefore(now);

            if (!m.paused && due && running.add(m.id)) {

                pool.submit(() -> {
                    try {
                        check(m);
                    } catch (Exception ignored) {
                    } finally {
                        running.remove(m.id);
                    }
                });
            }
        }
    }

    /**
     * Follows up to 3 redirects manually. Every destination is
     * validated before the request, and SecureHttpClient validates
     * the DNS results again at connection time.
     */
    private FetchResult fetch(Monitor m) throws Exception {

        boolean expectsRedirect = m.expectedStatus != null
                && m.expectedStatus >= 300
                && m.expectedStatus < 400;

        String url = m.url;
        int timeoutSeconds = m.timeoutSeconds == null ? 10 : m.timeoutSeconds;
        String method = m.method == null ? "GET" : m.method;

        for (int hop = 0; hop < 4; hop++) {

            UrlGuard.check(url);

            HttpUriRequestBase request =
                    new HttpUriRequestBase(method, URI.create(url));
            request.setHeader("User-Agent", "PulseWatch/4.0");
            request.setConfig(RequestConfig.custom()
                    .setConnectTimeout(Timeout.ofSeconds(5))
                    .setConnectionRequestTimeout(Timeout.ofSeconds(5))
                    .setResponseTimeout(Timeout.ofSeconds(timeoutSeconds))
                    .build());

            // The response handler closes the response before the next hop.
            // It reads at most 1 MB, and only for a successful keyword check.
            record Hop(int code, String location, boolean keywordMatched) { }

            Hop result = http.execute(request, response -> {
                int status = response.getCode();
                var locationHeader = response.getFirstHeader(HttpHeaders.LOCATION);
                String location = locationHeader == null
                        ? null : locationHeader.getValue();

                boolean matches = true;
                if (statusOk(status, m.expectedStatus)
                        && m.keyword != null && !m.keyword.isBlank()) {
                    if (response.getEntity() == null) {
                        matches = false;
                    } else {
                        try (InputStream in = response.getEntity().getContent()) {
                            String body = new String(in.readNBytes(1_000_000),
                                    StandardCharsets.UTF_8);
                            matches = body.toLowerCase(java.util.Locale.ROOT)
                                    .contains(m.keyword.toLowerCase(java.util.Locale.ROOT));
                        }
                    }
                }
                return new Hop(status, location, matches);
            });

            if (result.code() >= 300 && result.code() < 400
                    && result.location() != null
                    && hop < 3 && !expectsRedirect) {
                url = URI.create(url).resolve(result.location()).toString();
                continue;
            }

            return new FetchResult(result.code(), result.keywordMatched());
        }

        throw new IllegalStateException("Unexpected redirect loop");
    }

    void check(Monitor m) {

        long t = System.nanoTime();

        boolean ok = false;
        int code = 0;

        try {

            FetchResult r = fetch(m);
            code = r.statusCode();
            ok = statusOk(code, m.expectedStatus) && r.keywordMatched();

        } catch (Exception e) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            // Failed HTTP checks count as failures.
        }

        final long ms = (System.nanoTime() - t) / 1_000_000;
        final boolean success = ok;
        final int status = code;

        monitors.findById(m.id).ifPresent(x -> {

            String was = x.status;

            boolean wentDown = false;
            boolean recovered = false;

            x.totalChecks++;
            x.lastCheckedAt = Instant.now();
            x.lastResponseMs = ms;

            if (success) {

                x.successChecks++;
                x.failures = 0;
                x.status = "UP";

                recovered = "DOWN".equals(was);

            } else {

                x.failures++;

                if (x.failures >= 3) {

                    wentDown = !"DOWN".equals(was);
                    x.status = "DOWN";
                }
            }

            sslCheck(x);
            monitors.save(x);

            CheckResult c = new CheckResult();

            c.monitorId = x.id;
            c.checkedAt = x.lastCheckedAt;
            c.success = success;
            c.statusCode = status;
            c.responseMs = ms;

            results.save(c);

            if (wentDown) {

                Incident i = new Incident();

                i.monitorId = x.id;
                i.userId = x.userId;
                i.monitorName = x.name;
                i.startedAt = Instant.now();

                incidents.save(i);

                sendAlert(
                        x,
                        AlertType.DOWN,
                        i.startedAt,
                        null,
                        null);
            }

            if (recovered) {

                // DIAGNOSTIC: confirm recovery email path runs.
                System.out.println(
                        "[PulseWatch] Recovery detected for monitor ID "
                                + x.id
                                + "; attempting recovery email.");

                final Instant[] started = {null};
                final Instant[] resolved = {null};

                incidents.findFirstByMonitorIdAndResolvedAtIsNull(x.id)
                        .ifPresent(i -> {

                            i.resolvedAt = Instant.now();

                            started[0] = i.startedAt;
                            resolved[0] = i.resolvedAt;

                            incidents.save(i);
                        });

                sendAlert(
                        x,
                        AlertType.RECOVERED,
                        resolved[0] == null
                                ? Instant.now()
                                : resolved[0],
                        started[0],
                        null);
            }

            live.broadcast();
        });
    }

    private void sslCheck(Monitor x) {

        if (x.url == null || !x.url.startsWith("https://")) {
            return;
        }

        if (x.sslCheckedAt != null
                && x.sslCheckedAt.plus(Duration.ofHours(6))
                .isAfter(Instant.now())) {
            return;
        }

        x.sslCheckedAt = Instant.now();

        try {

            URI u = URI.create(x.url);
            int port = u.getPort() < 0 ? 443 : u.getPort();

            // Resolve and validate before opening the TCP connection.
            // Connect to the approved IP, but keep the original hostname
            // for SNI and HTTPS hostname verification.
            InetAddress[] addresses = UrlGuard.resolvePublicAddresses(x.url);
            InetAddress approvedAddress = addresses[0];

            try (Socket tcp = new Socket()) {
                tcp.connect(new InetSocketAddress(approvedAddress, port), 5000);
                tcp.setSoTimeout(5000);

                try (SSLSocket s = (SSLSocket)
                        ((SSLSocketFactory) SSLSocketFactory.getDefault())
                                .createSocket(tcp, u.getHost(), port, true)) {

                    SSLParameters parameters = s.getSSLParameters();
                    parameters.setEndpointIdentificationAlgorithm("HTTPS");
                    s.setSSLParameters(parameters);
                    s.setSoTimeout(5000);
                    s.startHandshake();

                    Certificate[] chain =
                            s.getSession().getPeerCertificates();

                    if (chain.length > 0
                            && chain[0] instanceof X509Certificate cert) {

                        x.sslExpiresAt = cert.getNotAfter().toInstant();
                    }
                }
            }

        } catch (Exception ignored) {
            // Preserve last known expiry date.
        }

        if (x.sslExpiresAt != null) {

            Instant now = Instant.now();
            long days = Duration.between(now, x.sslExpiresAt).toDays();

            if (shouldSendSslWarning(days, x.sslAlerted)) {

                x.sslAlerted = true;

                sendAlert(
                        x,
                        AlertType.SSL,
                        now,
                        null,
                        Math.max(days, 0));

            } else if (days > 14) {

                x.sslAlerted = false;
            }
        }
    }

    // Package-private pure decision function for unit tests.
    // No network, database, or email operations are performed here.
    static boolean shouldSendSslWarning(long daysRemaining, boolean alreadyAlerted) {
        return daysRemaining <= 14 && !alreadyAlerted;
    }

    static boolean statusOk(int code, Integer expected) {

        return code == (expected == null ? 200 : expected);
    }

    public void sendTest(Long uid) {

        JavaMailSender sender = mail.getIfAvailable();

        if (sender == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Email is not configured on the server. Add the SMTP settings first.");
        }

        User u = users.findById(uid)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"));

        try {

            sendHtml(
                    sender,
                    u.email,
                    "[PulseWatch] Test email successful",
                    "TEST SUCCESSFUL",
                    "Your email alerts are ready",
                    "Your PulseWatch email configuration is working. "
                            + "You'll receive notifications when a monitor "
                            + "goes down, recovers, or has an SSL certificate warning.",
                    "#2563eb",
                    "#eff6ff",
                    new String[][]{
                            {"Delivery", "Confirmed"},
                            {"Tested at", formatTime(Instant.now())}
                    },
                    "This is a test notification. "
                            + "No monitoring incident has been created.");

        } catch (Exception e) {

            // Diagnostic improvement: log the real exception.
            // No SMTP credentials are printed intentionally.

            System.err.println(
                    "========== PULSEWATCH EMAIL ERROR ==========");

            e.printStackTrace();

            System.err.println(
                    "============================================");

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Failed to send test email. "
                            + "Check IntelliJ console for the actual error.");
        }
    }

    private enum AlertType {
        DOWN,
        RECOVERED,
        SSL
    }

    private void sendAlert(
            Monitor m,
            AlertType type,
            Instant at,
            Instant startedAt,
            Long sslDays) {

        try {

            JavaMailSender sender = mail.getIfAvailable();

            if (sender == null || m.userId == null) {
                return;
            }

            users.findById(m.userId).ifPresent(u -> {

                try {

                    String subject;
                    String label;
                    String title;
                    String description;
                    String accent;
                    String pale;
                    String[][] details;
                    String note;

                    switch (type) {

                        case DOWN -> {

                            subject = "[PulseWatch] DOWN — " + m.name;
                            label = "INCIDENT DETECTED";
                            title = "Your website is down";

                            description =
                                    "PulseWatch detected three consecutive failed checks. "
                                            + "Your monitor is now marked as DOWN.";

                            accent = "#dc2626";
                            pale = "#fef2f2";

                            details = new String[][]{
                                    {"Monitor", m.name},
                                    {"Status", "DOWN"},
                                    {"Website", m.url},
                                    {"Failed checks", "3 consecutive"},
                                    {"Detected at", formatTime(at)}
                            };

                            note = "We're continuing to monitor this endpoint "
                                    + "and will notify you when it recovers.";
                        }

                        case RECOVERED -> {

                            subject = "[PulseWatch] RECOVERED — " + m.name;
                            label = "INCIDENT RESOLVED";
                            title = "Your website is back online";

                            description =
                                    "Good news! Your monitor is responding successfully again, "
                                            + "and PulseWatch has marked it as operational.";

                            accent = "#15803d";
                            pale = "#f0fdf4";

                            details = new String[][]{
                                    {"Monitor", m.name},
                                    {"Status", "OPERATIONAL"},
                                    {"Website", m.url},
                                    {
                                            "Downtime duration",
                                            startedAt == null
                                                    ? "Unavailable"
                                                    : formatDuration(
                                                    Duration.between(startedAt, at))
                                    },
                                    {"Recovered at", formatTime(at)}
                            };

                            note = "Monitoring remains active. "
                                    + "You'll be notified if a new incident is detected.";
                        }

                        default -> {

                            subject =
                                    "[PulseWatch] SSL certificate warning — " + m.name;

                            label = "SSL CERTIFICATE WARNING";
                            title = "Your SSL certificate expires soon";

                            description =
                                    "PulseWatch detected an SSL certificate "
                                            + "that needs your attention.";

                            accent = "#b45309";
                            pale = "#fffbeb";

                            details = new String[][]{
                                    {"Monitor", m.name},
                                    {"Website", m.url},
                                    {
                                            "Days remaining",
                                            String.valueOf(
                                                    sslDays == null ? 0 : sslDays)
                                    },
                                    {
                                            "Certificate expiry",
                                            m.sslExpiresAt == null
                                                    ? "Unknown"
                                                    : formatTime(m.sslExpiresAt)
                                    }
                            };

                            note = "Renew your certificate before expiry "
                                    + "to help avoid service interruptions.";
                        }
                    }

                    sendHtml(
                            sender,
                            u.email,
                            subject,
                            label,
                            title,
                            description,
                            accent,
                            pale,
                            details,
                            note);

                } catch (Exception e) {

                    // DIAGNOSTIC: show the actual email error.
                    System.err.println(
                            "[PulseWatch] Failed to send "
                                    + type
                                    + " alert for monitor ID "
                                    + m.id);

                    e.printStackTrace();

                    // Email failures never interrupt monitoring.
                }
            });

        } catch (Exception e) {

            // DIAGNOSTIC: show notification lookup errors.
            System.err.println(
                    "[PulseWatch] Alert notification lookup failed for monitor ID "
                            + m.id);

            e.printStackTrace();

            // Email remains optional.
        }
    }

    private void sendHtml(
            JavaMailSender sender,
            String recipient,
            String subject,
            String label,
            String title,
            String description,
            String accent,
            String pale,
            String[][] details,
            String note) throws Exception {

        MimeMessage message = sender.createMimeMessage();

        MimeMessageHelper helper = new MimeMessageHelper(
                message,
                true,
                StandardCharsets.UTF_8.name());

        if (!from.isBlank()) {
            helper.setFrom(from, "PulseWatch Alerts");
        }

        helper.setTo(recipient);
        helper.setSubject(subject);

        StringBuilder rows = new StringBuilder();

        StringBuilder plain = new StringBuilder(title)
                .append("\n\n")
                .append(description)
                .append("\n\n");

        for (String[] entry : details) {

            rows.append(
                            "<tr><td style='padding:13px 0;"
                                    + "border-bottom:1px solid #e9edf3;"
                                    + "color:#64748b;font-size:13px;"
                                    + "vertical-align:top;width:38%'>")
                    .append(escape(entry[0]))
                    .append(
                            "</td><td style='padding:13px 0;"
                                    + "border-bottom:1px solid #e9edf3;"
                                    + "color:#17243b;font-size:13px;"
                                    + "font-weight:600;overflow-wrap:anywhere;"
                                    + "word-break:break-word;vertical-align:top'>")
                    .append(escape(entry[1]))
                    .append("</td></tr>");

            plain.append(entry[0])
                    .append(": ")
                    .append(entry[1])
                    .append("\n");
        }

        plain.append("\n")
                .append(note)
                .append("\n\nPulseWatch · Automated monitoring notification");

        String button = "";

        String url = dashboardUrl.trim();

        if (url.startsWith("https://") || url.startsWith("http://")) {

            String target = url.endsWith("/")
                    ? url + "app.html"
                    : url + "/app.html";

            button =
                    "<table role='presentation' cellpadding='0' "
                            + "cellspacing='0' style='margin:26px 0 0'>"
                            + "<tr><td bgcolor='#2563eb' "
                            + "style='border-radius:8px;padding:13px 22px'>"
                            + "<a href='" + escape(target) + "' "
                            + "style='color:#ffffff;text-decoration:none;"
                            + "font-weight:700;font-size:14px'>"
                            + "View PulseWatch Dashboard</a>"
                            + "</td></tr></table>";

            plain.append("\nDashboard: ").append(target);
        }

        String html =
                "<!doctype html>"
                        + "<html lang='en'>"
                        + "<head>"
                        + "<meta charset='UTF-8'>"
                        + "<meta name='viewport' "
                        + "content='width=device-width,initial-scale=1'>"
                        + "<title>PulseWatch notification</title>"
                        + "</head>"
                        + "<body style='margin:0;padding:0;"
                        + "background:#f3f6fa;"
                        + "font-family:Arial,Helvetica,sans-serif;"
                        + "color:#17243b'>"

                        + "<table role='presentation' cellpadding='0' "
                        + "cellspacing='0' width='100%' "
                        + "style='background:#f3f6fa'>"
                        + "<tr><td align='center' "
                        + "style='padding:36px 12px'>"

                        + "<table role='presentation' cellpadding='0' "
                        + "cellspacing='0' width='100%' "
                        + "style='max-width:600px;background:#ffffff;"
                        + "border:1px solid #e2e8f0;border-radius:12px'>"

                        + "<tr><td bgcolor='#11223a' "
                        + "style='padding:28px 34px;"
                        + "border-radius:12px 12px 0 0'>"

                        + "<div style='font-size:24px;font-weight:800;"
                        + "letter-spacing:-.6px;color:#ffffff'>"
                        + "<span style='color:#5eead4'>&#9679;</span> "
                        + "PulseWatch</div>"

                        + "<div style='font-size:11px;"
                        + "letter-spacing:1.5px;color:#b8c8db;"
                        + "margin-top:8px'>"
                        + "WEBSITE &amp; API MONITORING"
                        + "</div></td></tr>"

                        + "<tr><td style='padding:32px 34px'>"

                        + "<div style='display:inline-block;"
                        + "padding:7px 11px;border-radius:5px;"
                        + "background:" + pale + ";color:" + accent + ";"
                        + "font-size:11px;font-weight:800;"
                        + "letter-spacing:1px'>"
                        + escape(label)
                        + "</div>"

                        + "<h1 style='margin:20px 0 12px;"
                        + "font-size:25px;line-height:1.3;"
                        + "color:#11223a'>"
                        + escape(title)
                        + "</h1>"

                        + "<p style='font-size:14px;line-height:1.8;"
                        + "color:#475569;margin:0 0 22px'>"
                        + escape(description)
                        + "</p>"

                        + "<table role='presentation' cellpadding='0' "
                        + "cellspacing='0' width='100%' "
                        + "style='border-top:1px solid #e9edf3;"
                        + "border-collapse:collapse'>"
                        + rows
                        + "</table>"

                        + "<table role='presentation' cellpadding='0' "
                        + "cellspacing='0' width='100%' "
                        + "style='margin-top:24px;background:#f8fafc;"
                        + "border-left:3px solid " + accent + "'>"
                        + "<tr><td style='padding:16px;"
                        + "font-size:13px;line-height:1.7;"
                        + "color:#475569'>"
                        + escape(note)
                        + "</td></tr></table>"

                        + button

                        + "</td></tr>"

                        + "<tr><td style='padding:22px 34px;"
                        + "background:#f8fafc;"
                        + "border-radius:0 0 12px 12px;"
                        + "border-top:1px solid #e9edf3'>"

                        + "<div style='font-size:12px;font-weight:700;"
                        + "color:#334155'>PulseWatch</div>"

                        + "<div style='font-size:11px;color:#64748b;"
                        + "line-height:1.7;margin-top:5px'>"
                        + "Automated monitoring notification. "
                        + "This email was generated because of your "
                        + "PulseWatch account activity."
                        + "</div>"

                        + "</td></tr></table>"
                        + "</td></tr></table>"
                        + "</body></html>";

        helper.setText(plain.toString(), html);

        sender.send(message);
    }

    private static String escape(String s) {

        if (s == null) {
            return "—";
        }

        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String formatTime(Instant time) {

        return time == null
                ? "Unavailable"
                : DateTimeFormatter
                .ofPattern("dd MMM yyyy, HH:mm 'UTC'")
                .withZone(ZoneOffset.UTC)
                .format(time);
    }

    private static String formatDuration(Duration duration) {

        long seconds = Math.max(0, duration.getSeconds());

        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long remaining = seconds % 60;

        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }

        if (minutes > 0) {
            return minutes + "m " + remaining + "s";
        }

        return remaining + "s";
    }

    /**
     * Hourly aggregation.
     */
    @Scheduled(initialDelay = 60000, fixedDelay = 3600000)
    public void aggregate() {

        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        for (Monitor m : monitors.findAll()) {

            aggregateDay(m.id, today.minusDays(1));
            aggregateDay(m.id, today);
        }
    }

    void aggregateDay(Long monitorId, LocalDate day) {

        Instant from = day.atStartOfDay(ZoneOffset.UTC).toInstant();

        List<CheckResult> l =
                results.findByMonitorIdAndCheckedAtBetween(
                        monitorId,
                        from,
                        from.plus(Duration.ofDays(1)));

        if (l.isEmpty()) {
            return;
        }

        long okCount = l.stream()
                .filter(r -> r.success)
                .count();

        double avg = l.stream()
                .filter(r -> r.success)
                .mapToLong(r -> r.responseMs)
                .average()
                .orElse(0);

        DailyStat d = daily
                .findByMonitorIdAndStatDate(monitorId, day)
                .orElseGet(DailyStat::new);

        d.monitorId = monitorId;
        d.statDate = day;
        d.checks = l.size();
        d.successes = okCount;
        d.avgMs = avg;

        daily.save(d);
    }

    /**
     * Nightly cleanup.
     */
    @Scheduled(cron = "0 0 3 * * *")
    public void purge() {

        results.purgeOlderThan(
                Instant.now().minus(Duration.ofDays(7)));
    }

    @PreDestroy
    public void stop() {

        pool.shutdownNow();
        try {
            http.close();
        } catch (IOException ignored) {
            // Best-effort shutdown.
        }
    }
}
