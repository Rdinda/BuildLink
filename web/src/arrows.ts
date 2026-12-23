import * as THREE from 'three';

export type Step = [x: number, y: number, z: number];

const COLOR = 0x58c4dd;
const HOVER_COLOR = 0xffd34d;
const GAP = 0.4;
const DIRECTIONS: Step[] = [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]];

/** Seis setas em volta da prévia. Aparecem por cima de tudo e mantêm o tamanho na tela. */
export class MoveArrows extends THREE.Group {
  private hovered: THREE.Object3D | null = null;

  constructor() {
    super();
    const shaft = new THREE.CylinderGeometry(0.08, 0.08, 0.6, 12).translate(0, 0.3, 0);
    const head = new THREE.ConeGeometry(0.22, 0.45, 20).translate(0, 0.8, 0);
    // Maior que o desenho, para acertar com o dedo.
    const target = new THREE.CylinderGeometry(0.32, 0.32, 1.2, 8).translate(0, 0.55, 0);
    for (const step of DIRECTIONS) {
      const material = new THREE.MeshBasicMaterial({ color: COLOR, depthTest: false, transparent: true });
      const arrow = new THREE.Group();
      arrow.add(new THREE.Mesh(shaft, material), new THREE.Mesh(head, material));
      arrow.add(new THREE.Mesh(target, new THREE.MeshBasicMaterial({ colorWrite: false, depthWrite: false, depthTest: false })));
      arrow.children.forEach((child) => (child.renderOrder = 2));
      arrow.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), new THREE.Vector3(...step));
      arrow.userData = { step, material };
      this.add(arrow);
    }
    this.visible = false;
  }

  /** Encosta cada seta em um lado da caixa. */
  surround(min: Step, size: Step): void {
    const half = new THREE.Vector3(...size).multiplyScalar(0.5);
    const center = new THREE.Vector3(...min).add(half);
    for (const arrow of this.children) {
      const direction = new THREE.Vector3(...(arrow.userData.step as Step));
      arrow.position.copy(direction).multiply(half.clone().addScalar(GAP)).add(center);
    }
  }

  fit(camera: THREE.Camera): void {
    for (const arrow of this.children) {
      arrow.scale.setScalar(THREE.MathUtils.clamp(arrow.position.distanceTo(camera.position) * 0.09, 0.8, 12));
    }
  }

  pick(raycaster: THREE.Raycaster): THREE.Object3D | null {
    return this.visible ? raycaster.intersectObjects(this.children)[0]?.object.parent ?? null : null;
  }

  /** Devolve se algo mudou, para redesenhar só quando preciso. */
  hover(arrow: THREE.Object3D | null): boolean {
    if (arrow === this.hovered) return false;
    this.hovered?.userData.material.color.set(COLOR);
    arrow?.userData.material.color.set(HOVER_COLOR);
    this.hovered = arrow;
    return true;
  }
}
