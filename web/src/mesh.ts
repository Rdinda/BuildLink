import * as THREE from 'three';
import type { PaletteEntry, Region } from './api';

interface Face {
  /** Direção do vizinho que pode esconder a face. */
  step: [number, number, number];
  /** Cantos, em ordem anti-horária vista de fora; 0 é o mínimo da caixa e 1, o máximo. */
  corners: [number, number, number][];
  /** Luz fixa por direção, como no jogo. */
  light: number;
}

const FACES: Face[] = [
  { step: [1, 0, 0], corners: [[1, 0, 1], [1, 0, 0], [1, 1, 0], [1, 1, 1]], light: 0.68 },
  { step: [-1, 0, 0], corners: [[0, 0, 0], [0, 0, 1], [0, 1, 1], [0, 1, 0]], light: 0.68 },
  { step: [0, 1, 0], corners: [[0, 1, 1], [1, 1, 1], [1, 1, 0], [0, 1, 0]], light: 1 },
  { step: [0, -1, 0], corners: [[0, 0, 0], [1, 0, 0], [1, 0, 1], [0, 0, 1]], light: 0.5 },
  { step: [0, 0, 1], corners: [[0, 0, 1], [1, 0, 1], [1, 1, 1], [0, 1, 1]], light: 0.84 },
  { step: [0, 0, -1], corners: [[1, 0, 0], [0, 0, 0], [0, 1, 0], [1, 1, 0]], light: 0.84 },
];

/** Blocos sem cor de mapa, como o vidro comum. */
const COLORLESS = 0xc4dbe2;

class Builder {
  readonly positions: number[] = [];
  readonly colors: number[] = [];
  readonly indices: number[] = [];

  toGeometry(): THREE.BufferGeometry {
    const geometry = new THREE.BufferGeometry();
    geometry.setAttribute('position', new THREE.Float32BufferAttribute(this.positions, 3));
    geometry.setAttribute('color', new THREE.Float32BufferAttribute(this.colors, 3));
    geometry.setIndex(this.indices);
    return geometry;
  }
}

/** Monta a malha só com as faces visíveis, relativa ao canto mínimo da região. */
export function buildRegion(region: Region): { opaque: THREE.BufferGeometry; translucent: THREE.BufferGeometry } {
  const [sizeX, sizeY, sizeZ] = region.size;
  const { blocks, palette } = region;
  const colors = palette.map((entry) => new THREE.Color(entry.color || COLORLESS));
  const opaque = new Builder();
  const translucent = new Builder();

  const at = (x: number, y: number, z: number): number =>
    x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ ? 0 : blocks[(y * sizeZ + z) * sizeX + x];

  for (let y = 0; y < sizeY; y++) {
    for (let z = 0; z < sizeZ; z++) {
      for (let x = 0; x < sizeX; x++) {
        const index = at(x, y, z);
        if (index === 0) continue;
        const entry = palette[index];
        const target = entry.translucent ? translucent : opaque;
        for (const box of entry.boxes) {
          for (const face of FACES) {
            if (touchesNeighbor(box, face)) {
              const neighborIndex = at(x + face.step[0], y + face.step[1], z + face.step[2]);
              if (hides(palette[neighborIndex], entry, neighborIndex === index)) continue;
            }
            addFace(target, x, y, z, box, face, colors[index]);
          }
        }
      }
    }
  }
  return { opaque: opaque.toGeometry(), translucent: translucent.toGeometry() };
}

function touchesNeighbor(box: PaletteEntry['boxes'][number], face: Face): boolean {
  const axis = face.step.findIndex((value) => value !== 0);
  return face.step[axis] > 0 ? box[axis + 3] === 1 : box[axis] === 0;
}

function hides(neighbor: PaletteEntry, entry: PaletteEntry, same: boolean): boolean {
  return neighbor.solid || (same && entry.translucent);
}

function addFace(
  target: Builder, x: number, y: number, z: number,
  box: PaletteEntry['boxes'][number], face: Face, color: THREE.Color,
): void {
  const first = target.positions.length / 3;
  // Variação leve entre blocos vizinhos, para dar para contá-los.
  const light = face.light * ((x + y + z) % 2 === 0 ? 1 : 0.94);
  for (const [cx, cy, cz] of face.corners) {
    target.positions.push(x + box[cx * 3], y + box[1 + cy * 3], z + box[2 + cz * 3]);
    target.colors.push(color.r * light, color.g * light, color.b * light);
  }
  target.indices.push(first, first + 1, first + 2, first, first + 2, first + 3);
}
