package com.pulsewatch;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface ResultRepo extends JpaRepository<CheckResult, Long> {
    List<CheckResult> findTop60ByMonitorIdOrderByCheckedAtDesc(Long monitorId);
    List<CheckResult> findByMonitorIdAndCheckedAtAfterOrderByCheckedAtAsc(Long monitorId, Instant after);
    List<CheckResult> findByMonitorIdAndCheckedAtBetween(Long monitorId, Instant from, Instant to);

    @Transactional
    void deleteByMonitorId(Long monitorId);

    @Modifying
    @Transactional
    @Query("delete from CheckResult r where r.checkedAt < ?1")
    void purgeOlderThan(Instant cutoff);
}
