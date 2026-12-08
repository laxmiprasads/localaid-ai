package com.localaid.api.repository;

import com.localaid.api.domain.entity.WaterResource;
import com.localaid.api.domain.enums.ResourceStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WaterResourceRepository extends JpaRepository<WaterResource, Long> {
    List<WaterResource> findByProviderIdOrderByCreatedAtDesc(Long providerId);
    List<WaterResource> findByStatusInOrderByCreatedAtDesc(Collection<ResourceStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM WaterResource w WHERE w.id = :id")
    Optional<WaterResource> findByIdForUpdate(@Param("id") Long id);
}
