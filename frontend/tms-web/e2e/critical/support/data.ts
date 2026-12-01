import { api } from "./fixtures";

/**
 * Finds the seeded entities a spec works on, by what the seed guarantees (docs/demo/VALLE_NORTE_DEMO.md §3)
 * and never by generated ids or numbers, which depend on the order the seeder ran in.
 */

export interface TripRow {
  id: string;
  shipmentNumber: string;
  status: string;
  vehicleLicensePlate: string | null;
  carrierName: string | null;
  planningRunId: string;
  planningDate: string;
}

export interface TripStop {
  id: string;
  sequence: number;
  destinationId: string;
  destinationCode: string | null;
  destinationName: string;
  executionStatus: string;
}

export async function todaysTrips(): Promise<TripRow[]> {
  const page = await api<{ content: TripRow[] }>("planner", "GET", "/planning/trips?size=100&sort=shipmentNumber,asc");
  return page.content.filter((trip) => !trip.shipmentNumber.includes("-H"));
}

/** A trip of today by its truck's plate (T1 = VN1-102, T3 = VN3-302, T5 = VN1-101, ZZ = VN3-301...). */
export async function tripByPlate(plate: string): Promise<TripRow> {
  const trip = (await todaysTrips()).find((candidate) => candidate.vehicleLicensePlate === plate);
  if (!trip) throw new Error(`no trip of today with plate ${plate}: was the stack seeded today?`);
  return trip;
}

export async function tripStops(tripId: string): Promise<TripStop[]> {
  const detail = await api<{ stops: TripStop[] }>("planner", "GET", `/planning/trips/${tripId}`);
  return [...detail.stops].sort((a, b) => a.sequence - b.sequence);
}

/** Parses «111,6 km», «1.234,5» or «1,234.5» into a number. */
export function parseQuantity(text: string): number {
  const raw = text.replace(/[^\d.,-]/g, "");
  const lastComma = raw.lastIndexOf(",");
  const lastDot = raw.lastIndexOf(".");
  const decimal = lastComma > lastDot ? "," : ".";
  const thousands = decimal === "," ? "." : ",";
  return Number(raw.split(thousands).join("").replace(decimal, "."));
}
