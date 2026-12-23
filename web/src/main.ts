import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { fetchRegion, fetchWorld, openSession, Unauthorized, type Player, type Region } from './api';
import { buildRegion } from './mesh';
import './style.css';

const POLL_MILLIS = 2000;

const element = <T extends HTMLElement>(id: string) => document.getElementById(id) as T;
const canvas = element<HTMLCanvasElement>('view');
const worldName = element('world');
const position = element('position');
const status = element('status');
const radiusSelect = element<HTMLSelectElement>('radius');
const centerButton = element<HTMLButtonElement>('center');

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
const marker = new THREE.Mesh(
  new THREE.BoxGeometry(0.6, 1.8, 0.6),
  new THREE.MeshBasicMaterial({ color: 0xffd34d }),
);
marker.visible = false;
scene.add(opaque, translucent, marker);

let player: Player | null = null;
/** Centro da área mostrada. Fica parado até alguém pedir para centralizar. */
let center: Player | null = null;
let version: string | undefined;
/** Muda a cada troca de área, para descartar respostas atrasadas. */
let request = 0;

function render(): void {
  renderer.render(scene, camera);
}

function resize(): void {
  renderer.setSize(innerWidth, innerHeight, false);
  camera.aspect = innerWidth / innerHeight;
  camera.updateProjectionMatrix();
  render();
}

function centerOnPlayer(): void {
  if (!player) return;
  center = player;
  version = undefined;
  request++;
  const distance = Number(radiusSelect.value);
  controls.target.set(player.x + 0.5, player.y + 1, player.z + 0.5);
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

async function refresh(): Promise<void> {
  const world = await fetchWorld();
  worldName.textContent = world.world;
  player = world.player;
  centerButton.disabled = !player;
  if (!player) {
    status.textContent = 'Esperando o jogador entrar no mundo…';
    return;
  }
  position.textContent = `Você está em ${player.x}, ${player.y}, ${player.z}`;
  if (!center || center.dimension !== player.dimension) centerOnPlayer();
  marker.position.set(player.x + 0.5, player.y + 0.9, player.z + 0.5);
  marker.visible = true;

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

controls.addEventListener('change', render);
addEventListener('resize', resize);
centerButton.addEventListener('click', () => {
  centerOnPlayer();
  void poll();
});
radiusSelect.addEventListener('change', () => {
  version = undefined;
  request++;
  void poll();
});

resize();
await openSession().catch(() => undefined);
void poll();
