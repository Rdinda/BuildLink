package dev.buildlink.client;

import net.minecraft.client.Minecraft;

/** O idioma escolhido no jogo. Só existe no cliente. */
public final class GameLanguage {
    private GameLanguage() {}

    /** O código do jogo, como {@code pt_br}. */
    public static String code() {
        return Minecraft.getInstance().getLanguageManager().getSelected();
    }
}
