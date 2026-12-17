package com.pulsewatch;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

public interface DailyRepo extends JpaRepository<DailyStat, Long> {
    Optional<DailyStat> findByMonitorIdAndStatDate(Long monitorId, LocalDate statDate);
    List<DailyStat> findTop30ByMonitorIdOrderByStatDateDesc(Long monitorId);

    @Transactional
    void deleteByMonitorId(Long monitorId);
}
