package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.progression.AttributeType;
import io.github.raffasanttos.aincradmarket.progression.Attributes;
import io.github.raffasanttos.aincradmarket.progression.unique.UniqueSkill;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tela de Atributos e Habilidades únicas, no visual dos menus do SAO (painel claro, chapado, destaque dourado)
 * com a organização do Just Leveling: uma grade de atributos e, ao clicar num deles, a página dele com os bônus
 * passivos e as habilidades únicas que ele abre (com nível e liga/desliga).
 *
 * O tamanho acompanha a janela; a grade troca de 2 para 4 colunas quando sobra largura.
 */
public class AttributesScreen extends Screen {
    private static final NumberFormat FMT = NumberFormat.getIntegerInstance(new Locale("pt", "BR"));
    private static final int HEADER_H = 50, TAB_H = 14;
    private static final int XP_BG = 0xFFDADADA, XP_FILL = 0xFF2ADDF5, XP_FILL2 = 0xFF8AF0FF;
    private static final int CARD_SHADOW = 0x22000000, LOCKED = 0xFFB8B8B8, ON_GLOW = 0xFFF5C24A, OFF_RING = 0xFFC8C8C8;
    private static final int BLUE = 0xFF2A8FC4;

    private static final Map<AttributeType, ItemStack> ICONS = new EnumMap<>(AttributeType.class);

    static {
        ICONS.put(AttributeType.VIG, new ItemStack(Items.GOLDEN_APPLE));
        ICONS.put(AttributeType.END, new ItemStack(Items.FEATHER));
        ICONS.put(AttributeType.VIT, new ItemStack(Items.IRON_CHESTPLATE));
        ICONS.put(AttributeType.FOR, new ItemStack(Items.IRON_SWORD));
        ICONS.put(AttributeType.DES, new ItemStack(Items.BOW));
        ICONS.put(AttributeType.INT, new ItemStack(Items.ENCHANTED_BOOK));
        ICONS.put(AttributeType.SOR, new ItemStack(Items.RABBIT_FOOT));
        ICONS.put(AttributeType.OFI, new ItemStack(Items.IRON_PICKAXE));
    }

    private final Screen parent;
    private final boolean animateOpen;
    /** null = grade de atributos; senão, a página do atributo. */
    private AttributeType page;
    private int px, py, pw, ph;
    /** Animações por tempo real (ms), não por tick: ficam suaves em qualquer FPS. */
    private long openedAt = -1, pageAt, lastFrame;
    private float dt;
    private int cols, cardW, cardH;
    private final float[] hover = new float[AttributeType.values().length];
    private final float[] tileHover = new float[UniqueSkill.values().length];
    private float shownProgress = -1;
    private UniqueSkill focused;
    private final List<FlatButton> spendButtons = new ArrayList<>();

    public AttributesScreen(Screen parent) {
        this(parent, true);
    }

    /** {@code animateOpen = false} quando vem da aba Árvores: troca sem a animação de abrir. */
    AttributesScreen(Screen parent, boolean animateOpen) {
        super(Component.literal("Atributos"));
        this.parent = parent;
        this.animateOpen = animateOpen;
    }

    // ---------------------------------------------------------------- layout

    @Override
    protected void init() {
        clearWidgets();
        spendButtons.clear();
        pw = Mth.clamp(width - 40, 300, 460);
        ph = Mth.clamp(height - 40, 230, 320);
        px = (width - pw) / 2;
        py = Math.max(TAB_H + 4, (height - ph) / 2 + TAB_H / 2);

        // Abas no topo, como as do JL, mas chapadas no estilo SAO.
        int tx = px;
        FlatButton attrTab = new FlatButton(tx, py - TAB_H, 64, TAB_H, Component.literal("Atributos"), () -> openPage(null)).selected(true);
        addRenderableWidget(attrTab);
        tx += 66;
        // Voltar: ao menu de onde a tela foi aberta (o do Aincrad UI) ou, pela tecla I, fecha.
        Component backLabel = Component.literal(parent != null ? "‹ Menu" : "Fechar ✕");
        addRenderableWidget(new FlatButton(px + pw - 64, py - TAB_H, 64, TAB_H, backLabel, () -> {
            click(0.9F);
            onClose();
        }));
        if (ClientProgression.canOpenSkills()) {
            addRenderableWidget(new FlatButton(tx, py - TAB_H, 64, TAB_H, Component.literal("Árvores"), () -> {
                click(1.0F);
                if (minecraft != null) minecraft.setScreen(new SkillTreeScreen(parent, false));
            }));
        }

        int bodyY = py + HEADER_H + 6, bodyH = ph - HEADER_H - 22;
        if (page == null) {
            // 2 colunas largas (como no JL); 4 só quando falta altura e sobra largura.
            cols = (bodyH >= 4 * 36 + 18 || pw < 430) ? 2 : 4;
            int rows = (AttributeType.values().length + cols - 1) / cols;
            cardW = (pw - 16 - (cols - 1) * 6) / cols;
            cardH = Mth.clamp((bodyH - (rows - 1) * 6) / rows, 30, 54);
            for (AttributeType t : AttributeType.values()) {
                int[] r = cardRect(t.ordinal());
                FlatButton b = new FlatButton(r[0] + cardW - 18, r[1] + 4, 14, 12, Component.literal("+"), () -> spend(t, hasShiftDown() ? 10 : 1));
                spendButtons.add(addRenderableWidget(b));
            }
        } else {
            addRenderableWidget(new FlatButton(px + 8, bodyY, 16, 14, Component.literal("‹"), () -> openPage(null)));
            int bx = px + pw - 8;
            for (int n : new int[]{10, 5, 1}) {
                int w = n == 1 ? 22 : 28;
                bx -= w;
                FlatButton b = new FlatButton(bx, bodyY, w, 14, Component.literal("+" + n), () -> spend(page, n));
                spendButtons.add(addRenderableWidget(b));
                bx -= 3;
            }
            if (focused == null || focused.attribute != page) {
                List<UniqueSkill> list = UniqueSkill.of(page);
                focused = list.isEmpty() ? null : list.get(0);
            }
        }
        refresh();
        if (openedAt < 0) {
            openedAt = animateOpen ? net.minecraft.Util.getMillis() : 0;
            if (animateOpen) click(1.6F);
        }
    }

    private int[] cardRect(int i) {
        int col = i % cols, row = i / cols;
        int x = px + 8 + col * (cardW + 6);
        int y = py + HEADER_H + 6 + row * (cardH + 6);
        return new int[]{x, y};
    }

    private void openPage(AttributeType t) {
        if (page == t) return;
        page = t;
        pageAt = net.minecraft.Util.getMillis();
        click(1.2F);
        init();
    }

    /** Chamado quando o servidor manda o estado novo. */
    public void refresh() {
        boolean can = ClientProgression.active() && ClientProgression.attributePoints() > 0;
        for (FlatButton b : spendButtons) b.active = can;
    }

    private void spend(AttributeType t, int n) {
        ClientProgression.spendAttribute(t.ordinal(), n);
        if (minecraft != null)
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F, 0.4F));
    }

    private void click(float pitch) {
        if (minecraft != null)
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4F));
    }

    @Override
    public void tick() {
    }

    // ---------------------------------------------------------------- desenho

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        long now = net.minecraft.Util.getMillis();
        dt = lastFrame == 0 ? 0F : Math.min(0.1F, (now - lastFrame) / 1000F);
        lastFrame = now;
        float open = ease(Mth.clamp((now - openedAt) / 220F, 0F, 1F));
        float scale = 0.92F + 0.08F * open;
        g.pose().pushPose();
        g.pose().translate(width / 2F, height / 2F, 0F);
        g.pose().scale(scale, scale, 1F);
        g.pose().translate(-width / 2F, -height / 2F, 0F);

        // Painel
        g.fill(px + 3, py + 3, px + pw + 3, py + ph + 3, 0x30000000);
        round(g, px, py, pw, ph, MarketScreen.PANEL);
        g.fill(px, py, px + pw, py + HEADER_H, MarketScreen.HEADER);
        g.fill(px + 6, py + HEADER_H, px + pw - 6, py + HEADER_H + 1, MarketScreen.LINE);

        if (!ClientProgression.active()) {
            drawHeaderPlain(g);
            Component off = Component.literal("O LV próprio está desligado neste mundo.");
            g.drawString(font, off, px + (pw - font.width(off)) / 2, py + HEADER_H + 20, MarketScreen.RED, false);
            g.pose().popPose();
            super.render(g, mx, my, pt);
            return;
        }
        drawHeader(g, pt);

        float slide = 1F - ease(Mth.clamp((now - pageAt) / 200F, 0F, 1F));
        g.pose().pushPose();
        g.pose().translate((page == null ? -1 : 1) * slide * 16F, 0F, 0F);
        List<Component> tip = page == null ? drawGrid(g, mx, my, pt) : drawPage(g, mx, my, pt);
        g.pose().popPose();

        String hint = page == null ? "Clique num atributo para ver as habilidades  •  Shift + [+]: +10"
                : "Clique numa habilidade para ligar ou desligar";
        g.drawString(font, hint, px + (pw - font.width(hint)) / 2, py + ph - 13, MarketScreen.TEXT_DIM, false);
        g.pose().popPose();

        super.render(g, mx, my, pt);
        if (tip != null && !tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, my);
    }

    private void drawHeaderPlain(GuiGraphics g) {
        g.drawString(font, title, px + (pw - font.width(title)) / 2, py + 8, MarketScreen.TEXT, false);
    }

    private void drawHeader(GuiGraphics g, float pt) {
        Minecraft mc = Minecraft.getInstance();
        int x = px + 10, y = py + 8;
        if (mc.player != null) {
            g.fill(x - 1, y - 1, x + 25, y + 25, MarketScreen.LINE);
            PlayerFaceRenderer.draw(g, mc.player.getSkinTextureLocation(), x, y, 24);
            String name = mc.player.getGameProfile().getName();
            g.drawString(font, name, x + 32, y + 1, MarketScreen.TEXT, false);
        }
        g.pose().pushPose();
        g.pose().translate(x + 32, y + 12, 0);
        g.pose().scale(1.25F, 1.25F, 1F);
        g.drawString(font, "LV " + FMT.format(ClientProgression.level()), 0, 0, MarketScreen.GOLD, false);
        g.pose().popPose();

        // Pontos: atributo e habilidade (gerais livres)
        int cx = px + pw - 10;
        cx = chip(g, cx, y, "Habilidade " + FMT.format(ClientProgression.skillPoints()), ClientProgression.skillPoints() > 0 ? BLUE : MarketScreen.TEXT_DIM);
        chip(g, cx - 4, y, "Atributo " + FMT.format(ClientProgression.attributePoints()),
                ClientProgression.attributePoints() > 0 ? MarketScreen.GOLD : MarketScreen.TEXT_DIM);

        // Barra de XP com animação até o valor real
        float target = ClientProgression.progress();
        if (shownProgress < 0 || shownProgress > target + 0.001F) shownProgress = target;
        shownProgress = Mth.lerp(1F - (float) Math.exp(-dt * 6), shownProgress, target);
        int barX = px + 10, barW = pw - 20, barY = py + HEADER_H - 10;
        g.fill(barX, barY, barX + barW, barY + 4, XP_BG);
        int fill = (int) (barW * shownProgress);
        g.fill(barX, barY, barX + fill, barY + 4, XP_FILL);
        g.fill(barX, barY, barX + fill, barY + 1, XP_FILL2);
        String xp = FMT.format(ClientProgression.xp()) + " / " + FMT.format(ClientProgression.xpNext()) + " XP";
        g.drawString(font, xp, px + pw - 10 - font.width(xp), barY - 10, MarketScreen.TEXT_DIM, false);
    }

    /** Etiqueta de pontos alinhada à direita em {@code right}; devolve a borda esquerda. */
    private int chip(GuiGraphics g, int right, int y, String text, int color) {
        int w = font.width(text) + 10;
        round(g, right - w, y, w, 13, MarketScreen.WHITE);
        g.fill(right - w, y + 12, right, y + 13, color);
        g.drawString(font, text, right - w + 5, y + 3, color, false);
        return right - w;
    }

    private List<Component> drawGrid(GuiGraphics g, int mx, int my, float pt) {
        List<Component> tip = null;
        for (AttributeType t : AttributeType.values()) {
            int i = t.ordinal();
            int[] r = cardRect(i);
            int x = r[0], y = r[1];
            boolean over = mx >= x && mx < x + cardW && my >= y && my < y + cardH && !overButton(mx, my);
            hover[i] = approach(hover[i], over ? 1F : 0F);
            float h = hover[i];
            int lift = Math.round(h * 1.5F);
            int level = ClientProgression.attribute(i);

            g.fill(x + 1, y + 2, x + cardW + 1, y + cardH + 2, CARD_SHADOW);
            round(g, x, y - lift, cardW, cardH, over ? MarketScreen.HOVER : MarketScreen.WHITE);
            int stripe = 2 + Math.round(h * 2);
            g.fill(x, y - lift + 1, x + stripe, y - lift + cardH - 1, MarketScreen.ACCENT);

            int iy = y - lift + (cardH - 20) / 2;
            item(g, ICONS.get(t), x + stripe + 4, iy, 1.25F);
            int tx = x + stripe + 28;
            g.drawString(font, t.name(), tx, y - lift + 5, MarketScreen.GOLD, false);
            if (cardH >= 40) fit(g, t.displayName, tx, y - lift + 16, cardW - (tx - x) - 24, MarketScreen.TEXT_DIM);
            if (cardH >= 48 && cardW >= 170) {
                fit(g, summary(t, level), tx, y - lift + 27, cardW - (tx - x) - 8, level > 0 ? MarketScreen.GREEN : MarketScreen.TEXT_DIM);
            }

            // valor grande
            g.pose().pushPose();
            String v = FMT.format(level);
            float s = 1.5F;
            g.pose().translate(x + cardW - 22 - font.width(v) * s, y - lift + cardH - 8 * s - 5, 0);
            g.pose().scale(s, s, 1F);
            g.drawString(font, v, 0, 0, MarketScreen.TEXT, false);
            g.pose().popPose();

            // habilidades únicas: um ponto por habilidade (cheio = aberta)
            int dx = tx;
            int dy = y - lift + cardH - 8;
            for (UniqueSkill u : UniqueSkill.of(t)) {
                boolean open = ClientProgression.uniqueUnlocked(u);
                int c = open ? (ClientProgression.uniqueEnabled(u) ? ON_GLOW : OFF_RING) : LOCKED;
                g.fill(dx, dy, dx + 4, dy + 4, open ? c : MarketScreen.LINE);
                if (!open) g.fill(dx + 1, dy + 1, dx + 3, dy + 3, MarketScreen.WHITE);
                dx += 6;
            }
            // eficiência do próximo ponto (soft cap)
            double eff = Attributes.nextPointEfficiency(level);
            int barW = cardW - stripe - 4;
            g.fill(x + stripe + 2, y - lift + cardH - 2, x + stripe + 2 + (int) (barW * eff), y - lift + cardH - 1,
                    eff >= 0.99 ? MarketScreen.GREEN : eff >= 0.5 ? MarketScreen.ACCENT : 0xFFE08040);

            if (over) tip = attributeTooltip(t);
        }
        return tip;
    }

    private boolean overButton(int mx, int my) {
        for (FlatButton b : spendButtons) if (b.isMouseOver(mx, my)) return true;
        return false;
    }

    private List<Component> drawPage(GuiGraphics g, int mx, int my, float pt) {
        AttributeType t = page;
        int level = ClientProgression.attribute(t.ordinal());
        int top = py + HEADER_H + 6;

        // Cabeçalho do atributo
        item(g, ICONS.get(t), px + 30, top - 3, 1.25F);
        g.drawString(font, t.displayName, px + 54, top, MarketScreen.TEXT, false);
        String sub = t.name() + " " + FMT.format(level) + "  •  rende " + Math.round(Attributes.nextPointEfficiency(level) * 100) + "%";
        g.drawString(font, sub, px + 54, top + 10, MarketScreen.TEXT_DIM, false);

        int colY = top + 26;
        int leftW = (pw - 24) * 9 / 20;
        int lx = px + 8, rx = lx + leftW + 8, rw = pw - 16 - leftW - 8;
        int colH = py + ph - 18 - colY;

        // Bônus passivos
        round(g, lx, colY, leftW, colH, MarketScreen.WHITE);
        g.drawString(font, "Bônus passivos", lx + 6, colY + 5, MarketScreen.GOLD, false);
        int ly = colY + 18;
        boolean any = false;
        for (Attributes.Effect fx : Attributes.effects()) {
            if (fx.type() != t || fx.resolve() == null) continue;
            any = true;
            double now = Attributes.effective(level) * fx.perPoint();
            double next = Attributes.effective(level + 1) * fx.perPoint() - now;
            String val = format(fx, now);
            g.drawString(font, val, lx + 6, ly, level > 0 ? MarketScreen.GREEN : MarketScreen.TEXT_DIM, false);
            fit(g, name(fx).getString(), lx + 10 + font.width(val), ly, leftW - 16 - font.width(val), MarketScreen.TEXT);
            g.drawString(font, "próximo " + format(fx, next), lx + 10 + font.width(val), ly + 9, MarketScreen.TEXT_DIM, false);
            ly += 21;
            if (ly > colY + colH - 12) break;
        }
        if (!any) g.drawString(font, "Nenhum efeito (mods ausentes?)", lx + 6, ly, MarketScreen.TEXT_DIM, false);

        // Habilidades únicas
        round(g, rx, colY, rw, colH, MarketScreen.WHITE);
        g.drawString(font, "Habilidades únicas", rx + 6, colY + 5, MarketScreen.GOLD, false);
        List<UniqueSkill> skills = UniqueSkill.of(t);
        int tile = 26, gap = 6;
        int tx = rx + 8, ty = colY + 18;
        List<Component> tip = null;
        for (UniqueSkill u : skills) {
            boolean over = mx >= tx && mx < tx + tile && my >= ty && my < ty + tile;
            if (over) focused = u;
            tileHover[u.ordinal()] = approach(tileHover[u.ordinal()], over ? 1F : 0F);
            drawTile(g, u, level, tx, ty, tile, tileHover[u.ordinal()], u == focused);
            if (over) tip = skillTooltip(u, level);
            tx += tile + gap;
        }

        // Detalhe da habilidade em foco
        if (focused != null) {
            int dy = ty + tile + 10;
            g.fill(rx + 6, dy - 4, rx + rw - 6, dy - 3, MarketScreen.LINE);
            boolean open = ClientProgression.uniqueUnlocked(focused);
            boolean on = ClientProgression.uniqueEnabled(focused);
            g.drawString(font, focused.displayName, rx + 6, dy, MarketScreen.TEXT, false);
            String state = !open ? "Requer " + t.name() + " " + focused.requirement
                    : (on ? "Ligada" : "Desligada") + "  •  Lv " + FMT.format(focused.skillLevel(level));
            g.drawString(font, state, rx + 6, dy + 10, !open ? MarketScreen.RED : on ? MarketScreen.GREEN : MarketScreen.TEXT_DIM, false);
            int wy = dy + 24;
            for (FormattedCharSequence line : font.split(FormattedText.of(focused.describe(level)), rw - 12)) {
                if (wy > colY + colH - 10) break;
                g.drawString(font, line, rx + 6, wy, MarketScreen.TEXT, false);
                wy += 10;
            }
            if (!open && level < focused.requirement) {
                String need = "Faltam " + (focused.requirement - level) + " pontos";
                if (wy + 2 <= colY + colH - 10) g.drawString(font, need, rx + 6, wy + 2, MarketScreen.TEXT_DIM, false);
            }
        }
        return tip;
    }

    private void drawTile(GuiGraphics g, UniqueSkill u, int level, int x, int y, int size, float h, boolean focus) {
        boolean open = ClientProgression.uniqueUnlocked(u);
        boolean on = ClientProgression.uniqueEnabled(u);
        int ring = !open ? LOCKED : on ? ON_GLOW : OFF_RING;
        int lift = Math.round(h * 1.5F);
        y -= lift;
        if (focus || h > 0.05F) g.fill(x - 2, y - 2, x + size + 2, y + size + 2, (Math.round(0x60 * Math.max(h, focus ? 0.6F : 0)) << 24) | 0xF5C24A);
        round(g, x, y, size, size, ring);
        g.fill(x + 2, y + 2, x + size - 2, y + size - 2, open ? (on ? 0xFFFFF6DA : 0xFFF2F2F2) : 0xFFE4E4E4);
        item(g, stack(u), x + (size - 16) / 2, y + (size - 16) / 2 - 1, 1F);
        if (!open) {
            g.fill(x + 2, y + 2, x + size - 2, y + size - 2, 0x99E4E4E4);
            String req = String.valueOf(u.requirement);
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.drawString(font, req, x + size - 2 - font.width(req), y + size - 9, MarketScreen.RED, false);
            g.pose().popPose();
        } else {
            String lv = "Lv" + u.skillLevel(level);
            g.pose().pushPose();
            g.pose().translate(x + size - 1, y + size - 6, 200);
            g.pose().scale(0.6F, 0.6F, 1F);
            g.drawString(font, lv, -font.width(lv), 0, on ? MarketScreen.GOLD : MarketScreen.TEXT_DIM, false);
            g.pose().popPose();
        }
    }

    private static ItemStack stack(UniqueSkill u) {
        var item = BuiltInRegistries.ITEM.get(new ResourceLocation(u.icon));
        return new ItemStack(item == Items.AIR ? Items.BOOK : item);
    }

    private void item(GuiGraphics g, ItemStack s, int x, int y, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1F);
        g.renderItem(s, 0, 0);
        g.pose().popPose();
    }

    /**
     * Texto numa largura fixa: encolhe até 70% para caber inteiro; só se nem assim couber, corta com "…".
     * O texto menor fica centrado na mesma linha.
     */
    private void fit(GuiGraphics g, String text, int x, int y, int maxW, int color) {
        int w = font.width(text);
        if (w <= maxW) {
            g.drawString(font, text, x, y, color, false);
            return;
        }
        float scale = Math.max(0.7F, (float) maxW / w);
        String shown = text;
        if (w * scale > maxW) shown = font.plainSubstrByWidth(text, (int) (maxW / scale) - font.width("…")) + "…";
        g.pose().pushPose();
        g.pose().translate(x, y + (8 - 8 * scale) / 2F, 0);
        g.pose().scale(scale, scale, 1F);
        g.drawString(font, shown, 0, 0, color, false);
        g.pose().popPose();
    }

    /** Retângulo com cantos cortados (1 px), o "arredondado" dos menus do SAO. */
    private static void round(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 1, y, x + w - 1, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** Aproxima do alvo com a mesma velocidade em qualquer FPS (meia-vida ~45 ms). */
    private float approach(float current, float target) {
        return Mth.lerp(1F - (float) Math.exp(-dt * 15), current, target);
    }

    private static float ease(float t) {
        float u = 1 - t;
        return 1 - u * u * u;
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0 || !ClientProgression.active()) return false;
        if (page == null) {
            for (AttributeType t : AttributeType.values()) {
                int[] r = cardRect(t.ordinal());
                if (mx >= r[0] && mx < r[0] + cardW && my >= r[1] && my < r[1] + cardH) {
                    openPage(t);
                    return true;
                }
            }
        } else {
            int colY = py + HEADER_H + 6 + 26;
            int leftW = (pw - 24) * 9 / 20;
            int tx = px + 8 + leftW + 8 + 8, ty = colY + 18;
            for (UniqueSkill u : UniqueSkill.of(page)) {
                if (mx >= tx && mx < tx + 26 && my >= ty - 2 && my < ty + 26) {
                    focused = u;
                    if (ClientProgression.uniqueUnlocked(u)) {
                        ClientProgression.toggleUnique(u);
                        click(ClientProgression.uniqueEnabled(u) ? 1.5F : 0.8F);
                    } else {
                        click(0.6F);
                    }
                    return true;
                }
                tx += 26 + 6;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (page != null && key == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE) {
            openPage(null);
            return true;
        }
        if (ProgressionKeys.OPEN_ATTRIBUTES.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (page != null) {
            AttributeType[] all = AttributeType.values();
            int i = Math.floorMod(page.ordinal() + (delta < 0 ? 1 : -1), all.length);
            openPage(all[i]);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    // ---------------------------------------------------------------- textos

    /** Primeiro bônus do atributo, ou o resumo se ainda não tem pontos. */
    private static String summary(AttributeType t, int level) {
        if (level <= 0) return t.summary;
        for (Attributes.Effect fx : Attributes.effects()) {
            if (fx.type() != t || fx.resolve() == null) continue;
            return format(fx, Attributes.effective(level) * fx.perPoint()) + " " + name(fx).getString();
        }
        return t.summary;
    }

    private static List<Component> attributeTooltip(AttributeType t) {
        int level = ClientProgression.attribute(t.ordinal());
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(t.displayName + " " + level).withStyle(s -> s.withColor(0xF5C24A)));
        for (Attributes.Effect fx : Attributes.effects()) {
            if (fx.type() != t || fx.resolve() == null) continue;
            double now = Attributes.effective(level) * fx.perPoint();
            lines.add(Component.literal(format(fx, now) + " " + name(fx).getString()).withStyle(s -> s.withColor(0xDDDDDD)));
        }
        int open = 0, total = 0;
        for (UniqueSkill u : UniqueSkill.of(t)) {
            total++;
            if (ClientProgression.uniqueUnlocked(u)) open++;
        }
        int o = open, tt = total;
        lines.add(Component.literal("Habilidades únicas: " + o + "/" + tt).withStyle(s -> s.withColor(0x8AD0F0)));
        return lines;
    }

    private static List<Component> skillTooltip(UniqueSkill u, int level) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(u.displayName).withStyle(s -> s.withColor(0x55FFFF)));
        boolean open = ClientProgression.uniqueUnlocked(u);
        if (!open) lines.add(Component.literal("Requer " + u.attribute.name() + " " + u.requirement).withStyle(s -> s.withColor(0xFF6060)));
        else if (ClientProgression.uniqueEnabled(u)) lines.add(Component.literal("Ligada  (clique para desligar)").withStyle(s -> s.withColor(0x60FF60)));
        else lines.add(Component.literal("Desligada  (clique para ligar)").withStyle(s -> s.withColor(0xFF6060)));
        return lines;
    }

    private static Component name(Attributes.Effect fx) {
        Attribute a = fx.resolve();
        return a == null ? Component.literal(fx.attribute().toString()) : Component.translatable(a.getDescriptionId());
    }

    /** Soma em número; multiplicador e atributos percentuais (Apothic, resistência a repulsão) em %. */
    private static String format(Attributes.Effect fx, double v) {
        boolean percent = fx.op() != AttributeModifier.Operation.ADDITION
                || fx.attribute().getNamespace().equals("attributeslib")
                || fx.attribute().getPath().endsWith("knockback_resistance");
        String sign = v >= 0 ? "+" : "";
        if (percent) return sign + trim(v * 100) + "%";
        return sign + trim(v);
    }

    private static String trim(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) return String.valueOf((long) Math.rint(v));
        return String.format(Locale.ROOT, Math.abs(v) < 1 ? "%.2f" : "%.1f", v).replace('.', ',');
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent instanceof AttributesScreen || parent instanceof SkillTreeScreen ? null : parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
