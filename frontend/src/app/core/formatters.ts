const LABEL_MAP: Record<string, string> = {
  NO_WATER: 'No Water',
  LOW_PRESSURE: 'Low Pressure',
  CONTAMINATION: 'Contamination',
  PIPE_BURST: 'Pipe Burst',
  WATER_TANKER: 'Water Tanker',
  STATIC_TANK: 'Static Tank',
  BOTTLED_DEPOT: 'Bottled Depot',
  BOREHOLE: 'Borehole',
  UNVERIFIED: 'Unverified',
  VERIFIED: 'Verified',
  FLAGGED_SAFETY_HOLD: 'Safety Hold',
  DISMISSED: 'Dismissed',
  OPEN: 'Open',
  PARTIALLY_ALLOCATED: 'Partially Allocated',
  ALLOCATED: 'Allocated',
  RESOLVED: 'Resolved',
  AVAILABLE: 'Available',
  LOW_STOCK: 'Low Stock',
  DISPATCHED: 'Dispatched',
  UNAVAILABLE: 'Unavailable',
  PENDING: 'Pending',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  SUPERSEDED: 'Superseded',
  IN_TRANSIT: 'In Transit',
  DELIVERED: 'Delivered',
  CANCELLED: 'Cancelled',
  GEMINI_LANGGRAPH: 'Gemini LangGraph AI',
  HEURISTIC_FALLBACK: 'Heuristic Fallback',
  HUMAN_SAFETY_VERIFICATION_REQUIRED: 'Safety Check Required',
};

export function formatLabel(value: string | null | undefined): string {
  if (!value) return '';
  if (LABEL_MAP[value]) return LABEL_MAP[value];
  return value
    .toLowerCase()
    .split('_')
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(' ');
}

export function percentOf(part: number, total: number): number {
  if (!total || total <= 0) return 0;
  return Math.max(0, Math.min(100, Math.round((part / total) * 100)));
}
