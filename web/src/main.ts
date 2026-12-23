import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import './style.css';

// Cena de exemplo: valida a câmera orbital até existir a conexão com o mod.
const canvas = document.querySelector<HTMLCanvasElement>('#view')!;
const renderer = new THREE.WebGLRenderer({ canvas, antialias: true });
renderer.setPixelRatio(Math.min(devicePixelRatio, 2));

const scene = new THREE.Scene();
scene.background = new THREE.Color(0x1b2126);
scene.add(new THREE.HemisphereLight(0xffffff, 0x56606a, 2.2));
const sun = new THREE.DirectionalLight(0xffffff, 2);
sun.position.set(6, 12, 8);
scene.add(sun, new THREE.GridHelper(16, 16, 0x7d8b96, 0x3a454e));

const cube = new THREE.BoxGeometry(1, 1, 1);
const solid = new THREE.MeshLambertMaterial({ color: 0xa8794a });
const ghost = new THREE.MeshLambertMaterial({ color: 0x58c4dd, transparent: true, opacity: 0.4 });

// Paredes já "aplicadas" (sólidas) e uma última fileira em "prévia" (fantasma).
for (let y = 0; y < 4; y++) {
  for (let x = -3; x <= 2; x++) {
    for (let z = -3; z <= 2; z++) {
      const isWall = x === -3 || x === 2 || z === -3 || z === 2;
      const isDoor = z === 2 && x === 0 && y < 2;
      if (!isWall || isDoor) continue;
      const block = new THREE.Mesh(cube, y === 3 ? ghost : solid);
      block.position.set(x + 0.5, y + 0.5, z + 0.5);
      scene.add(block);
    }
  }
}

const camera = new THREE.PerspectiveCamera(50, 1, 0.1, 500);
camera.position.set(9, 8, 11);
const controls = new OrbitControls(camera, canvas);
controls.target.set(0, 1.5, 0);

function render(): void {
  renderer.render(scene, camera);
}

function resize(): void {
  renderer.setSize(innerWidth, innerHeight, false);
  camera.aspect = innerWidth / innerHeight;
  camera.updateProjectionMatrix();
  render();
}

controls.addEventListener('change', render);
addEventListener('resize', resize);
controls.update();
resize();
