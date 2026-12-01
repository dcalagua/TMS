import { apiUpload } from "./httpClient";

/** Mirrors `DrivinRoutesPreset.Field`: what the comparator reads from a Drivin route export. */
export type DrivinField =
  | "ROUTE" | "VEHICLE" | "SEQUENCE" | "CUSTOMER_CODE" | "CUSTOMER_NAME" | "ADDRESS" | "DISTRICT" | "LATITUDE"
  | "LONGITUDE" | "COORDINATES" | "WINDOW_START" | "WINDOW_END" | "WINDOW" | "SERVICE_MINUTES" | "WEIGHT_KG"
  | "VOLUME_M3" | "ROUTE_KM" | "CAPACITY_KG" | "CAPACITY_M3" | "DEPOT_LATITUDE" | "DEPOT_LONGITUDE";

export const DRIVIN_FIELDS: DrivinField[] = [
  "ROUTE", "VEHICLE", "SEQUENCE", "CUSTOMER_CODE", "CUSTOMER_NAME", "ADDRESS", "DISTRICT", "LATITUDE", "LONGITUDE",
  "COORDINATES", "WINDOW_START", "WINDOW_END", "WINDOW", "SERVICE_MINUTES", "WEIGHT_KG", "VOLUME_M3", "ROUTE_KM",
  "CAPACITY_KG", "CAPACITY_M3", "DEPOT_LATITUDE", "DEPOT_LONGITUDE",
];

/** Mirrors `DrivinComparisonView.RouteView`. `path`: depot first, then the stops, as [lat, lon]. */
export interface DrivinRouteView {
  routeId: string;
  vehicle: string | null;
  stops: number;
  km: number;
  minutes: number;
  lateStops: number;
  loadKg: number | null;
  utilisationPercent: number | null;
  reportedKm: number | null;
  cost: number | null;
  stopNames: string[];
  path: [number, number][];
}

/** Mirrors `DrivinComparisonView.SideView`. */
export interface DrivinSideView {
  vehiclesUsed: number;
  stops: number;
  unplannedStops: number;
  km: number;
  hours: number;
  minutes: number;
  lateStops: number;
  utilisationPercent: number | null;
  cost: number | null;
  co2Kg: number;
  reportedKm: number | null;
  routes: DrivinRouteView[];
}

/** Mirrors `DrivinComparisonView.Savings`: Drivin minus EBIM; positive is a saving. */
export interface DrivinSavings {
  kmPercent: number;
  km: number;
  hoursPercent: number;
  hours: number;
  vehicles: number;
  lateStops: number;
  cost: number | null;
  costPercent: number | null;
  co2Kg: number;
}

/** Mirrors `DrivinComparisonView`. */
export interface DrivinComparisonView {
  fileName: string;
  rowsRead: number;
  mapping: { field: DrivinField; column: string }[];
  headers: string[];
  warnings: string[];
  excludedStops: { rowNumber: number; routeId: string; customer: string; address: string | null }[];
  geocodedStops: number;
  depotLatitude: number;
  depotLongitude: number;
  depotSource: "REQUEST" | "FILE" | "CENTROID";
  distanceMode: "ROAD" | "ESTIMATED";
  capacitySource: "FILE" | "LARGEST_ROUTE_LOAD" | "NONE";
  engine: string;
  optimisationMillis: number;
  costPerKm: number | null;
  co2KgPerKm: number;
  drivin: DrivinSideView;
  ebim: DrivinSideView;
  savings: DrivinSavings;
}

export interface DrivinComparisonOptions {
  costPerKm?: number | null;
  /** The person's mapping corrections: field -> column label ("" leaves the field unmapped). */
  mapping?: Partial<Record<DrivinField, string>>;
  signal?: AbortSignal;
}

/** Measures Drivin's routes and plans the same stops with EBIM. Writes nothing. */
export function compareWithDrivin(companyId: string, file: File, options: DrivinComparisonOptions = {}): Promise<DrivinComparisonView> {
  const form = new FormData();
  form.append("file", file);
  if (options.costPerKm != null && options.costPerKm > 0) form.append("costPerKm", String(options.costPerKm));
  if (options.mapping && Object.keys(options.mapping).length > 0) form.append("mapping", JSON.stringify(options.mapping));
  return apiUpload<DrivinComparisonView>("/planning/drivin-comparison", { companyId, formData: form, signal: options.signal });
}
