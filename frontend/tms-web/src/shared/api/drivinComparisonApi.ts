import { apiUpload } from "./httpClient";
import type { Schemas } from "./schemas";

/** The backend's `DrivinRoutesPreset.Field` enum: what the comparator reads from a Drivin route export. */
export type DrivinField = Schemas["DrivinComparisonViewMappingLine"]["field"];

export const DRIVIN_FIELDS: DrivinField[] = [
  "ROUTE", "VEHICLE", "SEQUENCE", "CUSTOMER_CODE", "CUSTOMER_NAME", "ADDRESS", "DISTRICT", "LATITUDE", "LONGITUDE",
  "COORDINATES", "WINDOW_START", "WINDOW_END", "WINDOW", "SERVICE_MINUTES", "WEIGHT_KG", "VOLUME_M3", "ROUTE_KM",
  "CAPACITY_KG", "CAPACITY_M3", "DEPOT_LATITUDE", "DEPOT_LONGITUDE",
];

/** The backend's `DrivinComparisonView.RouteView`. `path`: depot first, then the stops, as [lat, lon]; OpenAPI only says
 * "a list of lists of numbers", so the pair is closed here. */
export type DrivinRouteView = Omit<Schemas["DrivinComparisonViewRouteView"], "path"> & { path: [number, number][] };

/** The backend's `DrivinComparisonView.SideView`. */
export type DrivinSideView = Omit<Schemas["DrivinComparisonViewSideView"], "routes"> & { routes: DrivinRouteView[] };

/** The backend's `DrivinComparisonView.Savings`: Drivin minus EBIM; positive is a saving. */
export type DrivinSavings = Schemas["DrivinComparisonViewSavings"];

/** The backend's `DrivinComparisonView`, generated from its contract. */
export type DrivinComparisonView = Omit<Schemas["DrivinComparisonView"], "drivin" | "ebim"> & {
  drivin: DrivinSideView;
  ebim: DrivinSideView;
};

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
