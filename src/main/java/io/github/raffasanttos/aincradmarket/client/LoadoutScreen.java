package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout;
import io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.Info;
import io.github.raffasanttos.aincradmarket.compat.EpicFightLoadout.SlotView;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * Habilidades equipadas do Epic Fight, no estilo dos menus do SAO: à direita, cada espaço com o nome
 * em cima (Esquiva) e a habilidade embaixo (Rolar); clicar abre as aprendidas daquele tipo.
 * À esquerda, o cartão com ícone, custos e a descrição da habilidade sob o mouse.
 * Só é aberta com o Epic Fight instalado (ClientLoadout.open).
 */
public class LoadoutScreen extends Screen {
    private static final int PW = 158, CW = 150, HEAD = 13, ROW = 18, OPT = 16, GAP = 3;
    private static final int HEAD_BG = 0xE6878D98, ROW_BG = 0xF2F6F6F6, ROW_HOVER = 0xFFFFF1CC, SEL_BG = 0xF2EEA21C;
    private static final int TEXT = 0xFF3C3C3C, MUTED = 0xFF9A9A9A, WHITE = 0xFFFFFFFF, BLUE = 0xFF2A8FC4, TRACK = 0xFF3A3A3A;


    private final Screen parent;
    private String open;          // espaço aberto (mostrando as opções)
    private float scroll, scrollTarget;
    private Info shown;           // o que o cartão mostra
    private String shownState = "";
    private final List<Hit> hits = new ArrayList<>();

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    public LoadoutScreen(Screen parent) {
        super(Component.translatable("aincradmarket.loadout.title"));
        this.parent = parent;
    }

    /** Abre um espaço e mostra uma habilidade no cartão, sem o mouse (usado para tirar prints da tela). */
    public LoadoutScreen preview(String slot, String skillId) {
        open = slot;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && skillId != null) {
            for (SlotView v : EpicFightLoadout.clientView(mc.player)) {
                for (Info o : v.options()) {
                    if (o.id().equals(skillId)) {
                        shown = o;
                        shownState = v.equipped() != null && v.equipped().id().equals(skillId) ? "equipped" : "free";
                    }
                }
            }
        }
        return this;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    // ---------------------------------------------------------------- desenho

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0x50000000, 0x70000000);
        scroll = SaoDraw.approach(scroll, scrollTarget, Minecraft.getInstance().getDeltaFrameTime() / 20F, 18F);

        List<SlotView> view = Minecraft.getInstance().player == null ? List.of()
                : EpicFightLoadout.clientView(Minecraft.getInstance().player);
        hits.clear();
        Info hovered = null;
        String hoveredState = "";

        int px = width / 2 + 6;
        int contentH = contentHeight(view);
        int top = Math.max(12, (height - contentH) / 2);
        int maxScroll = Math.max(0, contentH - (height - 24));
        scrollTarget = Mth.clamp(scrollTarget, 0, maxScroll);
        int y = top - Math.round(scroll);

        g.enableScissor(px - 2, 8, px + PW + 2, height - 8);
        // Espaços únicos: Esquiva, Bloqueio, Mobilidade, Identidade.
        for (SlotView v : view) {
            if (v.slot().startsWith("PASSIVE")) continue;
            y = header(g, px, y, v.label(), v.cooldown() > 0 ? "Troca em " + v.cooldown() + "s" : "");
            Info h = slotRow(g, px, y, v, mx, my);
            if (h != null) { hovered = h; hoveredState = "equipped"; }
            y += ROW;
            if (v.slot().equals(open)) {
                Object[] r = options(g, px, y, v, mx, my);
                y = (int) r[0];
                if (r[1] != null) { hovered = (Info) r[1]; hoveredState = (String) r[2]; }
            }
            y += GAP;
        }
        // Passivas: um cabeçalho e os três espaços.
        List<SlotView> passives = view.stream().filter(v -> v.slot().startsWith("PASSIVE")).toList();
        if (!passives.isEmpty()) {
            long used = passives.stream().filter(v -> v.equipped() != null).count();
            y = header(g, px, y, "Passivas", "Espaços " + used + "/" + passives.size());
            for (SlotView v : passives) {
                Info h = slotRow(g, px, y, v, mx, my);
                if (h != null) { hovered = h; hoveredState = "equipped"; }
                y += ROW;
                if (v.slot().equals(open)) {
                    Object[] r = options(g, px, y, v, mx, my);
                    y = (int) r[0];
                    if (r[1] != null) { hovered = (Info) r[1]; hoveredState = (String) r[2]; }
                }
                y += 1;
            }
        }
        if (view.isEmpty()) {
            y = header(g, px, y, "Equipadas", "");
            SaoDraw.round(g, px, y, PW, ROW, ROW_BG);
            g.drawString(font, "Nenhum espaço disponível", px + 6, y + 5, MUTED, false);
        }
        g.disableScissor();

        if (hovered != null) { shown = hovered; shownState = hoveredState; }
        if (shown != null) card(g, width / 2 - 6 - CW, shown, shownState);
        else hint(g, width / 2 - 6 - CW);

        super.render(g, mx, my, pt);
    }

    private int contentHeight(List<SlotView> view) {
        int h = 0;
        boolean anyPassive = false;
        for (SlotView v : view) {
            boolean passive = v.slot().startsWith("PASSIVE");
            if (passive && !anyPassive) { h += HEAD + 1; anyPassive = true; }
            if (!passive) h += HEAD + 1 + GAP;
            h += ROW + (passive ? 1 : 0);
            if (v.slot().equals(open)) h += (Math.max(1, v.options().size()) + (v.equipped() != null ? 1 : 0)) * (OPT + 1) + 2;
        }
        return h;
    }

    private int header(GuiGraphics g, int x, int y, String left, String right) {
        SaoDraw.round(g, x, y, PW, HEAD, HEAD_BG);
        g.drawString(font, left, x + 5, y + 3, WHITE, false);
        if (!right.isEmpty()) g.drawString(font, right, x + PW - 5 - font.width(right), y + 3, WHITE, false);
        return y + HEAD + 1;
    }

    /** Um espaço: o nome da habilidade, uma linha fina embaixo e o ícone à direita. Devolve a info se o mouse estiver em cima. */
    private Info slotRow(GuiGraphics g, int x, int y, SlotView v, int mx, int my) {
        boolean hover = mx >= x && mx < x + PW && my >= y && my < y + ROW && my >= 8 && my < height - 8;
        boolean isOpen = v.slot().equals(open);
        SaoDraw.round(g, x, y, PW, ROW, hover || isOpen ? ROW_HOVER : ROW_BG);
        Info e = v.equipped();
        if (e != null) {
            SaoDraw.fit(g, font, e.name(), x + 6, y + 4, PW - 34, TEXT);
            g.fill(x + 6, y + ROW - 4, x + PW - 24, y + ROW - 3, TRACK);
            icon(g, e, x + PW - 19, y + 2, 14);
        } else {
            g.drawString(font, Component.literal("Espaço vazio").withStyle(ChatFormatting.ITALIC), x + 6, y + 5, MUTED, false);
        }
        String arrow = isOpen ? "▾" : "▸";
        if (e == null) g.drawString(font, arrow, x + PW - 10, y + 5, MUTED, false);
        hits.add(new Hit(x, y, PW, ROW, () -> open = isOpen ? null : v.slot()));
        return hover ? e : null;
    }

    /** As aprendidas do espaço aberto. Devolve {y final, info sob o mouse, estado}. */
    private Object[] options(GuiGraphics g, int x, int y, SlotView v, int mx, int my) {
        Info hovered = null;
        String state = "";
        int ox = x + 8, ow = PW - 8;
        y += 1;
        if (v.options().isEmpty()) {
            SaoDraw.round(g, ox, y, ow, OPT, 0xE6E9E9E9);
            g.drawString(font, "Nenhuma aprendida ainda", ox + 6, y + 4, MUTED, false);
            y += OPT + 1;
        }
        for (Info o : v.options()) {
            boolean equipped = v.equipped() != null && v.equipped().id().equals(o.id());
            boolean elsewhere = v.elsewhere().contains(o.id());
            boolean hover = mx >= ox && mx < ox + ow && my >= y && my < y + OPT && my >= 8 && my < height - 8;
            SaoDraw.round(g, ox, y, ow, OPT, equipped ? SEL_BG : hover ? ROW_HOVER : ROW_BG);
            icon(g, o, ox + 3, y + 2, 12);
            SaoDraw.fit(g, font, o.name(), ox + 19, y + 4, ow - 60, equipped ? WHITE : TEXT);
            String tag = equipped ? "Equipada" : elsewhere ? "Em uso" : "";
            if (!tag.isEmpty()) g.drawString(font, tag, ox + ow - 5 - font.width(tag), y + 4, equipped ? WHITE : MUTED, false);
            if (hover) { hovered = o; state = equipped ? "equipped" : elsewhere ? "other" : "free"; }
            if (!equipped) {
                String slot = v.slot();
                hits.add(new Hit(ox, y, ow, OPT, () -> ClientLoadout.equip(slot, o.id())));
            }
            y += OPT + 1;
        }
        if (v.equipped() != null) {
            boolean hover = mx >= ox && mx < ox + ow && my >= y && my < y + OPT;
            SaoDraw.round(g, ox, y, ow, OPT, hover ? 0xF2F3C9C9 : 0xE6E9E9E9);
            g.drawString(font, "✕ Remover do espaço", ox + 6, y + 4, hover ? 0xFFB03030 : MUTED, false);
            String slot = v.slot();
            hits.add(new Hit(ox, y, ow, OPT, () -> ClientLoadout.clear(slot)));
            y += OPT + 1;
        }
        return new Object[]{y + 1, hovered, state};
    }

    private void icon(GuiGraphics g, Info i, int x, int y, int size) {
        if (i.icon() == null) return;
        try {
            g.blit(i.icon(), x, y, size, size, 0, 0, 1, 1, 1, 1);
        } catch (RuntimeException ignored) {
        }
    }

    /** Cartão da esquerda, como o da referência: nome, tipo, ícone, custos e a descrição. */
    private void card(GuiGraphics g, int x, Info i, String state) {
        List<FormattedCharSequence> desc = describe(i.description(), CW - 14);
        String stats = String.join("  ·  ", i.stats());
        int descH = desc.size() * 10 + 10;
        int h = 18 + 12 + 40 + (stats.isEmpty() ? 0 : 12) + descH + 22;
        int y = Math.max(10, (height - h) / 2);

        g.fill(x + 3, y + 3, x + CW + 3, y + h + 3, 0x30000000);
        SaoDraw.round(g, x, y, CW, h, 0xF7F7F7F7);
        int cy = y + 6;
        String name = i.name();
        SaoDraw.fit(g, font, name, x + (CW - Math.min(font.width(name), CW - 12)) / 2, cy, CW - 12, TEXT);
        cy += 12;
        g.fill(x + 8, cy, x + CW - 8, cy + 1, 0xFFBDBDBD);
        cy += 4;
        String type = typeOf(i);
        g.drawString(font, type, x + (CW - font.width(type)) / 2, cy, BLUE, false);
        cy += 12;
        // Ícone grande com um anel claro, como o emblema da referência.
        int cx = x + CW / 2;
        g.fill(cx - 18, cy, cx + 18, cy + 36, 0xFFE8F4FA);
        SaoDraw.round(g, cx - 18, cy, 36, 36, 0xFFDCEEF7);
        icon(g, i, cx - 16, cy + 2, 32);
        cy += 40;
        if (!stats.isEmpty()) {
            SaoDraw.fit(g, font, stats, x + Math.max(6, (CW - font.width(stats)) / 2), cy, CW - 12, 0xFF6A6A6A);
            cy += 12;
        }
        g.fill(x, cy, x + CW, cy + descH, 0xFFE3E3E3);
        int ty = cy + 5;
        for (FormattedCharSequence line : desc) {
            g.drawString(font, line, x + 7, ty, TEXT, false);
            ty += 10;
        }
        cy += descH;
        String foot = switch (state) {
            case "equipped" -> "Equipada";
            case "other" -> "Em uso em outro espaço";
            case "free" -> "Clique para equipar";
            default -> "";
        };
        if (!foot.isEmpty()) {
            SaoDraw.round(g, x + 6, cy + 4, CW - 12, 14, state.equals("free") ? 0xFFB9BEC7 : 0xFFCFD3D9);
            g.drawString(font, foot, x + (CW - font.width(foot)) / 2, cy + 7, WHITE, false);
        }
    }

    private void hint(GuiGraphics g, int x) {
        List<FormattedCharSequence> lines = font.split(FormattedText.of(
                "Passe o mouse numa habilidade para ver a descrição. Clique num espaço para ver todas as que você aprendeu e trocar."), CW - 14);
        int h = lines.size() * 10 + 12;
        int y = (height - h) / 2;
        SaoDraw.round(g, x, y, CW, h, 0xE0F7F7F7);
        int ty = y + 6;
        for (FormattedCharSequence l : lines) {
            g.drawString(font, l, x + 7, ty, MUTED, false);
            ty += 10;
        }
    }

    private String typeOf(Info i) {
        String id = i.id();
        if (Minecraft.getInstance().player != null) {
            for (SlotView v : EpicFightLoadout.clientView(Minecraft.getInstance().player)) {
                for (Info o : v.options()) {
                    if (o.id().equals(id)) return v.slot().startsWith("PASSIVE") ? "Passiva" : v.label();
                }
            }
        }
        return "Habilidade";
    }

    /** Quebra a descrição; trechos entre §o e §r viram itálico cinza (a frase de efeito das habilidades). */
    private List<FormattedCharSequence> describe(String text, int width) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (String para : text.split("\n", -1)) {
            boolean italic = para.contains("§o");
            String clean = ChatFormatting.stripFormatting(para);
            if (clean == null || clean.isBlank()) {
                if (!out.isEmpty()) out.add(FormattedCharSequence.EMPTY);
                continue;
            }
            Style style = italic ? Style.EMPTY.withItalic(true).withColor(0x707070) : Style.EMPTY;
            out.addAll(font.split(FormattedText.of(clean, style), width));
        }
        while (!out.isEmpty() && out.get(out.size() - 1) == FormattedCharSequence.EMPTY) out.remove(out.size() - 1);
        return out;
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && my >= 8 && my < height - 8) {
            for (Hit h : hits) {
                if (h.in(mx, my)) {
                    h.action().run();
                    Minecraft.getInstance().getSoundManager().play(
                            net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1F, 0.6F));
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scrollTarget -= (float) delta * 20F;
        return true;
    }
}
