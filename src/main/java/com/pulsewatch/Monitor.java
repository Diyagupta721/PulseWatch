package com.pulsewatch;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "monitors")
public class Monitor {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long userId;
    public String keyword;
    public String method;
    public Integer expectedStatus;
    public Integer timeoutSeconds;
    public Instant sslExpiresAt;
    public Instant sslCheckedAt;
    public boolean sslAlerted = false;
    public String name;
    @Column(length = 1000)
    public String url;
    public int intervalSeconds = 60;
    public String status = "PENDING";
    public int failures = 0;
    public boolean paused = false;
    public Instant lastCheckedAt;
    public Long lastResponseMs;
    public long totalChecks = 0;
    public long successChecks = 0;
}
