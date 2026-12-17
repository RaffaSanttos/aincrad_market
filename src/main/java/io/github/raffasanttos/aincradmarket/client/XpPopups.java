package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.AincradMarket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Avisos de XP ganho no canto esquerdo: "+12 XP  Andarilho", "+340 XP  LV".
 * Ganhos seguidos da mesma fonte somam no mesmo aviso (andar dá XP a cada segundo),
 * e cada aviso some sozinho alguns segundos depois do último ganho.
 */
public final class XpPopups {
    private XpPopups() {}

    /** Quanto tempo o aviso fica depois do último ganho, e o tempo do desaparecimento no fim. */
    private static final long SHOW_MS = 3500, FADE_MS = 600;
    private static final int MAX = 4;
    private static final NumberFormat FMT = NumberFormat.getIntegerInstance(new Locale("pt", "BR"));

    private static final class Entry {
        final String label;
        final boolean lv;
        long amount;
        long last;
        /** XP dentro do nível e o total do nível, do último ganho: a barra embaixo do aviso. */
        long into, next;

        Entry(String label, boolean lv) {
            this.label = label;
            this.lv = lv;
        }
    }

    private static final List<Entry> entries = new ArrayList<>();

    public static void add(String label, long amount, boolean lv, long into, long next) {
        long now = System.currentTimeMillis();
        for (Entry e : entries) {
            if (e.lv == lv && e.label.equals(label) && now - e.last < SHOW_MS) {
                e.amount += amount;
                e.last = now;
                e.into = into;
                e.next = next;
                // O que acabou de mudar vai para o topo.
                entries.remove(e);
                entries.add(0, e);
                return;
            }
        }
        Entry e = new Entry(label, lv);
        e.amount = amount;
        e.last = now;
        e.into = into;
        e.next = next;
        entries.add(0, e);
        while (entries.size() > MAX) entries.remove(entries.size() - 1);
    }

    static void render(ForgeGui gui, GuiGraphics g, float pt, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (entries.isEmpty() || mc.options.hideGui) return;
        long now = System.currentTimeMillis();
        entries.removeIf(e -> now - e.last > SHOW_MS);
        Font font = mc.font;
        // Logo acima das notificações do Aincrad UI (que começam no meio da tela e descem),
        // empilhando para cima; o mais recente fica embaixo, colado nelas.
        int x = 6, y = height / 2 - 20 - 16;
        for (Entry e : entries) {
            if (y < 34) break; // não encosta na barra de vida
            long left = SHOW_MS - (now - e.last);
            float a = left < FADE_MS ? Mth.clamp(left / (float) FADE_MS, 0, 1) : 1;
            int alpha = Math.max(8, (int) (a * 255));
            String amount = "+" + FMT.format(e.amount) + " XP";
            int w = font.width(amount) + 6 + font.width(e.label) + 8;
            g.fill(x - 3, y - 2, x + w - 3, y + 10, (int) (a * 0x90) << 24);
            // Linha de progresso até o próximo nível, de ponta a ponta do aviso.
            if (e.next > 0) {
                float f = Mth.clamp(e.into / (float) e.next, 0, 1);
                int barW = w - 2;
                g.fill(x - 1, y + 9, x - 1 + barW, y + 10, (int) (a * 0x50) << 24 | 0x000000);
                g.fill(x - 1, y + 9, x - 1 + Math.round(barW * f), y + 10, (alpha << 24) | (e.lv ? 0xF0A020 : 0x40C8E8));
            }
            g.fill(x - 3, y - 2, x - 1, y + 10, (alpha << 24) | (e.lv ? 0xF0A020 : 0x40C8E8));
            g.drawString(font, amount, x + 2, y, (alpha << 24) | (e.lv ? 0xFFD27A : 0xFFFFFF), true);
            g.drawString(font, e.label, x + 2 + font.width(amount) + 6, y, (alpha << 24) | (e.lv ? 0xF0A020 : 0x7FDDF5), true);
            y -= 14;
        }
    }

    @Mod.EventBusSubscriber(modid = AincradMarket.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    // Nome próprio de propósito: o Forge gera um handler chamado "__<Classe>_<método>_<Evento>" por pacote,
    // e um "ModEvents.overlays" igual ao do CounterHint fazia os dois registrarem este aviso.
    public static final class XpPopupEvents {
        @SubscribeEvent
        public static void registerXpPopups(RegisterGuiOverlaysEvent event) {
            event.registerAbove(VanillaGuiOverlay.CHAT_PANEL.id(), "xp_popups", XpPopups::render);
        }
    }
}
