package com.localaid.api.repository;

import com.localaid.api.domain.entity.AllocationRecommendation;
import com.localaid.api.domain.enums.RecommendationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AllocationRecommendationRepository extends JpaRepository<AllocationRecommendation, Long> {
    List<AllocationRecommendation> findByBatchIdOrderByPriorityScoreDesc(String batchId);
    List<AllocationRecommendation> findByStatusOrderByCreatedAtDesc(RecommendationStatus status);
}
