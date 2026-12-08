package com.localaid.api.service;

import com.localaid.api.domain.entity.Incident;
import com.localaid.api.domain.entity.ResidentReport;
import com.localaid.api.domain.enums.*;
import com.localaid.api.dto.admin.IncidentDetailResponse;
import com.localaid.api.dto.admin.IncidentSummaryResponse;
import com.localaid.api.dto.admin.VerifyIncidentRequest;
import com.localaid.api.dto.provider.WaterResourceResponse;
import com.localaid.api.dto.resident.ResidentReportResponse;
import com.localaid.api.exception.ApiException;
import com.localaid.api.repository.IncidentRepository;
import com.localaid.api.repository.ResidentReportRepository;
import com.localaid.api.repository.WaterResourceRepository;
import com.localaid.api.service.intake.DeterministicIntakeAnalyzer;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class IncidentAdminService {

    private final IncidentRepository incidentRepository;
    private final ResidentReportRepository reportRepository;
    private final WaterResourceRepository resourceRepository;

    public IncidentAdminService(
            IncidentRepository incidentRepository,
            ResidentReportRepository reportRepository,
            WaterResourceRepository resourceRepository
    ) {
        this.incidentRepository = incidentRepository;
        this.reportRepository = reportRepository;
        this.resourceRepository = resourceRepository;
    }

    @Transactional(readOnly = true)
    public List<IncidentSummaryResponse> listIncidents(IncidentStatus status, VerificationStatus verificationStatus) {
        Map<Long, Long> reportCounts = loadReportCountMap();
        return incidentRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .filter(i -> status == null || i.getStatus() == status)
                .filter(i -> verificationStatus == null || i.getVerificationStatus() == verificationStatus)
                .map(i -> toSummary(i, reportCounts.getOrDefault(i.getId(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public IncidentDetailResponse getIncidentDetail(Long incidentId) {
        Incident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Incident not found"));
        List<ResidentReportResponse> reports = reportRepository.findByIncidentIdOrderByCreatedAtAsc(incidentId)
                .stream()
                .map(ReportService::toResponse)
                .toList();
        return new IncidentDetailResponse(toSummary(incident, reports.size()), reports);
    }

    @Transactional
    public IncidentSummaryResponse verifyIncident(Long incidentId, VerifyIncidentRequest request) {
        Incident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Incident not found"));

        incident.setVerificationStatus(request.verificationStatus());
        if (request.verificationStatus() == VerificationStatus.VERIFIED) {
            incident.setRequiresHumanVerification(false);
        } else if (request.verificationStatus() == VerificationStatus.FLAGGED_SAFETY_HOLD) {
            incident.setRequiresHumanVerification(true);
        } else if (request.verificationStatus() == VerificationStatus.DISMISSED) {
            incident.setRequiresHumanVerification(false);
            incident.setStatus(IncidentStatus.RESOLVED);
            List<ResidentReport> linkedReports = reportRepository.findByIncidentIdOrderByCreatedAtAsc(incidentId);
            linkedReports.forEach(r -> r.setStatus(ReportStatus.DISMISSED));
            reportRepository.saveAll(linkedReports);
        }

        if (request.severity() != null) {
            incident.setSeverity(request.severity());
        }
        if (request.estimatedDemandLiters() != null) {
            incident.setEstimatedDemandLiters(request.estimatedDemandLiters());
        }

        Incident saved = incidentRepository.save(incident);
        long count = reportRepository.findByIncidentIdOrderByCreatedAtAsc(incidentId).size();
        return toSummary(saved, count);
    }

    @Transactional
    public ResidentReportResponse linkReportToIncident(Long reportId, Long targetIncidentId) {
        ResidentReport report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Resident report not found"));
        Incident target = incidentRepository.findById(targetIncidentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Target incident not found"));

        Incident previousIncident = report.getIncident();
        if (previousIncident != null && previousIncident.getId().equals(targetIncidentId)) {
            return ReportService.toResponse(report);
        }

        report.setIncident(target);
        report.setDuplicate(true);
        report.setStatus(ReportStatus.LINKED);
        ResidentReport savedReport = reportRepository.save(report);

        recalculateIncidentAggregates(target);
        incidentRepository.save(target);

        if (previousIncident != null) {
            recalculateIncidentAggregates(previousIncident);
            incidentRepository.save(previousIncident);
        }

        return ReportService.toResponse(savedReport);
    }

    @Transactional(readOnly = true)
    public List<ResidentReportResponse> listAllReports() {
        return reportRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(ReportService::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<WaterResourceResponse> listAllResources() {
        return resourceRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(WaterResourceService::toResponse)
                .toList();
    }

    private void recalculateIncidentAggregates(Incident incident) {
        List<ResidentReport> reports = reportRepository.findByIncidentIdOrderByCreatedAtAsc(incident.getId());
        if (reports.isEmpty()) {
            return;
        }
        int totalAffected = reports.stream().mapToInt(ResidentReport::getAffectedPeople).sum();
        Severity maxSev = reports.stream()
                .map(ResidentReport::getSeverity)
                .reduce(Severity.LOW, ReportService::maxSeverity);
        boolean hasContamination = reports.stream()
                .anyMatch(r -> r.getDisruptionType() == DisruptionType.CONTAMINATION);

        incident.setEstimatedAffectedPeople(totalAffected);
        incident.setSeverity(ReportService.maxSeverity(incident.getSeverity(), maxSev));
        incident.setEstimatedDemandLiters(
                DeterministicIntakeAnalyzer.computeDemandLiters(totalAffected, incident.getSeverity())
        );

        if (hasContamination && incident.getVerificationStatus() != VerificationStatus.VERIFIED) {
            incident.setPrimaryType(DisruptionType.CONTAMINATION);
            incident.setRequiresHumanVerification(true);
            incident.setVerificationStatus(VerificationStatus.FLAGGED_SAFETY_HOLD);
        }
    }

    private Map<Long, Long> loadReportCountMap() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : reportRepository.countReportsByIncident()) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    public static IncidentSummaryResponse toSummary(Incident incident, long reportCount) {
        int remaining = Math.max(0, incident.getEstimatedDemandLiters() - incident.getAllocatedLiters());
        return new IncidentSummaryResponse(
                incident.getId(),
                incident.getTitle(),
                incident.getLatitude(),
                incident.getLongitude(),
                incident.getPrimaryType(),
                incident.getSeverity(),
                incident.getEstimatedAffectedPeople(),
                incident.getEstimatedDemandLiters(),
                incident.getAllocatedLiters(),
                remaining,
                incident.isRequiresHumanVerification(),
                incident.getVerificationStatus(),
                incident.getStatus(),
                reportCount,
                incident.getCreatedAt(),
                incident.getUpdatedAt()
        );
    }
}
