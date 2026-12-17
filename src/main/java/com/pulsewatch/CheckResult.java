package com.pulsewatch;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "check_results", indexes = @Index(name = "idx_monitor_time", columnList = "monitor_id,checked_at"))
public class CheckResult {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "monitor_id")
    public Long monitorId;
    @Column(name = "checked_at")
    public Instant checkedAt;
    public boolean success;
    public int statusCode;
    public long responseMs;
}
