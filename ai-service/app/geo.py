import math
from app.schemas import DisruptionType, Severity

CONTAMINATION_KEYWORDS = (
    "contaminat",
    "dirty",
    "brown",
    "muddy",
    "sewage",
    "odor",
    "smell",
    "chemical",
    "unsafe",
    "sick",
    "illness",
    "pollut",
    "murky",
)

SEVERITY_RANK = {
    Severity.LOW: 1,
    Severity.MEDIUM: 2,
    Severity.HIGH: 3,
    Severity.CRITICAL: 4,
}


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    earth_radius_km = 6371.0
    d_lat = math.radians(lat2 - lat1)
    d_lon = math.radians(lon2 - lon1)
    a = (
        math.sin(d_lat / 2) ** 2
        + math.cos(math.radians(lat1))
        * math.cos(math.radians(lat2))
        * math.sin(d_lon / 2) ** 2
    )
    c = 2 * math.atan2(math.sqrt(a), math.sqrt(1 - a))
    return round(earth_radius_km * c, 3)


def detect_contamination_keywords(description: str | None) -> bool:
    if not description:
        return False
    lower = description.lower()
    return any(kw in lower for kw in CONTAMINATION_KEYWORDS)


def max_severity(a: Severity, b: Severity) -> Severity:
    return a if SEVERITY_RANK[a] >= SEVERITY_RANK[b] else b


def compute_baseline_demand_liters(affected_people: int, severity: Severity) -> int:
    multiplier = {
        Severity.LOW: 1.0,
        Severity.MEDIUM: 1.25,
        Severity.HIGH: 1.5,
        Severity.CRITICAL: 2.0,
    }[severity]
    raw = round(affected_people * 20 * multiplier)
    return max(100, min(500_000, raw))


def build_default_title(disruption_type: DisruptionType, address_label: str | None) -> str:
    labels = {
        DisruptionType.NO_WATER: "Water Supply Outage",
        DisruptionType.LOW_PRESSURE: "Low Water Pressure",
        DisruptionType.CONTAMINATION: "Suspected Water Contamination",
        DisruptionType.PIPE_BURST: "Water Main / Pipe Burst",
    }
    base = labels[disruption_type]
    if address_label and address_label.strip():
        combined = f"{base} - {address_label.strip()}"
        return combined[:200]
    return base
