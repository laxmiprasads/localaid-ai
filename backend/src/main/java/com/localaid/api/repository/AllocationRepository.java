package com.localaid.api.repository;

import com.localaid.api.domain.entity.Allocation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AllocationRepository extends JpaRepository<Allocation, Long> {
    List<Allocation> findByIncidentIdOrderByCreatedAtDesc(Long incidentId);
    List<Allocation> findByResourceIdOrderByCreatedAtDesc(Long resourceId);
    List<Allocation> findAllByOrderByCreatedAtDesc();
}
