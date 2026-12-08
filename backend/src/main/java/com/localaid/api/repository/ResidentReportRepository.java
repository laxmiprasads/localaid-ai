package com.localaid.api.repository;

import com.localaid.api.domain.entity.ResidentReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ResidentReportRepository extends JpaRepository<ResidentReport, Long> {
    List<ResidentReport> findByResidentIdOrderByCreatedAtDesc(Long residentId);
    List<ResidentReport> findByIncidentIdOrderByCreatedAtAsc(Long incidentId);
    List<ResidentReport> findAllByOrderByCreatedAtDesc();

    @Query("SELECT r.incident.id, COUNT(r) FROM ResidentReport r WHERE r.incident IS NOT NULL GROUP BY r.incident.id")
    List<Object[]> countReportsByIncident();
}
