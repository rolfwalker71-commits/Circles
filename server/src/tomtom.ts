/**
 * TomTom Search and Routing. The key stays on the server; the URL carries it, so errors must never
 * include the URL. TOMTOM_BASE_URL exists for the tests.
 */
export type TravelMode = "car" | "bicycle" | "pedestrian";

export interface Point {
  lat: number;
  lon: number;
}

export interface Found extends Point {
  name: string;
  address: string;
}

export interface Route {
  metres: number;
  seconds: number;
  delaySeconds: number;
  /** [lat, lon] pairs, simplified. */
  points: [number, number][];
}

export const routingAvailable = () => !!process.env.TOMTOM_API_KEY;

export class RoutingError extends Error {}

async function get(path: string, query: Record<string, string>): Promise<any> {
  const key = process.env.TOMTOM_API_KEY;
  if (!key) throw new RoutingError("Routenberechnung ist nicht eingerichtet");
  const base = process.env.TOMTOM_BASE_URL || "https://api.tomtom.com";
  let response: Response;
  try {
    response = await fetch(`${base}${path}?${new URLSearchParams({ ...query, key })}`, { signal: AbortSignal.timeout(8000) });
  } catch {
    throw new RoutingError("TomTom ist nicht erreichbar");
  }
  if (!response.ok) {
    console.error(`TomTom antwortet mit ${response.status}`);
    throw new RoutingError(response.status === 429 || response.status === 403 ? "TomTom lehnt die Anfrage ab (Schlüssel oder Kontingent)" : "TomTom meldet einen Fehler");
  }
  return response.json();
}

export async function search(text: string, near?: Point): Promise<Found[]> {
  const body = await get(`/search/2/search/${encodeURIComponent(text)}.json`, {
    limit: "8",
    language: "de-DE",
    ...(near ? { lat: String(near.lat), lon: String(near.lon) } : {}),
  });
  return (body.results ?? []).map((result: any) => {
    const address = String(result.address?.freeformAddress ?? "");
    return { name: String(result.poi?.name ?? address), address, lat: result.position.lat, lon: result.position.lon };
  });
}

export async function route(from: Point, to: Point, mode: TravelMode): Promise<Route> {
  const body = await get(`/routing/1/calculateRoute/${from.lat},${from.lon}:${to.lat},${to.lon}/json`, {
    travelMode: mode,
    // Live traffic only matters for the car.
    traffic: String(mode === "car"),
  });
  const best = body.routes?.[0];
  if (!best) throw new RoutingError("Keine Route gefunden");
  const points: [number, number][] = best.legs.flatMap((leg: any) => leg.points.map((p: any) => [p.latitude, p.longitude]));
  return {
    metres: best.summary.lengthInMeters,
    seconds: best.summary.travelTimeInSeconds,
    delaySeconds: best.summary.trafficDelayInSeconds ?? 0,
    points: simplify(points, 30),
  };
}

/** One picture of TomTom's map (512 px), passed on so that the key stays here. */
export async function tile(dark: boolean, z: number, x: number, y: number): Promise<{ type: string; data: Buffer }> {
  const key = process.env.TOMTOM_API_KEY;
  if (!key) throw new RoutingError("Routenberechnung ist nicht eingerichtet");
  const base = process.env.TOMTOM_BASE_URL || "https://api.tomtom.com";
  const query = new URLSearchParams({ apiVersion: "2", style: dark ? "street-dark" : "street-light", tileSize: "512" });
  let response: Response;
  try {
    response = await fetch(`${base}/maps/orbis/display/raster/tile/${z}/${x}/${y}?${query}`, {
      headers: { "TomTom-Api-Key": key },
      signal: AbortSignal.timeout(8000),
    });
  } catch {
    throw new RoutingError("TomTom ist nicht erreichbar");
  }
  if (!response.ok) throw new RoutingError("TomTom liefert die Karte nicht");
  return { type: response.headers.get("content-type") ?? "image/png", data: Buffer.from(await response.arrayBuffer()) };
}

/** Metres from a position to the segment between two route points (flat approximation, fine at this scale). */
function toSegment(p: [number, number], a: [number, number], b: [number, number]): number {
  const perDegree = 111_320;
  const shrink = Math.cos((p[0] * Math.PI) / 180);
  const ax = (a[1] - p[1]) * shrink * perDegree;
  const ay = (a[0] - p[0]) * perDegree;
  const dx = (b[1] - a[1]) * shrink * perDegree;
  const dy = (b[0] - a[0]) * perDegree;
  const t = dx || dy ? Math.max(0, Math.min(1, -(ax * dx + ay * dy) / (dx * dx + dy * dy))) : 0;
  return Math.hypot(ax + t * dx, ay + t * dy);
}

export function offRoute(at: Point, points: [number, number][]): number {
  const here: [number, number] = [at.lat, at.lon];
  if (points.length < 2) return 0;
  let best = Infinity;
  for (let i = 1; i < points.length; i++) best = Math.min(best, toSegment(here, points[i - 1], points[i]));
  return best;
}

/** Douglas-Peucker: drops points that are closer than [tolerance] metres to the line without them. */
export function simplify(points: [number, number][], tolerance: number): [number, number][] {
  if (points.length < 3) return points;
  const keep = new Set([0, points.length - 1]);
  const open: [number, number][] = [[0, points.length - 1]];
  while (open.length) {
    const [from, to] = open.pop()!;
    let worst = 0;
    let at = -1;
    for (let i = from + 1; i < to; i++) {
      const d = toSegment(points[i], points[from], points[to]);
      if (d > worst) [worst, at] = [d, i];
    }
    if (worst > tolerance) {
      keep.add(at);
      open.push([from, at], [at, to]);
    }
  }
  return points.filter((_, i) => keep.has(i));
}
