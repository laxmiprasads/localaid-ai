package com.localaid.api.repository;

import com.localaid.api.domain.entity.AllocationBatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AllocationBatchRepository extends JpaRepository<AllocationBatch, String> {
    Optional<AllocationBatch> findTopByOrderByCreatedAtDesc();
}
