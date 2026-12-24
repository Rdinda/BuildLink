import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import {
  decide, fetchProposal, fetchRegion, fetchSkin, fetchWorld, importSchematic, openSession, Rejected, Unauthorized,
  type Action, type HistoryEntry, type Imported, type Player, type ProposalSummary, type Region,
} from './api';
import { MoveArrows, type Step } from './arrows';
import { Character } from './character';
import { HistoryList } from './history';
import { buildProposal, buildRegion } from './mesh';
import './style.css';

const POLL_MILLIS = 2000;

const element = <T extends HTMLElement>(id: string) => document.getElementById(id) as T;
const canvas = element<HTMLCanvasElement>('view');
const worldName = element('world');
const position = element('position');
const status = element('status');
const radiusSelect = element<HTMLSelectElement>('radius');
const centerButton = element<HTMLButtonElement>('center');
const proposalPanel = element('proposal');
const approveButton = element<HTMLButtonElement>('approve');
const rejectButton = element<HTMLButtonElement>('reject');
const importButton = element<HTMLButtonElement>('import');
const importFile = element<HTMLInputElement>('import-file');
const historyPanel = element<HTMLDetailsElement>('history');
const historyActions = element<HTMLFieldSetElement>('history-actions');
const adjustments = element<HTMLFieldSetElement>('adjustments');

const renderer = new THREE.WebGLRenderer({ canvas, antialias: true });
renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
const scene = new THREE.Scene();
scene.background = new THREE.Color(0x1b2126);
const camera = new THREE.PerspectiveCamera(50, 1, 0.1, 1000);
const controls = new OrbitControls(camera, canvas);

const opaque = new THREE.Mesh(new THREE.BufferGeometry(), new THREE.MeshBasicMaterial({ vertexColors: true }));
const translucent = new THREE.Mesh(
  new THREE.BufferGeometry(),
  new THREE.MeshBasicMaterial({ vertexColors: true, transparent: true, opacity: 0.45, depthWrite: false }),
);
/** Marca o jogador enquanto a skin não chega. */
const marker = new THREE.Mesh(
  new THREE.BoxGeometry(0.6, 1.8, 0.6),
  new THREE.MeshBasicMaterial({ color: 0xffd34d }),
);
marker.visible = false;
// A prévia fica um pouco à frente do bloco que ela substitui, para não piscar.
const ghost = new THREE.Mesh(
  new THREE.BufferGeometry(),
  new THREE.MeshBasicMaterial({
    vertexColors: true, transparent: true, opacity: 0.6, polygonOffset: true, polygonOffsetFactor: -1, polygonOffsetUnits: -1,
  }),
);
ghost.renderOrder = 1;
const arrows = new MoveArrows();
scene.add(opaque, translucent, marker, ghost, arrows);

type Place = Pick<Player, 'dimension' | 'x' | 'y' | 'z'>;

let player: Player | null = null;
/** Centro da área mostrada. Fica parado até alguém pedir para centralizar. */
let center: Place | null = null;
let version: string | undefined;
let pending: ProposalSummary | null = null;
let ghostRevision: number | undefined;
/** Há um erro de ação na tela, que a próxima ação deve tirar. */
let problemShown = false;
/** O último arquivo importado, para avisar o que ficou de fora enquanto a prévia dele estiver aberta. */
let imported: Imported | undefined;
let character: Character | undefined;
let skinId = '';
/** Muda a cada troca de área, para descartar respostas atrasadas. */
let request = 0;

const historyList = new HistoryList(element('history-list'), {
  act: (action, entry) => void act(action, entry),
  view: ({ dimension, min, size }) => {
    const [x, y, z] = min.map((value, axis) => Math.floor(value + (axis === 1 ? 0 : size[axis] / 2)));
    centerOn({ dimension, x, y, z });
    void poll();
  },
});

function render(): void {
  arrows.fit(camera);
  renderer.render(scene, camera);
}

function resize(): void {
  renderer.setSize(innerWidth, innerHeight, false);
  camera.aspect = innerWidth / innerHeight;
  camera.updateProjectionMatrix();
  render();
}

function centerOn(place: Place): void {
  center = place;
  version = undefined;
  request++;
  const distance = Number(radiusSelect.value);
  controls.target.set(place.x + 0.5, place.y + 1, place.z + 0.5);
  camera.position.copy(controls.target).add(new THREE.Vector3(distance * 0.9, distance * 0.8, distance * 1.1));
  controls.update();
}

function show(region: Region): void {
  const geometry = buildRegion(region);
  for (const [mesh, next] of [[opaque, geometry.opaque], [translucent, geometry.translucent]] as const) {
    mesh.geometry.dispose();
    mesh.geometry = next;
    mesh.position.set(...region.min);
  }
  version = region.version;
}

const plural = (count: number, one: string, many: string) => `${count.toLocaleString('pt-BR')} ${count === 1 ? one : many}`;

async function showProposal(): Promise<void> {
  proposalPanel.hidden = !pending;
  if (!pending) {
    ghost.visible = false;
    arrows.visible = false;
    ghostRevision = undefined;
    return;
  }
  ghost.visible = pending.dimension === player?.dimension;
  arrows.visible = ghost.visible;
  if (pending.revision === ghostRevision) return;

  const proposal = await fetchProposal();
  if (proposal.revision !== pending.revision) return;
  const { geometry, origin } = buildProposal(proposal);
  ghost.geometry.dispose();
  ghost.geometry = geometry;
  ghost.position.copy(origin);
  ghostRevision = proposal.revision;
  arrows.surround(pending.min, pending.size);
  (['x', 'y', 'z'] as const).forEach((axis, i) => (element(`size-${axis}`).textContent = String(pending!.size[i])));

  element('proposal-title').textContent = pending.title;
  element('proposal-summary').textContent = [
    pending.placed && plural(pending.placed, 'bloco novo', 'blocos novos'),
    pending.replaced && plural(pending.replaced, 'trocado', 'trocados'),
    pending.removed && plural(pending.removed, 'removido', 'removidos'),
  ].filter(Boolean).join(', ');
  element('proposal-warning').textContent = pending.containers > 0
    ? `Afeta ${plural(pending.containers, 'bloco com conteúdo', 'blocos com conteúdo')}, como baús.` : '';
  element('proposal-ignored').textContent = imported?.id === pending.id ? describeIgnored(imported) : '';
}

const MAX_NAMES = 3;

function describeIgnored({ ignored }: Imported): string {
  const names = Object.keys(ignored);
  if (names.length === 0) return '';
  const total = Object.values(ignored).reduce((sum, count) => sum + count, 0);
  return `${plural(total, 'bloco ficou', 'blocos ficaram')} de fora, sem equivalente neste jogo: ${
    names.slice(0, MAX_NAMES).join(', ')}${names.length > MAX_NAMES ? '…' : ''}`;
}

function act(action: Action, target: ProposalSummary | HistoryEntry | null, details = ''): Promise<void> {
  return target ? run(() => decide(action, target.id, details)) : Promise.resolve();
}

async function importFrom(file: File | undefined): Promise<void> {
  if (!file) return;
  await run(async () => {
    status.textContent = `Lendo ${file.name}…`;
    imported = await importSchematic(file);
    // A leitura da área, logo depois, tira o aviso.
    version = undefined;
  });
  if (pending && pending.id === imported?.id) viewProposal();
}

/** Faz o pedido e atualiza a tela. Os botões ficam travados até o jogo responder. */
async function run(task: () => Promise<void>): Promise<void> {
  if (approveButton.disabled) return;
  const focused = document.activeElement;
  const buttons = [approveButton, rejectButton, adjustments, historyActions, importButton];
  buttons.forEach((button) => (button.disabled = true));
  let problem = '';
  // Reler a área tira da tela o erro da ação anterior.
  if (problemShown) version = undefined;
  try {
    await task();
  } catch (error) {
    problem = error instanceof Rejected ? error.message : 'O jogo não respondeu. Confira no jogo antes de tentar de novo.';
  }
  await poll();
  if (problem) status.textContent = problem;
  problemShown = problem !== '';
  buttons.forEach((button) => (button.disabled = false));
  // Travar o botão tira o foco dele, o que atrapalharia repetir pelo teclado.
  if (focused instanceof HTMLElement) {
    // O botão some quando a lista do histórico muda.
    (focused.isConnected ? focused : historyPanel.querySelector('summary')!).focus();
  }
}

async function showPlayer(current: Player): Promise<void> {
  if (current.skin && current.skin !== skinId) {
    try {
      const skin = await fetchSkin();
      const next = await Character.load(skin);
      if (character) {
        scene.remove(character);
        character.dispose();
      }
      character = next;
      skinId = skin.id;
      scene.add(character);
    } catch (error) {
      // Sem a skin, o marcador continua servindo; a próxima consulta tenta de novo.
      if (!(error instanceof Rejected)) throw error;
    }
  }
  marker.visible = !character;
  marker.position.set(current.exactX, current.exactY + 0.9, current.exactZ);
  character?.position.set(current.exactX, current.exactY, current.exactZ);
  character?.look(current.yaw, current.pitch);
}

async function refresh(): Promise<void> {
  const world = await fetchWorld();
  worldName.textContent = world.world;
  player = world.player;
  pending = world.pending;
  historyList.show(world.history, !!pending, player?.dimension ?? '');
  centerButton.disabled = !player;
  if (!player) {
    status.textContent = 'Esperando o jogador entrar no mundo…';
    return;
  }
  position.textContent = `Você está em ${player.x}, ${player.y}, ${player.z}`;
  if (!center || center.dimension !== player.dimension) centerOn(player);
  await showPlayer(player);
  await showProposal();

  const current = request;
  const region = await fetchRegion(center!, Number(radiusSelect.value), version);
  if (current !== request) return;
  if (region) {
    show(region);
    status.textContent = region.unloadedColumns > 0 ? 'Parte da área está longe demais e não foi carregada pelo jogo.' : '';
  } else if (status.dataset.offline) {
    status.textContent = '';
  }
  delete status.dataset.offline;
}

let timer = 0;

/** Consulta o jogo e agenda a próxima. Uma chamada nova substitui a agendada. */
async function poll(): Promise<void> {
  clearTimeout(timer);
  const current = request;
  try {
    await refresh();
  } catch (error) {
    status.dataset.offline = 'true';
    if (error instanceof Unauthorized) {
      status.textContent = 'Abra esta página pelo jogo: digite /buildlink no chat e clique em Abrir visualizador 3D.';
    } else {
      status.textContent = 'Sem conexão com o jogo. Abra um mundo; a página volta sozinha.';
      version = undefined;
    }
  }
  render();
  clearTimeout(timer);
  timer = window.setTimeout(poll, current === request ? POLL_MILLIS : 0);
}

approveButton.addEventListener('click', () => void act('approve', pending));
rejectButton.addEventListener('click', () => void act('reject', pending));
adjustments.addEventListener('click', (event) => {
  const { turn, resize: size, move } = (event.target as HTMLElement).dataset;
  if (turn) void act('turn', pending, turn);
  if (size) void act('resize', pending, size);
  if (move) moveProposal(move.split(' ').map(Number) as Step, event.shiftKey);
});

function moveProposal(step: Step, far: boolean): void {
  void act('move', pending, step.map((value) => value * (far ? 5 : 1)).join(' '));
}

function arrowAt(event: PointerEvent): THREE.Object3D | null {
  const pointer = new THREE.Vector2((event.clientX / innerWidth) * 2 - 1, 1 - (event.clientY / innerHeight) * 2);
  const raycaster = new THREE.Raycaster();
  raycaster.setFromCamera(pointer, camera);
  return arrows.pick(raycaster);
}

const CLICK_PIXELS = 5;
let pressed: { x: number; y: number } | null = null;
canvas.addEventListener('pointerdown', (event) => {
  pressed = event.button === 0 ? { x: event.clientX, y: event.clientY } : null;
});
// Arrastar gira a câmera; só o clique parado move a construção.
canvas.addEventListener('pointerup', (event) => {
  if (!pressed || Math.hypot(event.clientX - pressed.x, event.clientY - pressed.y) > CLICK_PIXELS) return;
  const arrow = arrowAt(event);
  if (arrow) moveProposal(arrow.userData.step, event.shiftKey);
});
canvas.addEventListener('pointermove', (event) => {
  const arrow = event.buttons === 0 ? arrowAt(event) : null;
  canvas.style.cursor = arrow ? 'pointer' : '';
  if (arrows.hover(arrow)) render();
});
function viewProposal(): void {
  ghost.geometry.computeBoundingSphere();
  const { center: middle, radius } = ghost.geometry.boundingSphere!;
  controls.target.copy(middle).add(ghost.position);
  camera.position.copy(controls.target).add(new THREE.Vector3(0.9, 0.8, 1.1).multiplyScalar(radius * 1.6 + 2));
  controls.update();
}
element('show-proposal').addEventListener('click', viewProposal);
importButton.addEventListener('click', () => importFile.click());
importFile.addEventListener('change', () => {
  void importFrom(importFile.files?.[0]);
  // Para o mesmo arquivo poder ser escolhido de novo.
  importFile.value = '';
});
addEventListener('dragover', (event) => event.preventDefault());
addEventListener('drop', (event) => {
  event.preventDefault();
  void importFrom(event.dataTransfer?.files[0]);
});
controls.addEventListener('change', render);
addEventListener('resize', resize);
centerButton.addEventListener('click', () => {
  if (player) centerOn(player);
  void poll();
});
radiusSelect.addEventListener('change', () => {
  version = undefined;
  request++;
  void poll();
});

resize();
historyPanel.open = innerWidth > 700;
await openSession().catch(() => undefined);
void poll();
