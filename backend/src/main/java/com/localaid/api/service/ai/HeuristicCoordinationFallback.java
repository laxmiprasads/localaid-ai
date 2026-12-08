package com.localaid.api.service.ai;

import com.localaid.api.domain.entity.Incident;
import com.localaid.api.domain.entity.WaterResource;
import com.localaid.api.domain.enums.DisruptionType;
import com.localaid.api.domain.enums.RecommendationSourceMode;
import com.localaid.api.domain.enums.ResourceType;
import com.localaid.api.domain.enums.VerificationStatus;
import com.localaid.api.util.GeoUtils;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class HeuristicCoordinationFallback {

    private static final double MAX_RADIUS_KM = 50.0;

    public AiServiceDtos.CoordinationPlanResultPayload buildFallbackPlan(
            List<Incident> incidents,
            List<WaterResource> resources
    ) {
        record Candidate(Incident incident, WaterResource resource, double distanceKm, double score) {}

        List<Candidate> candidates = new ArrayList<>();
        for (Incident inc : incidents) {
            boolean sensitive = isContaminationSensitive(inc);
            for (WaterResource res : resources) {
                if (sensitive && (!res.isSafetyVerified() || res.getResourceType() == ResourceType.BOREHOLE)) {
                    continue;
                }
                double dist = GeoUtils.haversineKm(inc.getLatitude(), inc.getLongitude(), res.getLatitude(), res.getLongitude());
                if (dist > MAX_RADIUS_KM) {
                    continue;
                }
                double score = scoreCandidate(inc, res, dist, sensitive);
                candidates.add(new Candidate(inc, res, Math.round(dist * 1000.0) / 1000.0, score));
            }
        }

        candidates.sort(Comparator.comparingDouble(Candidate::score).reversed()
                .thenComparingDouble(Candidate::distanceKm));

        Map<Long, Integer> remainingDemand = new HashMap<>();
        for (Incident inc : incidents) {
            remainingDemand.put(inc.getId(), Math.max(0, inc.getEstimatedDemandLiters() - inc.getAllocatedLiters()));
        }

        Map<Long, Integer> remainingSupply = new HashMap<>();
        for (WaterResource res : resources) {
            remainingSupply.put(res.getId(), Math.max(0, res.getAvailableLiters()));
        }

        List<AiServiceDtos.RecommendationProposalPayload> proposals = new ArrayList<>();
        for (Candidate c : candidates) {
            int incRem = remainingDemand.getOrDefault(c.incident().getId(), 0);
            int resRem = remainingSupply.getOrDefault(c.resource().getId(), 0);
            int alloc = Math.min(incRem, resRem);
            if (alloc <= 0) {
                continue;
            }
            remainingDemand.put(c.incident().getId(), incRem - alloc);
            remainingSupply.put(c.resource().getId(), resRem - alloc);

            boolean sensitive = isContaminationSensitive(c.incident());
            proposals.add(new AiServiceDtos.RecommendationProposalPayload(
                    c.incident().getId(),
                    c.resource().getId(),
                    alloc,
                    c.distanceKm(),
                    c.score(),
                    String.format(
                            "Heuristic fallback: %s (%s) %.2f km away covers %d L for %s incident #%d.",
                            c.resource().getName(),
                            c.resource().getResourceType(),
                            c.distanceKm(),
                            alloc,
                            c.incident().getSeverity(),
                            c.incident().getId()
                    ),
                    sensitive ? "HUMAN_SAFETY_VERIFICATION_REQUIRED" : null
            ));
        }

        List<String> shortfalls = new ArrayList<>();
        List<String> safetyNotices = new ArrayList<>();
        for (Incident inc : incidents) {
            int left = remainingDemand.getOrDefault(inc.getId(), 0);
            if (left > 0) {
                shortfalls.add("Incident #" + inc.getId() + " (" + inc.getTitle() + "): " + left + " L shortfall remains.");
            }
            if (isContaminationSensitive(inc)) {
                safetyNotices.add("Incident #" + inc.getId()
                        + " requires Administrator human safety verification before dispatch; AI never certifies water potability.");
            }
        }

        List<String> dispatchNotes = proposals.stream()
                .map(p -> String.format("Dispatch %d L from Resource #%d to Incident #%d (%.2f km).",
                        p.recommendedLiters(), p.resourceId(), p.incidentId(), p.distanceKm()))
                .toList();

        String summary = String.format(
                "Generated %d heuristic allocation recommendation(s) across %d open incident(s).",
                proposals.size(), incidents.size()
        );

        return new AiServiceDtos.CoordinationPlanResultPayload(
                proposals,
                summary,
                dispatchNotes,
                shortfalls,
                safetyNotices,
                List.of(
                        "Resource Discovery Agent (Local Fallback)",
                        "Resource Matching Agent (Local Fallback)",
                        "Coordination Agent (Local Fallback)"
                ),
                RecommendationSourceMode.HEURISTIC_FALLBACK
        );
    }

    public static boolean isContaminationSensitive(Incident inc) {
        return inc.getPrimaryType() == DisruptionType.CONTAMINATION
                || inc.isRequiresHumanVerification()
                || inc.getVerificationStatus() == VerificationStatus.FLAGGED_SAFETY_HOLD;
    }

    private double scoreCandidate(Incident inc, WaterResource res, double distanceKm, boolean sensitive) {
        double sev = (inc.getSeverity().ordinal() + 1) * 18.0;
        double prox = Math.max(0.0, 20.0 - Math.min(distanceKm, 20.0));
        double bonus = res.isSafetyVerified() ? 8.0 : 0.0;
        if (sensitive && res.getResourceType() == ResourceType.BOTTLED_DEPOT) {
            bonus = 10.0;
        }
        return Math.round(Math.min(100.0, sev + prox + bonus) * 100.0) / 100.0;
    }
}
