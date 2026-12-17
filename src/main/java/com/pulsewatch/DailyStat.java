package com.pulsewatch;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "daily_stats", uniqueConstraints = @UniqueConstraint(columnNames = {"monitor_id", "stat_date"}))
public class DailyStat {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "monitor_id")
    public Long monitorId;
    @Column(name = "stat_date")
    public LocalDate statDate;
    public long checks;
    public long successes;
    public double avgMs;
}
