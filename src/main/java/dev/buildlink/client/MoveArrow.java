package dev.buildlink.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.buildlink.edit.Layout;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Uma das seis setas em volta da prévia. Cresce com a distância, para continuar fácil de clicar. */
record MoveArrow(Direction direction, Vec3 base, double length) {
    private static final double GAP = 0.4;
    private static final double REACH = 512;

    static List<MoveArrow> around(Layout layout, Vec3 eye) {
        AABB box = AABB.encapsulatingFullBlocks(layout.min(), layout.min().offset(layout.size()).offset(-1, -1, -1));
        // As setas laterais ficam na altura dos olhos quando a construção permite.
        double side = Mth.clamp(eye.y, box.minY + 0.5, box.maxY - 0.5);
        return Arrays.stream(Direction.values()).map(direction -> {
            Vec3 normal = Vec3.atLowerCornerOf(direction.getNormal());
            Vec3 center = box.getCenter();
            Vec3 face = center.add(normal.multiply(box.getXsize() / 2 + GAP, box.getYsize() / 2 + GAP, box.getZsize() / 2 + GAP));
            Vec3 base = direction.getAxis().isVertical() ? face : new Vec3(face.x, side, face.z);
            return new MoveArrow(direction, base, Mth.clamp(base.distanceTo(eye) * 0.12, 0.8, 6));
        }).toList();
    }

    /** A seta para onde o jogador olha, mesmo atrás de blocos. */
    static Optional<MoveArrow> pick(List<MoveArrow> arrows, Vec3 eye, Vec3 look) {
        Vec3 end = eye.add(look.scale(REACH));
        return arrows.stream().filter(arrow -> arrow.bounds().contains(eye) || arrow.bounds().clip(eye, end).isPresent())
                .min(Comparator.comparingDouble(arrow -> arrow.base.distanceToSqr(eye)));
    }

    private AABB bounds() {
        return new AABB(base, tip()).inflate(length * 0.22);
    }

    private Vec3 tip() {
        return base.add(Vec3.atLowerCornerOf(direction.getNormal()).scale(length));
    }

    /** Desenha só as faces voltadas para a câmera: as setas aparecem por cima de tudo, sem teste de profundidade. */
    void draw(VertexConsumer consumer, Vec3 camera, int color) {
        Vec3 forward = Vec3.atLowerCornerOf(direction.getNormal());
        Vec3 up = direction.getAxis().isVertical() ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = forward.cross(up);
        Vec3 neck = base.add(forward.scale(length * 0.55));
        Vec3[] tail = square(base, up, right, length * 0.08);
        Vec3[] shaft = square(neck, up, right, length * 0.08);
        Vec3[] head = square(neck, up, right, length * 0.22);
        Vec3 tip = tip();
        Vec3 middle = base.add(forward.scale(length / 2));

        Runnable drawShaft = () -> {
            face(consumer, camera, middle, color, tail[0], tail[1], tail[2], tail[3]);
            for (int i = 0; i < 4; i++) {
                int next = (i + 1) % 4;
                face(consumer, camera, middle, color, tail[i], tail[next], shaft[next], shaft[i]);
            }
        };
        Runnable drawHead = () -> {
            face(consumer, camera, tip, color, head[0], head[1], head[2], head[3]);
            for (int i = 0; i < 4; i++) {
                face(consumer, camera, neck, color, head[i], head[(i + 1) % 4], tip, tip);
            }
        };
        // Primeiro a parte mais distante.
        boolean headIsFarther = camera.subtract(neck).dot(forward) < 0;
        (headIsFarther ? drawHead : drawShaft).run();
        (headIsFarther ? drawShaft : drawHead).run();
    }

    private static Vec3[] square(Vec3 center, Vec3 up, Vec3 right, double half) {
        Vec3 u = up.scale(half);
        Vec3 r = right.scale(half);
        return new Vec3[] {center.add(u).add(r), center.add(u).subtract(r), center.subtract(u).subtract(r), center.subtract(u).add(r)};
    }

    private static void face(VertexConsumer consumer, Vec3 camera, Vec3 inside, int color, Vec3... corners) {
        Vec3 normal = corners[1].subtract(corners[0]).cross(corners[2].subtract(corners[0])).normalize();
        if (normal.dot(corners[0].subtract(inside)) < 0) {
            normal = normal.reverse();
        }
        if (normal.dot(camera.subtract(corners[0])) <= 0) {
            return;
        }
        double shade = 0.75 + 0.25 * normal.y - 0.12 * Math.abs(normal.x);
        for (Vec3 corner : corners) {
            Vec3 at = corner.subtract(camera);
            consumer.addVertex((float) at.x, (float) at.y, (float) at.z).setColor((int) ((color >> 16 & 255) * shade),
                    (int) ((color >> 8 & 255) * shade), (int) ((color & 255) * shade), 255);
        }
    }
}
