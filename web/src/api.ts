export interface Player {
  dimension: string;
  x: number;
  y: number;
  z: number;
  facing: string;
}

export interface World {
  world: string;
  player: Player | null;
}

export interface PaletteEntry {
  state: string;
  color: number;
  /** Cubo inteiro e opaco: esconde as faces dos vizinhos. */
  solid: boolean;
  translucent: boolean;
  boxes: [number, number, number, number, number, number][];
}

export interface Region {
  min: [number, number, number];
  size: [number, number, number];
  unloadedColumns: number;
  palette: PaletteEntry[];
  version: string;
  blocks: Uint16Array;
}

/** A página não tem uma chave válida; é preciso abri-la pelo jogo. */
export class Unauthorized extends Error {}

const TOKEN_KEY = 'buildlink-token';

/** Troca o código do endereço pelo token, que fica só nesta aba. */
export async function openSession(): Promise<void> {
  const ticket = location.hash.slice(1);
  if (!ticket) return;
  history.replaceState(null, '', location.pathname);
  const response = await fetch('/api/session', { method: 'POST', body: ticket });
  if (response.ok) sessionStorage.setItem(TOKEN_KEY, (await response.json()).token);
}

async function get(path: string): Promise<Response> {
  const token = sessionStorage.getItem(TOKEN_KEY);
  if (!token) throw new Unauthorized();
  const response = await fetch(`/api/${path}`, { headers: { Authorization: `Bearer ${token}` } });
  if (response.status === 401) throw new Unauthorized();
  if (!response.ok) throw new Error(`Resposta ${response.status}`);
  return response;
}

export async function fetchWorld(): Promise<World> {
  return (await get('world')).json();
}

/** Devolve null quando a região continua igual à versão conhecida. */
export async function fetchRegion(center: Player, radius: number, known?: string): Promise<Region | null> {
  const query = new URLSearchParams({
    dimension: center.dimension,
    x: String(center.x),
    y: String(center.y),
    z: String(center.z),
    radius: String(radius),
    known: known ?? '',
  });
  const response = await get(`region?${query}`);
  if (response.status === 204) return null;
  const region = await response.json();
  const bytes = Uint8Array.from(atob(region.blocks), (char) => char.charCodeAt(0));
  return { ...region, blocks: new Uint16Array(bytes.buffer) };
}
