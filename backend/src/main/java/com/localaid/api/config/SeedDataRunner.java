package com.localaid.api.config;

import com.localaid.api.domain.entity.Incident;
import com.localaid.api.domain.entity.ResidentReport;
import com.localaid.api.domain.entity.User;
import com.localaid.api.domain.entity.WaterResource;
import com.localaid.api.domain.enums.*;
import com.localaid.api.repository.IncidentRepository;
import com.localaid.api.repository.ResidentReportRepository;
import com.localaid.api.repository.UserRepository;
import com.localaid.api.repository.WaterResourceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Component
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
public class SeedDataRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedDataRunner.class);

    private final UserRepository userRepository;
    private final IncidentRepository incidentRepository;
    private final ResidentReportRepository reportRepository;
    private final WaterResourceRepository resourceRepository;
    private final PasswordEncoder passwordEncoder;

    public SeedDataRunner(
            UserRepository userRepository,
            IncidentRepository incidentRepository,
            ResidentReportRepository reportRepository,
            WaterResourceRepository resourceRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.incidentRepository = incidentRepository;
        this.reportRepository = reportRepository;
        this.resourceRepository = resourceRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return;
        }

        User resident1 = createSeedUser("Maya Lin", "resident@localaid.dev", "Resident@123", Role.RESIDENT, "+1-555-0101");
        User resident2 = createSeedUser("Samir Rao", "resident2@localaid.dev", "Resident@123", Role.RESIDENT, "+1-555-0104");
        User provider = createSeedUser("Metro Water Tankers", "provider@localaid.dev", "Provider@123", Role.PROVIDER, "+1-555-0102");
        createSeedUser("Alex Rivera", "admin@localaid.dev", "Admin@1234", Role.ADMIN, "+1-555-0103");

        if (incidentRepository.count() == 0) {
            Incident oakBurst = createIncident(
                    "Water Main / Pipe Burst - Oakwood Clinic Road",
                    "12.971600", "77.594600",
                    DisruptionType.PIPE_BURST, Severity.HIGH,
                    95, 2850, false, VerificationStatus.VERIFIED
            );
            createReport(resident1, oakBurst, false, "12.971600", "77.594600",
                    "Oakwood Clinic Road", DisruptionType.PIPE_BURST, Severity.HIGH, 60,
                    "Main pipe burst outside Oakwood Clinic; no water in surrounding blocks.");
            createReport(resident2, oakBurst, true, "12.972200", "77.595100",
                    "Oakwood Apartments", DisruptionType.PIPE_BURST, Severity.MEDIUM, 35,
                    "Same street completely dry since morning.");

            Incident mapleContam = createIncident(
                    "Suspected Water Contamination - Maple Public School",
                    "12.976800", "77.601200",
                    DisruptionType.CONTAMINATION, Severity.CRITICAL,
                    120, 4800, true, VerificationStatus.FLAGGED_SAFETY_HOLD
            );
            createReport(resident1, mapleContam, false, "12.976800", "77.601200",
                    "Maple Public School", DisruptionType.CONTAMINATION, Severity.CRITICAL, 120,
                    "Brown murky tap water with strong chemical odor near school kitchen.");

            Incident pineLow = createIncident(
                    "Low Water Pressure - Pine Sector 4",
                    "12.966500", "77.589000",
                    DisruptionType.LOW_PRESSURE, Severity.MEDIUM,
                    40, 1000, false, VerificationStatus.UNVERIFIED
            );
            createReport(resident2, pineLow, false, "12.966500", "77.589000",
                    "Pine Sector 4", DisruptionType.LOW_PRESSURE, Severity.MEDIUM, 40,
                    "Trickle pressure only on ground floor.");
        }

        if (resourceRepository.count() == 0) {
            createResource(provider, "East Zone Tanker #1", ResourceType.WATER_TANKER,
                    "12.973500", "77.598500", 8000, 8000, true);
            createResource(provider, "Central Bottled Water Depot", ResourceType.BOTTLED_DEPOT,
                    "12.975200", "77.596000", 4000, 4000, true);
            createResource(provider, "North Unverified Borehole", ResourceType.BOREHOLE,
                    "12.977500", "77.602000", 6000, 6000, false);
        }

        log.info("Seeded LocalAid AI demo accounts, neighborhood water incidents, and resources");
    }

    private User createSeedUser(String name, String email, String rawPassword, Role role, String phone) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRole(role);
        user.setPhone(phone);
        return userRepository.save(user);
    }

    private Incident createIncident(
            String title,
            String lat,
            String lon,
            DisruptionType type,
            Severity severity,
            int affectedPeople,
            int demandLiters,
            boolean requiresHumanVerification,
            VerificationStatus verificationStatus
    ) {
        Incident inc = new Incident();
        inc.setTitle(title);
        inc.setLatitude(new BigDecimal(lat));
        inc.setLongitude(new BigDecimal(lon));
        inc.setPrimaryType(type);
        inc.setSeverity(severity);
        inc.setEstimatedAffectedPeople(affectedPeople);
        inc.setEstimatedDemandLiters(demandLiters);
        inc.setAllocatedLiters(0);
        inc.setRequiresHumanVerification(requiresHumanVerification);
        inc.setVerificationStatus(verificationStatus);
        inc.setStatus(IncidentStatus.OPEN);
        return incidentRepository.save(inc);
    }

    private void createReport(
            User resident,
            Incident incident,
            boolean duplicate,
            String lat,
            String lon,
            String addressLabel,
            DisruptionType type,
            Severity severity,
            int affectedPeople,
            String description
    ) {
        ResidentReport report = new ResidentReport();
        report.setResident(resident);
        report.setIncident(incident);
        report.setDuplicate(duplicate);
        report.setLatitude(new BigDecimal(lat));
        report.setLongitude(new BigDecimal(lon));
        report.setAddressLabel(addressLabel);
        report.setDisruptionType(type);
        report.setSeverity(severity);
        report.setAffectedPeople(affectedPeople);
        report.setDescription(description);
        report.setStatus(ReportStatus.LINKED);
        reportRepository.save(report);
    }

    private void createResource(
            User provider,
            String name,
            ResourceType type,
            String lat,
            String lon,
            int totalCapacity,
            int availableLiters,
            boolean safetyVerified
    ) {
        WaterResource res = new WaterResource();
        res.setProvider(provider);
        res.setName(name);
        res.setResourceType(type);
        res.setLatitude(new BigDecimal(lat));
        res.setLongitude(new BigDecimal(lon));
        res.setTotalCapacityLiters(totalCapacity);
        res.setAvailableLiters(availableLiters);
        res.setSafetyVerified(safetyVerified);
        res.setStatus(ResourceStatus.AVAILABLE);
        resourceRepository.save(res);
    }
}
