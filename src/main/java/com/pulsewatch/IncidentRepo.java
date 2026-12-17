package com.pulsewatch;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

public interface IncidentRepo extends JpaRepository<Incident, Long> {
    List<Incident> findTop20ByUserIdOrderByStartedAtDesc(Long userId);
    Optional<Incident> findFirstByMonitorIdAndResolvedAtIsNull(Long monitorId);

    @Transactional
    void deleteByMonitorId(Long monitorId);
}
