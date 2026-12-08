package com.localaid.api.service;

import com.localaid.api.domain.entity.User;
import com.localaid.api.domain.entity.WaterResource;
import com.localaid.api.domain.enums.ResourceStatus;
import com.localaid.api.dto.provider.CreateWaterResourceRequest;
import com.localaid.api.dto.provider.UpdateWaterResourceRequest;
import com.localaid.api.dto.provider.WaterResourceResponse;
import com.localaid.api.exception.ApiException;
import com.localaid.api.repository.UserRepository;
import com.localaid.api.repository.WaterResourceRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class WaterResourceService {

    private final WaterResourceRepository resourceRepository;
    private final UserRepository userRepository;

    public WaterResourceService(WaterResourceRepository resourceRepository, UserRepository userRepository) {
        this.resourceRepository = resourceRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public WaterResourceResponse createResource(Long providerId, CreateWaterResourceRequest request) {
        User provider = userRepository.findById(providerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Provider account not found"));

        int available = request.availableLiters() != null
                ? request.availableLiters()
                : request.totalCapacityLiters();

        if (available > request.totalCapacityLiters()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Available liters cannot exceed total capacity");
        }

        WaterResource resource = new WaterResource();
        resource.setProvider(provider);
        resource.setName(request.name().trim());
        resource.setResourceType(request.resourceType());
        resource.setLatitude(request.latitude());
        resource.setLongitude(request.longitude());
        resource.setTotalCapacityLiters(request.totalCapacityLiters());
        resource.setAvailableLiters(available);
        resource.setSafetyVerified(request.safetyVerified() == null || request.safetyVerified());
        resource.setStatus(available == 0 ? ResourceStatus.UNAVAILABLE : ResourceStatus.AVAILABLE);
        resource.setAvailableUntil(request.availableUntil());

        return toResponse(resourceRepository.save(resource));
    }

    @Transactional(readOnly = true)
    public List<WaterResourceResponse> getProviderResources(Long providerId) {
        return resourceRepository.findByProviderIdOrderByCreatedAtDesc(providerId).stream()
                .map(WaterResourceService::toResponse)
                .toList();
    }

    @Transactional
    public WaterResourceResponse updateResource(Long providerId, Long resourceId, UpdateWaterResourceRequest request) {
        WaterResource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Water resource not found"));

        if (!resource.getProvider().getId().equals(providerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not own this water resource");
        }

        if (request.availableLiters() != null) {
            if (request.availableLiters() > resource.getTotalCapacityLiters()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Available liters cannot exceed total capacity");
            }
            resource.setAvailableLiters(request.availableLiters());
        }

        if (request.safetyVerified() != null) {
            resource.setSafetyVerified(request.safetyVerified());
        }
        if (request.latitude() != null) {
            resource.setLatitude(request.latitude());
        }
        if (request.longitude() != null) {
            resource.setLongitude(request.longitude());
        }
        if (request.availableUntil() != null) {
            resource.setAvailableUntil(request.availableUntil());
        }

        if (request.status() != null) {
            if (request.status() == ResourceStatus.AVAILABLE && resource.getAvailableLiters() == 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Cannot mark resource AVAILABLE when available liters is 0");
            }
            resource.setStatus(request.status());
        } else if (resource.getAvailableLiters() == 0) {
            resource.setStatus(ResourceStatus.UNAVAILABLE);
        }

        return toResponse(resourceRepository.save(resource));
    }

    public static WaterResourceResponse toResponse(WaterResource resource) {
        return new WaterResourceResponse(
                resource.getId(),
                resource.getProvider().getId(),
                resource.getProvider().getName(),
                resource.getName(),
                resource.getResourceType(),
                resource.getLatitude(),
                resource.getLongitude(),
                resource.getTotalCapacityLiters(),
                resource.getAvailableLiters(),
                resource.isSafetyVerified(),
                resource.getStatus(),
                resource.getAvailableUntil(),
                resource.getUpdatedAt()
        );
    }
}
