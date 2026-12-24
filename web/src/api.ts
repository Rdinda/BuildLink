import { text } from './text';

export interface Player {
  dimension: string;
  x: number;
  y: number;
  z: number;
  facing: string;
  exactX: number;
  exactY: number;
  exactZ: number;
  /** Direção do olhar, em graus. */
  yaw: number;
  pitch: number;
  /** Muda quando a skin muda. Vazio enquanto o jogo não a tem. */
  skin: string;
}

export interface Skin {
  id: string;
  /** Braços finos. */
  slim: boolean;
  png: ArrayBuffer;
}

export interface ProposalSummary {
  id: number;
  title: string;
  dimension: string;
  placed: number;
  replaced: number;
  removed: number;
  containers: number;
  /** Muda a cada ajuste. */
  revision: number;
  min: [number, number, number];
  size: [number, number, number];
}

export interface HistoryEntry {
  id: number;
  title: string;
  dimension: string;
  state: 'applied' | 'undone' | 'rejected' | 'superseded';
  time: number;
  /** Falso quando falta o mod de algum bloco. */
  intact: boolean;
  blocks: number;
  min: [number, number, number];
  size: [number, number, number];
}

export interface World {
  world: string;
  /** O idioma escolhido no jogo, como `pt_br`. */
  language: string;
  player: Player | null;
  pending: ProposalSummary | null;
  /** Do mais recente ao mais antigo. */
  history: HistoryEntry[];
}

/** Quatro vértices por face, em ordem anti-horária vista de fora. */
export interface Faces {
  positions: Float32Array;
  uvs: Float32Array;
  /** RGBA, já com as sombras e a cor do bioma. */
  colors: Uint8Array;
}

/** Uma área montada pelo jogo, relativa ao canto `min`. */
export interface Mesh {
  min: [number, number, number];
  size: [number, number, number];
  opaque: Faces;
  translucent: Faces;
  /** A área passou do limite de detalhes e só uma parte veio. */
  truncated: boolean;
  /** As texturas usadas, em uma imagem quadrada RGBA, seguida das reduções pela metade. */
  atlas: { side: number; levels: Uint8Array[] };
}

export interface Region extends Mesh {
  unloadedColumns: number;
  version: string;
}

export interface Proposal extends Mesh {
  revision: number;
}

/** A página não tem uma chave válida; é preciso abri-la pelo jogo. */
export class Unauthorized extends Error {}

/** O jogo respondeu, mas recusou o pedido. A mensagem explica o motivo. */
export class Rejected extends Error {}

const TOKEN_KEY = 'buildlink-token';

/** Troca o código do endereço pelo token, que fica só nesta aba. */
export async function openSession(): Promise<void> {
  const ticket = location.hash.slice(1);
  if (!ticket) return;
  history.replaceState(null, '', location.pathname);
  const response = await fetch('/api/session', { method: 'POST', body: ticket });
  if (response.ok) sessionStorage.setItem(TOKEN_KEY, (await response.json()).token);
}

async function send(path: string, init: RequestInit = {}): Promise<Response> {
  const token = sessionStorage.getItem(TOKEN_KEY);
  if (!token) throw new Unauthorized();
  const response = await fetch(`/api/${path}`, { ...init, headers: { Authorization: `Bearer ${token}` } });
  if (response.status === 401) throw new Unauthorized();
  if (!response.ok) {
    const body = await response.json().catch(() => ({}));
    throw new Rejected(body.error ?? text.response(response.status));
  }
  return response;
}

export async function fetchWorld(): Promise<World> {
  return (await send('world')).json();
}

/** Devolve null quando a região continua igual à versão conhecida. */
export async function fetchRegion(center: Pick<Player, 'dimension' | 'x' | 'y' | 'z'>, radius: number, known?: string): Promise<Region | null> {
  const query = new URLSearchParams({
    dimension: center.dimension,
    x: String(center.x),
    y: String(center.y),
    z: String(center.z),
    radius: String(radius),
    known: known ?? '',
  });
  const response = await send(`region?${query}`);
  if (response.status === 204) return null;
  return readMesh(await response.arrayBuffer());
}

export async function fetchProposal(): Promise<Proposal> {
  return readMesh(await (await send('proposal')).arrayBuffer());
}

export async function fetchSkin(): Promise<Skin> {
  const skin = await (await send('skin')).json();
  return { ...skin, png: decode(skin.png) };
}

export type Action = 'approve' | 'reject' | 'undo' | 'adjust' | 'move' | 'turn' | 'resize';

/** `details` completa o pedido: `x y z` para mover, `1` ou `-1` para girar e `eixo quantidade` para o tamanho. */
export async function decide(action: Action, id: number, details = ''): Promise<void> {
  await send(`proposal/${action}`, { method: 'POST', body: `${id} ${details}`.trim() });
}

export interface Imported {
  id: number;
  /** Blocos que não existem neste jogo, por nome, e quantos eram. */
  ignored: Record<string, number>;
}

const MAX_FILE_MB = 32;

/** O jogo reconhece o formato pelo conteúdo e coloca a prévia na frente do jogador. */
export async function importSchematic(file: File): Promise<Imported> {
  if (file.size > MAX_FILE_MB * 1024 * 1024) throw new Rejected(text.fileTooLarge(MAX_FILE_MB));
  const query = new URLSearchParams({ name: file.name });
  return (await send(`upload/schematic?${query}`, { method: 'POST', body: file })).json();
}

/** Lê o tamanho do cabeçalho, o cabeçalho em JSON e os dados, sem copiá-los. */
function readMesh<T extends Mesh>(body: ArrayBuffer): T {
  let offset = 4 + new DataView(body).getUint32(0, true);
  const { vertices, atlasSide, atlasLevels, ...header } = JSON.parse(new TextDecoder().decode(new Uint8Array(body, 4, offset - 4)));
  const floats = (length: number) => {
    const array = new Float32Array(body, offset, length);
    offset += array.byteLength;
    return array;
  };
  const bytes = (length: number) => {
    const array = new Uint8Array(body, offset, length);
    offset += length;
    return array;
  };
  const faces = (count: number): Faces => ({ positions: floats(count * 3), uvs: floats(count * 2), colors: bytes(count * 4) });
  return {
    ...header,
    opaque: faces(vertices[0]),
    translucent: faces(vertices[1]),
    atlas: { side: atlasSide, levels: Array.from({ length: atlasLevels }, (_, level) => bytes((atlasSide >> level) ** 2 * 4)) },
  };
}

function decode(base64: string): ArrayBuffer {
  return Uint8Array.from(atob(base64), (char) => char.charCodeAt(0)).buffer;
}
