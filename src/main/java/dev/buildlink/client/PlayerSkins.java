package dev.buildlink.client;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.PlayerSkin;
import org.lwjgl.opengl.GL11;

/** A skin que o jogo está usando no jogador: a padrão, a da conta ou a de um resource pack. Só existe no cliente. */
public final class PlayerSkins {
    private static final int TIMEOUT_SECONDS = 10;

    private PlayerSkins() {}

    /** Muda quando a skin muda, por exemplo ao terminar de baixar. Vazio enquanto o jogador não entrou. */
    public static String id() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? "" : id(player.getSkin());
    }

    /** A imagem em PNG e o formato dos braços. */
    public static JsonObject read() throws Exception {
        return Minecraft.getInstance().submit(PlayerSkins::download).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private static String id(PlayerSkin skin) {
        return skin.texture() + "#" + skin.model().id();
    }

    /** Lê da placa de vídeo, o único lugar onde toda skin está, venha de onde vier. */
    private static JsonObject download() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            throw new IllegalStateException("The player has not joined the world yet");
        }
        PlayerSkin skin = player.getSkin();
        RenderSystem.bindTexture(Minecraft.getInstance().getTextureManager().getTexture(skin.texture()).getId());
        int width = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int height = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (width == 0 || height == 0) {
            throw new IllegalStateException("The game has not loaded the skin yet");
        }
        try (NativeImage image = new NativeImage(width, height, false)) {
            image.downloadTexture(0, false);
            JsonObject json = new JsonObject();
            json.addProperty("id", id(skin));
            json.addProperty("slim", skin.model() == PlayerSkin.Model.SLIM);
            json.addProperty("png", Base64.getEncoder().encodeToString(image.asByteArray()));
            return json;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
