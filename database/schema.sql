-- LocalAid AI - MySQL 8.0 Schema (v1: Water Supply Disruptions)

CREATE DATABASE IF NOT EXISTS localaid_ai
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE localaid_ai;

-- 1. Users (Resident, Resource Provider, Administrator)
CREATE TABLE IF NOT EXISTS users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    email VARCHAR(180) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role ENUM('RESIDENT', 'PROVIDER', 'ADMIN') NOT NULL,
    phone VARCHAR(30) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- 2. Operational Incidents (grouped from one or more resident reports)
CREATE TABLE IF NOT EXISTS incidents (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    latitude DECIMAL(9,6) NOT NULL,
    longitude DECIMAL(9,6) NOT NULL,
    primary_type ENUM('NO_WATER', 'LOW_PRESSURE', 'CONTAMINATION', 'PIPE_BURST') NOT NULL,
    severity ENUM('LOW', 'MEDIUM', 'HIGH', 'CRITICAL') NOT NULL DEFAULT 'MEDIUM',
    estimated_affected_people INT NOT NULL DEFAULT 1,
    estimated_demand_liters INT NOT NULL DEFAULT 500,
    allocated_liters INT NOT NULL DEFAULT 0,
    requires_human_verification TINYINT(1) NOT NULL DEFAULT 0,
    verification_status ENUM('UNVERIFIED', 'VERIFIED', 'FLAGGED_SAFETY_HOLD', 'DISMISSED') NOT NULL DEFAULT 'UNVERIFIED',
    status ENUM('OPEN', 'PARTIALLY_ALLOCATED', 'ALLOCATED', 'RESOLVED') NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT chk_incident_demand CHECK (estimated_demand_liters > 0),
    CONSTRAINT chk_incident_allocated CHECK (allocated_liters >= 0),
    INDEX idx_incidents_status (status),
    INDEX idx_incidents_verification (verification_status),
    INDEX idx_incidents_coords (latitude, longitude)
) ENGINE=InnoDB;

-- 3. Individual Resident Reports (preserved even when linked as duplicates)
CREATE TABLE IF NOT EXISTS resident_reports (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    resident_id BIGINT NOT NULL,
    incident_id BIGINT NULL,
    is_duplicate TINYINT(1) NOT NULL DEFAULT 0,
    latitude DECIMAL(9,6) NOT NULL,
    longitude DECIMAL(9,6) NOT NULL,
    address_label VARCHAR(255) NULL,
    disruption_type ENUM('NO_WATER', 'LOW_PRESSURE', 'CONTAMINATION', 'PIPE_BURST') NOT NULL,
    severity ENUM('LOW', 'MEDIUM', 'HIGH', 'CRITICAL') NOT NULL DEFAULT 'MEDIUM',
    affected_people INT NOT NULL DEFAULT 1,
    description TEXT NULL,
    status ENUM('SUBMITTED', 'LINKED', 'RESOLVED', 'DISMISSED') NOT NULL DEFAULT 'SUBMITTED',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_reports_resident FOREIGN KEY (resident_id) REFERENCES users(id),
    CONSTRAINT fk_reports_incident FOREIGN KEY (incident_id) REFERENCES incidents(id),
    CONSTRAINT chk_report_affected CHECK (affected_people >= 1),
    INDEX idx_reports_resident (resident_id),
    INDEX idx_reports_incident (incident_id),
    INDEX idx_reports_status (status)
) ENGINE=InnoDB;

-- 4. Water Resources Registered by Providers
CREATE TABLE IF NOT EXISTS water_resources (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    provider_id BIGINT NOT NULL,
    name VARCHAR(160) NOT NULL,
    resource_type ENUM('WATER_TANKER', 'STATIC_TANK', 'BOTTLED_DEPOT', 'BOREHOLE') NOT NULL,
    latitude DECIMAL(9,6) NOT NULL,
    longitude DECIMAL(9,6) NOT NULL,
    total_capacity_liters INT NOT NULL,
    available_liters INT NOT NULL,
    safety_verified TINYINT(1) NOT NULL DEFAULT 1,
    status ENUM('AVAILABLE', 'LOW_STOCK', 'DISPATCHED', 'UNAVAILABLE') NOT NULL DEFAULT 'AVAILABLE',
    available_until DATETIME NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_resources_provider FOREIGN KEY (provider_id) REFERENCES users(id),
    CONSTRAINT chk_resource_capacity CHECK (total_capacity_liters > 0),
    CONSTRAINT chk_resource_available CHECK (available_liters >= 0 AND available_liters <= total_capacity_liters),
    INDEX idx_resources_provider (provider_id),
    INDEX idx_resources_status (status),
    INDEX idx_resources_coords (latitude, longitude)
) ENGINE=InnoDB;

-- 5. AI-Generated Allocation Recommendations (Admin review queue)
CREATE TABLE IF NOT EXISTS allocation_recommendations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    batch_id CHAR(36) NOT NULL,
    incident_id BIGINT NOT NULL,
    resource_id BIGINT NOT NULL,
    recommended_liters INT NOT NULL,
    distance_km DECIMAL(8,3) NOT NULL,
    priority_score DECIMAL(5,2) NOT NULL,
    ai_reasoning TEXT NOT NULL,
    safety_flags VARCHAR(500) NULL,
    source_mode ENUM('GEMINI_LANGGRAPH', 'HEURISTIC_FALLBACK') NOT NULL DEFAULT 'GEMINI_LANGGRAPH',
    status ENUM('PENDING', 'APPROVED', 'REJECTED', 'SUPERSEDED') NOT NULL DEFAULT 'PENDING',
    reviewed_by BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_at TIMESTAMP NULL,
    CONSTRAINT fk_rec_incident FOREIGN KEY (incident_id) REFERENCES incidents(id),
    CONSTRAINT fk_rec_resource FOREIGN KEY (resource_id) REFERENCES water_resources(id),
    CONSTRAINT fk_rec_reviewer FOREIGN KEY (reviewed_by) REFERENCES users(id),
    CONSTRAINT chk_rec_liters CHECK (recommended_liters > 0),
    INDEX idx_rec_batch (batch_id),
    INDEX idx_rec_status (status),
    INDEX idx_rec_incident_resource (incident_id, resource_id)
) ENGINE=InnoDB;

-- 6. Approved Resource Allocations (dispatched commitments)
CREATE TABLE IF NOT EXISTS allocations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    recommendation_id BIGINT NULL UNIQUE,
    incident_id BIGINT NOT NULL,
    resource_id BIGINT NOT NULL,
    allocated_liters INT NOT NULL,
    dispatch_status ENUM('APPROVED', 'IN_TRANSIT', 'DELIVERED', 'CANCELLED') NOT NULL DEFAULT 'APPROVED',
    approved_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_alloc_rec FOREIGN KEY (recommendation_id) REFERENCES allocation_recommendations(id),
    CONSTRAINT fk_alloc_incident FOREIGN KEY (incident_id) REFERENCES incidents(id),
    CONSTRAINT fk_alloc_resource FOREIGN KEY (resource_id) REFERENCES water_resources(id),
    CONSTRAINT fk_alloc_admin FOREIGN KEY (approved_by) REFERENCES users(id),
    CONSTRAINT chk_alloc_liters CHECK (allocated_liters > 0),
    INDEX idx_alloc_incident (incident_id),
    INDEX idx_alloc_resource (resource_id)
) ENGINE=InnoDB;

-- 7. Coordination Agent Batch Summaries
CREATE TABLE IF NOT EXISTS allocation_batches (
    batch_id CHAR(36) PRIMARY KEY,
    executive_summary TEXT NOT NULL,
    dispatch_sequence_notes TEXT NULL,
    shortfall_alerts TEXT NULL,
    safety_notices TEXT NULL,
    agent_trace VARCHAR(500) NULL,
    source_mode ENUM('GEMINI_LANGGRAPH', 'HEURISTIC_FALLBACK') NOT NULL DEFAULT 'GEMINI_LANGGRAPH',
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_batch_admin FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB;
