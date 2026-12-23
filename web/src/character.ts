import * as THREE from 'three';
import type { Skin } from './api';

/** Tamanho de um pixel da skin em blocos, como o jogo desenha o jogador. */
const PIXEL = 0.9375 / 16;
/** As coordenadas da skin valem para 64 × 64; skins em alta resolução seguem a mesma divisão. */
const SKIN_SIZE = 64;
/** Sombra de cada face: leste, oeste, topo, base, sul e norte, a ordem do BoxGeometry. */
const SHADES = [0.6, 0.6, 1, 0.5, 0.8, 0.8];
const HEAD_HEIGHT = 24;

type Size = [width: number, height: number, depth: number];
type Corner = [u: number, v: number];

/** O jogador com a skin dele, virado para o sul e com os pés na origem. */
export class Character extends THREE.Group {
  private readonly head = new THREE.Group();

  private constructor(skin: Skin, private readonly texture: THREE.Texture) {
    super();
    const arm = skin.slim ? 3 : 4;
    const armX = 4 + arm / 2;
    this.head.position.y = HEAD_HEIGHT;
    this.head.add(...this.part([8, 8, 8], [0, 4, 0], [0, 0], [32, 0], 0.5));
    this.add(
      this.head,
      ...this.part([8, 12, 4], [0, 18, 0], [16, 16], [16, 32]),
      ...this.part([arm, 12, 4], [-armX, 18, 0], [40, 16], [40, 32]),
      ...this.part([arm, 12, 4], [armX, 18, 0], [32, 48], [48, 48]),
      ...this.part([4, 12, 4], [-2, 6, 0], [0, 16], [0, 32]),
      ...this.part([4, 12, 4], [2, 6, 0], [16, 48], [0, 48]),
    );
    this.scale.setScalar(PIXEL);
  }

  static async load(skin: Skin): Promise<Character> {
    const image = await createImageBitmap(new Blob([skin.png], { type: 'image/png' }), { premultiplyAlpha: 'none' });
    const texture = new THREE.Texture(image);
    texture.colorSpace = THREE.SRGBColorSpace;
    texture.magFilter = texture.minFilter = THREE.NearestFilter;
    texture.generateMipmaps = false;
    texture.flipY = false;
    texture.needsUpdate = true;
    return new Character(skin, texture);
  }

  /** Ângulos do jogo, em graus: 0 é o sul, 90 é o oeste; inclinação positiva olha para baixo. */
  look(yaw: number, pitch: number): void {
    this.rotation.y = -THREE.MathUtils.degToRad(yaw);
    this.head.rotation.x = THREE.MathUtils.degToRad(pitch);
  }

  dispose(): void {
    this.traverse((child) => {
      if (child instanceof THREE.Mesh) {
        child.geometry.dispose();
        child.material.dispose();
      }
    });
    this.texture.dispose();
  }

  /** Uma parte do corpo e a segunda camada dela (chapéu, casaco, mangas), um pouco maior. */
  private part(size: Size, position: Size, base: Corner, layer: Corner, inflate = 0.25): THREE.Mesh[] {
    const inner = new THREE.Mesh(box(size, base, 0), new THREE.MeshBasicMaterial({ map: this.texture, vertexColors: true }));
    const outer = new THREE.Mesh(box(size, layer, inflate), new THREE.MeshBasicMaterial({
      map: this.texture, vertexColors: true, alphaTest: 0.1, side: THREE.DoubleSide,
    }));
    inner.position.set(...position);
    outer.position.set(...position);
    return [inner, outer];
  }
}

function box([width, height, depth]: Size, [u, v]: Corner, inflate: number): THREE.BufferGeometry {
  const geometry = new THREE.BoxGeometry(width + inflate * 2, height + inflate * 2, depth + inflate * 2);
  // Onde cada face fica na skin: canto superior esquerdo e tamanho.
  const faces = [
    [u + depth + width, v + depth, depth, height],
    [u, v + depth, depth, height],
    [u + depth, v, width, depth],
    [u + depth + width, v, width, depth],
    [u + depth, v + depth, width, height],
    [u + depth * 2 + width, v + depth, width, height],
  ];
  const uv: number[] = [];
  const color: number[] = [];
  faces.forEach(([x, y, w, h], face) => {
    let top = y / SKIN_SIZE;
    let bottom = (y + h) / SKIN_SIZE;
    // A base é guardada espelhada na vertical.
    if (face === 3) [top, bottom] = [bottom, top];
    const left = x / SKIN_SIZE;
    const right = (x + w) / SKIN_SIZE;
    uv.push(left, top, right, top, left, bottom, right, bottom);
    for (let i = 0; i < 12; i++) color.push(SHADES[face]);
  });
  geometry.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
  geometry.setAttribute('color', new THREE.Float32BufferAttribute(color, 3));
  return geometry;
}
