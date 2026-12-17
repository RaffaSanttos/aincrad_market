package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.net.Network;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;

import java.util.Collections;
import java.util.List;

/**
 * Habilidades equipadas do Epic Fight, para o menu do Aincrad UI (por reflexão). Só tipos simples. Não renomear.
 * Slots: DODGE, GUARD, MOVER, IDENTITY, PASSIVE1..3.
 */
public final class ClientLoadout {
    private ClientLoadout() {}

    /** Epic Fight instalado e jogador no mundo. */
    public static boolean available() {
        return ModList.get().isLoaded("epicfight") && Minecraft.getInstance().player != null;
    }

    /** {slot, rótulo, id equipado, nome equipado, descrição equipada}, na ordem da tela. */
    public static List<String[]> slots() {
        if (!available()) return Collections.emptyList();
        try {
            return io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.clientSlots(Minecraft.getInstance().player);
        } catch (Throwable t) {
            return Collections.emptyList();
        }
    }

    /** Habilidades aprendidas que cabem no slot: {id, nome, descrição, estado ("equipped", "other" ou "")}. */
    public static List<String[]> options(String slot) {
        if (!available()) return Collections.emptyList();
        try {
            return io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.clientOptions(Minecraft.getInstance().player, slot);
        } catch (Throwable t) {
            return Collections.emptyList();
        }
    }

    /** Segundos até poder trocar esse slot de novo (0 = livre). */
    public static int cooldown(String slot) {
        if (!available()) return 0;
        try {
            return io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.clientCooldown(Minecraft.getInstance().player, slot);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Abre a tela de habilidades equipadas; ESC volta para a tela de onde veio (o menu do Aincrad UI). */
    public static boolean open() {
        if (!available()) return false;
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new LoadoutScreen(mc.screen));
        return true;
    }

    public static void equip(String slot, String skillId) {
        if (available()) Network.CHANNEL.sendToServer(new Network.LoadoutChange(slot, skillId == null ? "" : skillId));
    }

    public static void clear(String slot) {
        equip(slot, "");
    }
}
