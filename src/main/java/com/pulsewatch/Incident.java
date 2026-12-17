package com.pulsewatch;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "incidents")
public class Incident {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long monitorId;
    public Long userId;
    public String monitorName;
    public Instant startedAt;
    public Instant resolvedAt;
}
