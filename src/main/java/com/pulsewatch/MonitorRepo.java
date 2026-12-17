package com.pulsewatch;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MonitorRepo extends JpaRepository<Monitor, Long> {
    List<Monitor> findByUserIdOrderById(Long userId);
}
