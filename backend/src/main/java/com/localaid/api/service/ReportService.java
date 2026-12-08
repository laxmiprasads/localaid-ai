package com.localaid.api.service;

import com.localaid.api.domain.entity.Incident;
import com.localaid.api.domain.entity.ResidentReport;
import com.localaid.api.domain.entity.User;
import com.localaid.api.domain.entity.WaterResource;
import com.localaid.api.domain.enums.*;
import com.localaid.api.dto.resident.CreateReportRequest;
import com.localaid.api.dto.resident.NearbyResourceResponse;
import com.localaid.api.dto.resident.ResidentReportResponse;
import com.localaid.api.exception.ApiException;
import com.localaid.api.repository.IncidentRepository;
import com.localaid.api.repository.ResidentReportRepository;
import com.localaid.api.repository.UserRepository;
import com.localaid.api.repository.WaterResourceRepository;
import com.localaid.api.service.intake.DeterministicIntakeAnalyzer;
import com.localaid.api.service.intake.IncidentIntakeAnalyzer;
import com.localaid.api.util.GeoUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

@Service
public class ReportService {

    private static final double CANDIDATE_SEARCH_RADIUS_KM = 1.5;

    private final ResidentReportRepository reportRepository;
    private final IncidentRepository incidentRepository;
    private final WaterResourceRepository resourceRepository;
    private final UserRepository userRepository;
    private final IncidentIntakeAnalyzer intakeAnalyzer;

    public ReportService(
            ResidentReportRepository reportRepository,
            IncidentRepository incidentRepository,
            WaterResourceRepository resourceRepository,
            UserRepository userRepository,
            IncidentIntakeAnalyzer intakeAnalyzer
    ) {
        this.reportRepository = reportRepository;
        this.incidentRepository = incidentRepository;
        this.resourceRepository = resourceRepository;
        this.userRepository = userRepository;
        this.intakeAnalyzer = intakeAnalyzer;
    }

    @Transactional
    public ResidentReportResponse submitReport(Long residentId, CreateReportRequest request) {
        User resident = userRepository.findById(residentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Resident account not found"));

        List<Incident> activeIncidents = incidentRepository.findByStatusInOrderByCreatedAtDesc(
                List.of(IncidentStatus.OPEN, IncidentStatus.PARTIALLY_ALLOCATED)
        );

        List<IncidentIntakeAnalyzer.IncidentCandidate> nearbyCandidates = activeIncidents.stream()
                .filter(i -> i.getVerificationStatus() != VerificationStatus.DISMISSED)
                .map(i -> {
                    double dist = GeoUtils.haversineKm(
                            request.latitude(), request.longitude(), i.getLatitude(), i.getLongitude());
                    return new IncidentIntakeAnalyzer.IncidentCandidate(
                            i.getId(), i.getTitle(), i.getPrimaryType(), i.getSeverity(),
                            i.getLatitude(), i.getLongitude(), dist
                    );
                })
                .filter(c -> c.distanceKm() <= CANDIDATE_SEARCH_RADIUS_KM)
                .sorted(Comparator.comparingDouble(IncidentIntakeAnalyzer.IncidentCandidate::distanceKm))
                .toList();

        IncidentIntakeAnalyzer.IntakeAnalysisResult analysis = intakeAnalyzer.analyze(
                new IncidentIntakeAnalyzer.IntakeAnalysisCommand(
                        request.disruptionType(),
                        request.severity(),
                        request.affectedPeople(),
                        request.latitude(),
                        request.longitude(),
                        request.addressLabel(),
                        request.description(),
                        nearbyCandidates
                )
        );

        ResidentReport report = new ResidentReport();
        report.setResident(resident);
        report.setLatitude(request.latitude());
        report.setLongitude(request.longitude());
        report.setAddressLabel(request.addressLabel() != null ? request.addressLabel().trim() : null);
        report.setDisruptionType(request.disruptionType());
        report.setSeverity(request.severity());
        report.setAffectedPeople(request.affectedPeople());
        report.setDescription(request.description() != null ? request.description().trim() : null);

        Incident targetIncident = null;
        if (analysis.matchedIncidentId() != null) {
            targetIncident = incidentRepository.findById(analysis.matchedIncidentId()).orElse(null);
        }

        if (targetIncident != null) {
            applyReportToExistingIncident(targetIncident, request, analysis);
            incidentRepository.save(targetIncident);
            report.setIncident(targetIncident);
            report.setDuplicate(true);
            report.setStatus(ReportStatus.LINKED);
        } else {
            targetIncident = createNewIncident(request, analysis);
            targetIncident = incidentRepository.save(targetIncident);
            report.setIncident(targetIncident);
            report.setDuplicate(false);
            report.setStatus(ReportStatus.LINKED);
        }

        ResidentReport saved = reportRepository.save(report);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<ResidentReportResponse> getMyReports(Long residentId) {
        return reportRepository.findByResidentIdOrderByCreatedAtDesc(residentId).stream()
                .map(ReportService::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<NearbyResourceResponse> getNearbySafeResources(
            BigDecimal latitude,
            BigDecimal longitude,
            double radiusKm
    ) {
        List<WaterResource> activeResources = resourceRepository.findByStatusInOrderByCreatedAtDesc(
                List.of(ResourceStatus.AVAILABLE, ResourceStatus.LOW_STOCK)
        );

        return activeResources.stream()
                .filter(WaterResource::isSafetyVerified)
                .filter(r -> r.getAvailableLiters() > 0)
                .map(r -> {
                    Double dist = (latitude != null && longitude != null)
                            ? GeoUtils.haversineKm(latitude, longitude, r.getLatitude(), r.getLongitude())
                            : null;
                    return new NearbyResourceResponse(
                            r.getId(),
                            r.getName(),
                            r.getResourceType(),
                            r.getLatitude(),
                            r.getLongitude(),
                            r.getAvailableLiters(),
                            r.getStatus(),
                            r.getAvailableUntil(),
                            dist
                    );
                })
                .filter(res -> res.distanceKm() == null || res.distanceKm() <= radiusKm)
                .sorted(Comparator.comparing(
                        NearbyResourceResponse::distanceKm,
                        Comparator.nullsLast(Comparator.naturalOrder())
                ))
                .toList();
    }

    private void applyReportToExistingIncident(
            Incident incident,
            CreateReportRequest request,
            IncidentIntakeAnalyzer.IntakeAnalysisResult analysis
    ) {
        int updatedPeople = incident.getEstimatedAffectedPeople() + request.affectedPeople();
        incident.setEstimatedAffectedPeople(updatedPeople);

        Severity effectiveSeverity = maxSeverity(
                incident.getSeverity(),
                maxSeverity(request.severity(), analysis.suggestedSeverity())
        );
        incident.setSeverity(effectiveSeverity);

        int recomputedDemand = DeterministicIntakeAnalyzer.computeDemandLiters(updatedPeople, effectiveSeverity);
        incident.setEstimatedDemandLiters(
                Math.max(incident.getEstimatedDemandLiters(), Math.max(recomputedDemand, analysis.estimatedDemandLiters()))
        );

        if (analysis.contaminationSuspected()) {
            incident.setPrimaryType(DisruptionType.CONTAMINATION);
            incident.setRequiresHumanVerification(true);
            incident.setVerificationStatus(VerificationStatus.FLAGGED_SAFETY_HOLD);
        }
    }

    private Incident createNewIncident(
            CreateReportRequest request,
            IncidentIntakeAnalyzer.IntakeAnalysisResult analysis
    ) {
        Incident incident = new Incident();
        incident.setTitle(analysis.normalizedTitle());
        incident.setLatitude(request.latitude());
        incident.setLongitude(request.longitude());
        incident.setPrimaryType(
                analysis.contaminationSuspected() ? DisruptionType.CONTAMINATION : request.disruptionType()
        );
        Severity effectiveSeverity = maxSeverity(request.severity(), analysis.suggestedSeverity());
        incident.setSeverity(effectiveSeverity);
        incident.setEstimatedAffectedPeople(request.affectedPeople());
        incident.setEstimatedDemandLiters(analysis.estimatedDemandLiters());
        incident.setAllocatedLiters(0);
        incident.setRequiresHumanVerification(analysis.contaminationSuspected());
        incident.setVerificationStatus(
                analysis.contaminationSuspected() ? VerificationStatus.FLAGGED_SAFETY_HOLD : VerificationStatus.UNVERIFIED
        );
        incident.setStatus(IncidentStatus.OPEN);
        return incident;
    }

    public static Severity maxSeverity(Severity a, Severity b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.ordinal() >= b.ordinal() ? a : b;
    }

    public static ResidentReportResponse toResponse(ResidentReport report) {
        Incident incident = report.getIncident();
        return new ResidentReportResponse(
                report.getId(),
                report.getResident().getId(),
                report.getResident().getName(),
                incident != null ? incident.getId() : null,
                incident != null ? incident.getTitle() : null,
                report.isDuplicate(),
                report.getLatitude(),
                report.getLongitude(),
                report.getAddressLabel(),
                report.getDisruptionType(),
                report.getSeverity(),
                report.getAffectedPeople(),
                report.getDescription(),
                report.getStatus(),
                incident != null ? incident.getStatus() : null,
                incident != null ? incident.getVerificationStatus() : null,
                incident != null && incident.isRequiresHumanVerification(),
                report.getCreatedAt()
        );
    }
}
