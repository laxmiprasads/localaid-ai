package com.localaid.api.service;

import com.localaid.api.domain.entity.*;
import com.localaid.api.domain.enums.*;
import com.localaid.api.dto.admin.AllocationViewResponse;
import com.localaid.api.dto.admin.ApproveRecommendationRequest;
import com.localaid.api.dto.admin.CoordinationPlanResponse;
import com.localaid.api.dto.admin.RecommendationViewResponse;
import com.localaid.api.exception.ApiException;
import com.localaid.api.repository.*;
import com.localaid.api.service.ai.AiServiceClient;
import com.localaid.api.service.ai.AiServiceDtos;
import com.localaid.api.service.ai.HeuristicCoordinationFallback;
import com.localaid.api.util.GeoUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Service
public class CoordinationService {

    private static final double MAX_RADIUS_KM = 50.0;
    private static final String LINE_SEPARATOR = "\n";

    private final IncidentRepository incidentRepository;
    private final ResidentReportRepository reportRepository;
    private final WaterResourceRepository resourceRepository;
    private final AllocationRecommendationRepository recommendationRepository;
    private final AllocationBatchRepository batchRepository;
    private final AllocationRepository allocationRepository;
    private final UserRepository userRepository;
    private final AiServiceClient aiServiceClient;
    private final HeuristicCoordinationFallback heuristicFallback;

    public CoordinationService(
            IncidentRepository incidentRepository,
            ResidentReportRepository reportRepository,
            WaterResourceRepository resourceRepository,
            AllocationRecommendationRepository recommendationRepository,
            AllocationBatchRepository batchRepository,
            AllocationRepository allocationRepository,
            UserRepository userRepository,
            AiServiceClient aiServiceClient,
            HeuristicCoordinationFallback heuristicFallback
    ) {
        this.incidentRepository = incidentRepository;
        this.reportRepository = reportRepository;
        this.resourceRepository = resourceRepository;
        this.recommendationRepository = recommendationRepository;
        this.batchRepository = batchRepository;
        this.allocationRepository = allocationRepository;
        this.userRepository = userRepository;
        this.aiServiceClient = aiServiceClient;
        this.heuristicFallback = heuristicFallback;
    }

    @Transactional
    public CoordinationPlanResponse generatePlan(Long adminId) {
        User admin = userRepository.findById(adminId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Admin user not found"));

        List<Incident> activeIncidents = incidentRepository
                .findByStatusInOrderByCreatedAtDesc(List.of(IncidentStatus.OPEN, IncidentStatus.PARTIALLY_ALLOCATED))
                .stream()
                .filter(i -> i.getVerificationStatus() != VerificationStatus.DISMISSED)
                .filter(i -> i.getEstimatedDemandLiters() - i.getAllocatedLiters() > 0)
                .toList();

        if (activeIncidents.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "No open incidents with remaining water demand");
        }

        List<WaterResource> availableResources = resourceRepository
                .findByStatusInOrderByCreatedAtDesc(List.of(ResourceStatus.AVAILABLE, ResourceStatus.LOW_STOCK))
                .stream()
                .filter(r -> r.getAvailableLiters() > 0)
                .toList();

        if (availableResources.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "No available water resources with remaining capacity");
        }

        // Mark older pending recommendations as SUPERSEDED so admins only act on the latest plan
        List<AllocationRecommendation> stalePending = recommendationRepository
                .findByStatusOrderByCreatedAtDesc(RecommendationStatus.PENDING);
        if (!stalePending.isEmpty()) {
            Instant now = Instant.now();
            for (AllocationRecommendation oldRec : stalePending) {
                oldRec.setStatus(RecommendationStatus.SUPERSEDED);
                oldRec.setReviewedBy(admin);
                oldRec.setReviewedAt(now);
            }
            recommendationRepository.saveAll(stalePending);
        }

        Map<Long, Long> reportCountMap = loadReportCountMap();
        AiServiceDtos.CoordinationPlanPayload aiPayload = new AiServiceDtos.CoordinationPlanPayload(
                activeIncidents.stream().map(i -> new AiServiceDtos.IncidentPayload(
                        i.getId(),
                        i.getTitle(),
                        i.getLatitude().doubleValue(),
                        i.getLongitude().doubleValue(),
                        i.getPrimaryType(),
                        i.getSeverity(),
                        i.getEstimatedAffectedPeople(),
                        Math.max(0, i.getEstimatedDemandLiters() - i.getAllocatedLiters()),
                        i.isRequiresHumanVerification(),
                        i.getVerificationStatus().name(),
                        reportCountMap.getOrDefault(i.getId(), 1L)
                )).toList(),
                availableResources.stream().map(r -> new AiServiceDtos.ResourcePayload(
                        r.getId(),
                        r.getName(),
                        r.getResourceType(),
                        r.getLatitude().doubleValue(),
                        r.getLongitude().doubleValue(),
                        r.getAvailableLiters(),
                        r.isSafetyVerified(),
                        r.getStatus().name()
                )).toList(),
                MAX_RADIUS_KM
        );

        AiServiceDtos.CoordinationPlanResultPayload aiResult = aiServiceClient.planCoordination(aiPayload)
                .orElseGet(() -> heuristicFallback.buildFallbackPlan(activeIncidents, availableResources));

        String batchId = UUID.randomUUID().toString();
        AllocationBatch batch = new AllocationBatch();
        batch.setBatchId(batchId);
        batch.setExecutiveSummary(aiResult.executiveSummary());
        batch.setDispatchSequenceNotes(joinLines(aiResult.dispatchSequenceNotes()));
        batch.setShortfallAlerts(joinLines(aiResult.shortfallAlerts()));
        batch.setSafetyNotices(joinLines(aiResult.safetyNotices()));
        batch.setAgentTrace(joinTrace(aiResult.agentTrace()));
        batch.setSourceMode(aiResult.sourceMode());
        batch.setCreatedBy(admin);
        AllocationBatch savedBatch = batchRepository.save(batch);

        Map<Long, Incident> incidentMap = new HashMap<>();
        activeIncidents.forEach(i -> incidentMap.put(i.getId(), i));

        Map<Long, WaterResource> resourceMap = new HashMap<>();
        availableResources.forEach(r -> resourceMap.put(r.getId(), r));

        List<AllocationRecommendation> savedRecommendations = persistValidatedRecommendations(
                batchId, aiResult, incidentMap, resourceMap
        );

        return toPlanResponse(savedBatch, savedRecommendations);
    }

    @Transactional(readOnly = true)
    public CoordinationPlanResponse getLatestPlan() {
        Optional<AllocationBatch> latestOpt = batchRepository.findTopByOrderByCreatedAtDesc();
        if (latestOpt.isEmpty()) {
            return new CoordinationPlanResponse(
                    null,
                    "No AI allocation plan generated yet.",
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    RecommendationSourceMode.GEMINI_LANGGRAPH,
                    null,
                    List.of()
            );
        }
        AllocationBatch batch = latestOpt.get();
        List<AllocationRecommendation> recs = recommendationRepository
                .findByBatchIdOrderByPriorityScoreDesc(batch.getBatchId());
        return toPlanResponse(batch, recs);
    }

    @Transactional
    public AllocationViewResponse approveRecommendation(
            Long adminId,
            Long recommendationId,
            ApproveRecommendationRequest overrideRequest
    ) {
        User admin = userRepository.findById(adminId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Admin user not found"));

        AllocationRecommendation rec = recommendationRepository.findById(recommendationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recommendation not found"));

        if (rec.getStatus() != RecommendationStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Recommendation #" + recommendationId + " cannot be approved because its status is " + rec.getStatus()
            );
        }

        // Lock resource first, then incident (consistent lock ordering avoids deadlocks)
        WaterResource resource = resourceRepository.findByIdForUpdate(rec.getResource().getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Water resource not found"));
        Incident incident = incidentRepository.findByIdForUpdate(rec.getIncident().getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Incident not found"));

        // Enforce human safety verification guardrail
        if (incident.isRequiresHumanVerification()
                || incident.getVerificationStatus() == VerificationStatus.FLAGGED_SAFETY_HOLD) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Incident #" + incident.getId() + " requires human safety verification before allocation approval"
            );
        }

        if (incident.getVerificationStatus() == VerificationStatus.DISMISSED
                || incident.getStatus() == IncidentStatus.RESOLVED
                || incident.getStatus() == IncidentStatus.ALLOCATED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Incident #" + incident.getId() + " is already " + incident.getStatus()
            );
        }

        if (incident.getPrimaryType() == DisruptionType.CONTAMINATION
                && (!resource.isSafetyVerified() || resource.getResourceType() == ResourceType.BOREHOLE)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Unverified or borehole sources cannot be allocated to a contamination incident"
            );
        }

        if ((resource.getStatus() != ResourceStatus.AVAILABLE && resource.getStatus() != ResourceStatus.LOW_STOCK)
                || resource.getAvailableLiters() <= 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Resource #" + resource.getId() + " is no longer available"
            );
        }

        int requestedLiters = (overrideRequest != null && overrideRequest.allocatedLiters() != null)
                ? overrideRequest.allocatedLiters()
                : rec.getRecommendedLiters();

        int remainingDemand = Math.max(0, incident.getEstimatedDemandLiters() - incident.getAllocatedLiters());
        if (requestedLiters > resource.getAvailableLiters()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Insufficient live capacity: resource has " + resource.getAvailableLiters() + " L remaining"
            );
        }
        if (requestedLiters > remainingDemand) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Requested allocation (" + requestedLiters + " L) exceeds remaining incident demand (" + remainingDemand + " L)"
            );
        }

        // Under scarce resource capacity, enforce approving higher-priority tasks first
        enforceHigherPriorityFirstOnScarceResource(rec, resource, incident);

        // Commit inventory deduction and incident fulfillment
        int newAvailableLiters = resource.getAvailableLiters() - requestedLiters;
        resource.setAvailableLiters(newAvailableLiters);
        if (newAvailableLiters == 0) {
            resource.setStatus(ResourceStatus.DISPATCHED);
        } else if (newAvailableLiters * 5 <= resource.getTotalCapacityLiters()) {
            resource.setStatus(ResourceStatus.LOW_STOCK);
        }
        resourceRepository.save(resource);

        int newAllocatedLiters = incident.getAllocatedLiters() + requestedLiters;
        incident.setAllocatedLiters(newAllocatedLiters);
        if (newAllocatedLiters >= incident.getEstimatedDemandLiters()) {
            incident.setStatus(IncidentStatus.ALLOCATED);
        } else {
            incident.setStatus(IncidentStatus.PARTIALLY_ALLOCATED);
        }
        incidentRepository.save(incident);

        Instant now = Instant.now();
        rec.setStatus(RecommendationStatus.APPROVED);
        rec.setReviewedBy(admin);
        rec.setReviewedAt(now);
        recommendationRepository.save(rec);

        Allocation allocation = new Allocation();
        allocation.setRecommendation(rec);
        allocation.setIncident(incident);
        allocation.setResource(resource);
        allocation.setAllocatedLiters(requestedLiters);
        allocation.setDispatchStatus(DispatchStatus.APPROVED);
        allocation.setApprovedBy(admin);
        Allocation savedAllocation = allocationRepository.save(allocation);

        // Supersede conflicting PENDING recommendations in the same batch (and any remaining pending)
        supersedeConflictingRecommendations(rec.getId(), incident, resource, admin, now);

        return toAllocationView(savedAllocation);
    }

    @Transactional
    public RecommendationViewResponse rejectRecommendation(Long adminId, Long recommendationId) {
        User admin = userRepository.findById(adminId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Admin user not found"));
        AllocationRecommendation rec = recommendationRepository.findById(recommendationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recommendation not found"));

        if (rec.getStatus() != RecommendationStatus.PENDING) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Recommendation #" + recommendationId + " cannot be rejected because its status is " + rec.getStatus()
            );
        }

        rec.setStatus(RecommendationStatus.REJECTED);
        rec.setReviewedBy(admin);
        rec.setReviewedAt(Instant.now());
        return toRecommendationView(recommendationRepository.save(rec));
    }

    @Transactional(readOnly = true)
    public List<AllocationViewResponse> listAllocations() {
        return allocationRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(CoordinationService::toAllocationView)
                .toList();
    }

    @Transactional
    public AllocationViewResponse updateDispatchStatus(Long allocationId, DispatchStatus dispatchStatus) {
        Allocation allocation = allocationRepository.findById(allocationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Allocation not found"));
        allocation.setDispatchStatus(dispatchStatus);
        Allocation saved = allocationRepository.save(allocation);

        if (dispatchStatus == DispatchStatus.DELIVERED) {
            Incident incident = saved.getIncident();
            if (incident.getAllocatedLiters() >= incident.getEstimatedDemandLiters()) {
                incident.setStatus(IncidentStatus.RESOLVED);
                incidentRepository.save(incident);
            }
        }
        return toAllocationView(saved);
    }

    private void enforceHigherPriorityFirstOnScarceResource(
            AllocationRecommendation targetRec,
            WaterResource resource,
            Incident targetIncident
    ) {
        List<AllocationRecommendation> sameBatchPending = recommendationRepository
                .findByBatchIdOrderByPriorityScoreDesc(targetRec.getBatchId())
                .stream()
                .filter(r -> r.getStatus() == RecommendationStatus.PENDING)
                .filter(r -> r.getResource().getId().equals(resource.getId()))
                .toList();

        int totalPendingForResource = sameBatchPending.stream()
                .mapToInt(AllocationRecommendation::getRecommendedLiters)
                .sum();

        if (resource.getAvailableLiters() >= totalPendingForResource) {
            return;
        }

        for (AllocationRecommendation other : sameBatchPending) {
            if (other.getId().equals(targetRec.getId())) {
                continue;
            }
            Incident otherInc = other.getIncident();
            if (otherInc.isRequiresHumanVerification()
                    || otherInc.getVerificationStatus() == VerificationStatus.FLAGGED_SAFETY_HOLD) {
                continue;
            }
            boolean higherSeverity = otherInc.getSeverity().ordinal() > targetIncident.getSeverity().ordinal();
            boolean sameSeverityHigherScore = otherInc.getSeverity() == targetIncident.getSeverity()
                    && other.getPriorityScore().compareTo(targetRec.getPriorityScore()) > 0;
            if (higherSeverity || sameSeverityHigherScore) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Limited water availability: approve or reject higher-priority Incident #"
                                + otherInc.getId() + " before approving lower-priority Incident #" + targetIncident.getId()
                );
            }
        }
    }

    private void supersedeConflictingRecommendations(
            Long approvedRecId,
            Incident updatedIncident,
            WaterResource updatedResource,
            User admin,
            Instant now
    ) {
        int remainingDemand = Math.max(0, updatedIncident.getEstimatedDemandLiters() - updatedIncident.getAllocatedLiters());
        List<AllocationRecommendation> pending = recommendationRepository
                .findByStatusOrderByCreatedAtDesc(RecommendationStatus.PENDING);

        List<AllocationRecommendation> toSupersede = new ArrayList<>();
        for (AllocationRecommendation other : pending) {
            if (other.getId().equals(approvedRecId)) {
                continue;
            }
            boolean incidentAlreadyFulfilled = other.getIncident().getId().equals(updatedIncident.getId())
                    && (remainingDemand == 0 || other.getRecommendedLiters() > remainingDemand);
            boolean resourceInsufficient = other.getResource().getId().equals(updatedResource.getId())
                    && (updatedResource.getAvailableLiters() <= 0
                    || other.getRecommendedLiters() > updatedResource.getAvailableLiters());

            if (incidentAlreadyFulfilled || resourceInsufficient) {
                other.setStatus(RecommendationStatus.SUPERSEDED);
                other.setReviewedBy(admin);
                other.setReviewedAt(now);
                toSupersede.add(other);
            }
        }
        if (!toSupersede.isEmpty()) {
            recommendationRepository.saveAll(toSupersede);
        }
    }

    private List<AllocationRecommendation> persistValidatedRecommendations(
            String batchId,
            AiServiceDtos.CoordinationPlanResultPayload aiResult,
            Map<Long, Incident> incidentMap,
            Map<Long, WaterResource> resourceMap
    ) {
        Map<Long, Integer> remainingDemand = new HashMap<>();
        incidentMap.forEach((id, inc) -> remainingDemand.put(
                id, Math.max(0, inc.getEstimatedDemandLiters() - inc.getAllocatedLiters())
        ));
        Map<Long, Integer> remainingSupply = new HashMap<>();
        resourceMap.forEach((id, res) -> remainingSupply.put(id, res.getAvailableLiters()));

        List<AllocationRecommendation> toSave = new ArrayList<>();
        Set<String> seenPairs = new HashSet<>();

        for (AiServiceDtos.RecommendationProposalPayload prop : aiResult.recommendations()) {
            Incident inc = incidentMap.get(prop.incidentId());
            WaterResource res = resourceMap.get(prop.resourceId());
            if (inc == null || res == null) {
                continue;
            }
            String pairKey = inc.getId() + ":" + res.getId();
            if (!seenPairs.add(pairKey)) {
                continue;
            }
            if (HeuristicCoordinationFallback.isContaminationSensitive(inc)
                    && (!res.isSafetyVerified() || res.getResourceType() == ResourceType.BOREHOLE)) {
                continue;
            }

            int incRem = remainingDemand.getOrDefault(inc.getId(), 0);
            int resRem = remainingSupply.getOrDefault(res.getId(), 0);
            int clamped = Math.min(prop.recommendedLiters(), Math.min(incRem, resRem));
            if (clamped <= 0) {
                continue;
            }

            remainingDemand.put(inc.getId(), incRem - clamped);
            remainingSupply.put(res.getId(), resRem - clamped);

            double dist = GeoUtils.haversineKm(inc.getLatitude(), inc.getLongitude(), res.getLatitude(), res.getLongitude());

            AllocationRecommendation rec = new AllocationRecommendation();
            rec.setBatchId(batchId);
            rec.setIncident(inc);
            rec.setResource(res);
            rec.setRecommendedLiters(clamped);
            rec.setDistanceKm(BigDecimal.valueOf(Math.round(dist * 1000.0) / 1000.0));
            rec.setPriorityScore(BigDecimal.valueOf(Math.min(100.0, Math.max(0.0, prop.priorityScore()))));
            rec.setAiReasoning(prop.aiReasoning());
            rec.setSafetyFlags(
                    HeuristicCoordinationFallback.isContaminationSensitive(inc)
                            ? "HUMAN_SAFETY_VERIFICATION_REQUIRED"
                            : prop.safetyFlags()
            );
            rec.setSourceMode(aiResult.sourceMode());
            rec.setStatus(RecommendationStatus.PENDING);
            toSave.add(rec);
        }

        return recommendationRepository.saveAll(toSave);
    }

    private Map<Long, Long> loadReportCountMap() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : reportRepository.countReportsByIncident()) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    private static String joinLines(List<String> items) {
        if (items == null || items.isEmpty()) return null;
        return String.join(LINE_SEPARATOR, items);
    }

    private static List<String> splitLines(String text) {
        if (text == null || text.isBlank()) return List.of();
        return Arrays.stream(text.split("\\R"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static String joinTrace(List<String> trace) {
        if (trace == null || trace.isEmpty()) return null;
        String joined = String.join(" -> ", trace);
        return joined.length() > 500 ? joined.substring(0, 500) : joined;
    }

    private static List<String> splitTrace(String trace) {
        if (trace == null || trace.isBlank()) return List.of();
        return Arrays.stream(trace.split("->"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private CoordinationPlanResponse toPlanResponse(
            AllocationBatch batch,
            List<AllocationRecommendation> recs
    ) {
        return new CoordinationPlanResponse(
                batch.getBatchId(),
                batch.getExecutiveSummary(),
                splitLines(batch.getDispatchSequenceNotes()),
                splitLines(batch.getShortfallAlerts()),
                splitLines(batch.getSafetyNotices()),
                splitTrace(batch.getAgentTrace()),
                batch.getSourceMode(),
                batch.getCreatedAt(),
                recs.stream().map(CoordinationService::toRecommendationView).toList()
        );
    }

    public static RecommendationViewResponse toRecommendationView(AllocationRecommendation rec) {
        Incident inc = rec.getIncident();
        WaterResource res = rec.getResource();
        return new RecommendationViewResponse(
                rec.getId(),
                rec.getBatchId(),
                inc.getId(),
                inc.getTitle(),
                inc.getSeverity(),
                inc.getLatitude(),
                inc.getLongitude(),
                inc.isRequiresHumanVerification(),
                res.getId(),
                res.getName(),
                res.getLatitude(),
                res.getLongitude(),
                res.getAvailableLiters(),
                rec.getRecommendedLiters(),
                rec.getDistanceKm(),
                rec.getPriorityScore(),
                rec.getAiReasoning(),
                rec.getSafetyFlags(),
                rec.getSourceMode(),
                rec.getStatus(),
                rec.getCreatedAt(),
                rec.getReviewedAt()
        );
    }

    public static AllocationViewResponse toAllocationView(Allocation alloc) {
        Incident inc = alloc.getIncident();
        WaterResource res = alloc.getResource();
        return new AllocationViewResponse(
                alloc.getId(),
                alloc.getRecommendation() != null ? alloc.getRecommendation().getId() : null,
                inc.getId(),
                inc.getTitle(),
                inc.getLatitude(),
                inc.getLongitude(),
                res.getId(),
                res.getName(),
                res.getLatitude(),
                res.getLongitude(),
                alloc.getAllocatedLiters(),
                alloc.getDispatchStatus(),
                alloc.getApprovedBy().getName(),
                alloc.getCreatedAt()
        );
    }
}
