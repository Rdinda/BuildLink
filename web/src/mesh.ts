import * as THREE from 'three';
import type { Faces, Mesh } from './api';

// `centroid` impede que a suavização das bordas pegue a textura vizinha no atlas.
const vertexShader = `
  attribute vec4 tint;
  varying vec4 vTint;
  centroid varying vec2 vUv;
  void main() {
    vTint = tint;
    vUv = uv;
    gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
  }
`;

// As cores saem como vieram: o jogo também multiplica textura e sombra sem conversão.
const fragmentShader = `
  uniform sampler2D atlas;
  uniform float opacity;
  uniform float cutoff;
  varying vec4 vTint;
  centroid varying vec2 vUv;
  void main() {
    vec4 texel = texture2D(atlas, vUv);
    if (texel.a < cutoff) discard;
    gl_FragColor = texel * vTint * vec4(1.0, 1.0, 1.0, opacity);
  }
`;

type Layer = THREE.Mesh<THREE.BufferGeometry, THREE.ShaderMaterial>;

/** Blocos desenhados com as texturas do jogo. Com `opacity`, viram uma prévia por cima do mundo. */
export class BlockMesh extends THREE.Group {
  private readonly atlas = { value: null as THREE.Texture | null };
  private readonly opaque: Layer;
  private readonly translucent: Layer;
  private readonly depth: Layer | undefined;

  constructor(opacity = 1) {
    super();
    const ghost = opacity < 1;
    this.opaque = this.layer(0.5, opacity, { transparent: ghost });
    this.translucent = this.layer(0.01, opacity, { transparent: true, depthWrite: false });
    if (ghost) {
      // Primeiro só a profundidade: assim aparece apenas a face mais próxima, sem manchas das que estão atrás.
      this.depth = this.layer(0.5, opacity, { transparent: true, colorWrite: false });
      for (const [order, layer] of [this.depth, this.opaque, this.translucent].entries()) {
        layer.renderOrder = 1 + order;
        // Um pouco à frente do bloco que ela substitui, para não piscar.
        Object.assign(layer.material, { polygonOffset: true, polygonOffsetFactor: -1, polygonOffsetUnits: -1 });
      }
    }
  }

  private layer(cutoff: number, opacity: number, options: THREE.ShaderMaterialParameters): Layer {
    const mesh = new THREE.Mesh(new THREE.BufferGeometry(), new THREE.ShaderMaterial({
      ...options, vertexShader, fragmentShader,
      uniforms: { atlas: this.atlas, opacity: { value: opacity }, cutoff: { value: cutoff } },
    }));
    // Sem uma área mostrada, não há o que desenhar.
    mesh.visible = false;
    this.add(mesh);
    return mesh;
  }

  show(mesh: Mesh): void {
    this.atlas.value?.dispose();
    this.atlas.value = texture(mesh.atlas);
    for (const [layer, faces] of [[this.opaque, mesh.opaque], [this.translucent, mesh.translucent]] as const) {
      layer.geometry.dispose();
      layer.geometry = geometry(faces);
      layer.visible = faces.positions.length > 0;
    }
    if (this.depth) {
      this.depth.geometry = this.opaque.geometry;
      this.depth.visible = this.opaque.visible;
    }
    this.position.set(...mesh.min);
  }
}

function geometry({ positions, uvs, colors }: Faces): THREE.BufferGeometry {
  const vertices = positions.length / 3;
  const indices = new Uint32Array(vertices / 4 * 6);
  for (let vertex = 0, i = 0; vertex < vertices; vertex += 4) {
    indices[i++] = vertex;
    indices[i++] = vertex + 1;
    indices[i++] = vertex + 2;
    indices[i++] = vertex + 2;
    indices[i++] = vertex + 3;
    indices[i++] = vertex;
  }
  const result = new THREE.BufferGeometry();
  result.setAttribute('position', new THREE.BufferAttribute(positions, 3));
  result.setAttribute('uv', new THREE.BufferAttribute(uvs, 2));
  result.setAttribute('tint', new THREE.BufferAttribute(colors, 4, true));
  result.setIndex(new THREE.BufferAttribute(indices, 1));
  return result;
}

/** De perto, os pontos ficam nítidos; de longe, as reduções evitam que a imagem cintile. */
function texture({ side, levels }: Mesh['atlas']): THREE.DataTexture {
  const result = new THREE.DataTexture(levels[0], side, side);
  result.mipmaps = levels.map((data, level) => ({ data, width: side >> level, height: side >> level }));
  result.magFilter = THREE.NearestFilter;
  result.minFilter = THREE.NearestMipmapLinearFilter;
  result.needsUpdate = true;
  return result;
}
