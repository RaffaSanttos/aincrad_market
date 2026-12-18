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
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tela de Atributos no jeito do "Subir de nível" do Dark Souls, com o visual claro dos menus do SAO:
 * à esquerda, os 8 atributos numa coluna (atual » novo, com - e +); os pontos ficam pendentes até o
 * jogador confirmar, num popup do SAO. À direita, o atributo selecionado: o que cada efeito vale agora
 * e o que passa a valer, e as habilidades únicas dele (com liga/desliga).
 */
public class AttributesScreen extends Screen {
    private static final NumberFormat FMT = NumberFormat.getIntegerInstance(new Locale("pt", "BR"));
    private static final int HEADER_H = 50, TAB_H = 14, BTN = 12;
    private static final int XP_BG = 0xFFDADADA, XP_FILL = 0xFF2ADDF5, XP_FILL2 = 0xFF8AF0FF;
    private static final int LOCKED = 0xFFB8B8B8, ON_GLOW = 0xFFF5C24A, OFF_RING = 0xFFC8C8C8;
    private static final int BLUE = 0xFF2A8FC4, SELECT = 0xFFFFF1CC;
    private static final String ARROW = "»";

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

    /** Lembra o atributo selecionado entre aberturas da tela. */
    private static AttributeType lastSelected = AttributeType.VIG;

    private final Screen parent;
    private final boolean animateOpen;
    private AttributeType selected = lastSelected;
    /** Pontos distribuídos mas ainda não confirmados, por atributo. */
    private final int[] pending = new int[AttributeType.values().length];

    private int px, py, pw, ph;
    private int sx, sw, lx, lw, rx, rw, bodyY, bodyBottom, listTop, rowH;
    /** Coluna de status (totais do personagem) só quando a tela é larga o bastante. */
    private boolean showStatus;
    private int tileX0 = -1, tileY = -1, tilesPerRow = 1;
    /** Animações por tempo real (ms), não por tick: ficam suaves em qualquer FPS. */
    private long openedAt = -1, selectAt, lastFrame;
    private float dt;
    private float barY = -1, shownProgress = -1;
    private final float[] rowHover = new float[AttributeType.values().length];
    private final float[] tileHover = new float[UniqueSkill.values().length];
    private UniqueSkill focused;
    private final List<FlatButton> minus = new ArrayList<>(), plus = new ArrayList<>();
    private FlatButton confirm, clear;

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
        minus.clear();
        plus.clear();
        pw = Mth.clamp(width - 40, 320, 660);
        ph = Mth.clamp(height - 40, 240, 330);
        px = (width - pw) / 2;
        py = Math.max(TAB_H + 4, (height - ph) / 2 + TAB_H / 2);

        // Abas no topo, chapadas no estilo SAO.
        addRenderableWidget(new FlatButton(px, py - TAB_H, 64, TAB_H, Component.literal("Atributos"), () -> {}).selected(true));
        if (ClientProgression.canOpenSkills()) {
            addRenderableWidget(new FlatButton(px + 66, py - TAB_H, 64, TAB_H, Component.literal("Árvores"), () -> {
                click(1.0F);
                if (minecraft != null) minecraft.setScreen(new SkillTreeScreen(parent, false));
            }));
        }
        // Voltar: ao menu de onde a tela foi aberta (o do Aincrad UI) ou, pela tecla I, fecha.
        Component backLabel = Component.literal(parent != null ? "‹ Menu" : "Fechar ✕");
        addRenderableWidget(new FlatButton(px + pw - 64, py - TAB_H, 64, TAB_H, backLabel, () -> {
            click(0.9F);
            onClose();
        }));

        bodyY = py + HEADER_H + 6;
        bodyBottom = py + ph - 18;
        showStatus = pw >= 470;
        sx = px + 8;
        sw = showStatus ? Mth.clamp(pw * 27 / 100, 130, 175) : 0;
        lx = showStatus ? sx + sw + 6 : px + 8;
        lw = Mth.clamp((px + pw - 8 - lx) * 52 / 100, 170, 230);
        rx = lx + lw + 6;
        rw = px + pw - 8 - rx;
        listTop = bodyY + 32;
        int btnY = bodyBottom - 18;
        rowH = Mth.clamp((btnY - 4 - listTop) / AttributeType.values().length, 13, 20);

        for (AttributeType t : AttributeType.values()) {
            int y = rowY(t.ordinal()) + (rowH - BTN) / 2;
            int plusX = lx + lw - 4 - BTN, minusX = plusX - BTN - 2;
            minus.add(addRenderableWidget(new FlatButton(minusX, y, BTN, BTN, Component.literal("-"), () -> adjust(t, hasShiftDown() ? -10 : -1))));
            plus.add(addRenderableWidget(new FlatButton(plusX, y, BTN, BTN, Component.literal("+"), () -> adjust(t, hasShiftDown() ? 10 : 1))));
        }
        int half = (lw - 12) / 2;
        confirm = addRenderableWidget(new FlatButton(lx + 4, btnY, half, 14, Component.literal("Confirmar"), this::askConfirm));
        clear = addRenderableWidget(new FlatButton(lx + 8 + half, btnY, half, 14, Component.literal("Limpar"), () -> {
            if (pendingTotal() > 0) click(0.8F);
            java.util.Arrays.fill(pending, 0);
            refresh();
        }));

        refresh();
        if (openedAt < 0) {
            openedAt = animateOpen ? net.minecraft.Util.getMillis() : 0;
            if (animateOpen) click(1.6F);
        }
    }

    private int rowY(int i) {
        return listTop + i * rowH;
    }

    /** Chamado quando o servidor manda o estado novo (e depois de cada mudança local). */
    public void refresh() {
        boolean on = ClientProgression.active();
        long left = ClientProgression.attributePoints() - pendingTotal();
        if (left < 0) java.util.Arrays.fill(pending, 0); // os pontos mudaram no servidor: recomeça
        left = ClientProgression.attributePoints() - pendingTotal();
        for (int i = 0; i < pending.length; i++) {
            if (i < plus.size()) plus.get(i).active = on && left > 0;
            if (i < minus.size()) minus.get(i).active = on && pending[i] > 0;
        }
        if (confirm != null) confirm.active = on && pendingTotal() > 0;
        if (clear != null) clear.active = on && pendingTotal() > 0;
    }

    private int pendingTotal() {
        int s = 0;
        for (int p : pending) s += p;
        return s;
    }

    private void adjust(AttributeType t, int n) {
        select(t);
        int i = t.ordinal();
        long left = ClientProgression.attributePoints() - pendingTotal();
        int next = (int) Mth.clamp((long) pending[i] + n, 0, pending[i] + Math.max(0, left));
        if (next == pending[i]) {
            click(0.6F);
            return;
        }
        pending[i] = next;
        if (minecraft != null)
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), n > 0 ? 1.5F : 1.1F, 0.35F));
        refresh();
    }

    private void select(AttributeType t) {
        if (selected == t) return;
        selected = t;
        lastSelected = t;
        selectAt = net.minecraft.Util.getMillis();
        List<UniqueSkill> list = UniqueSkill.of(t);
        focused = list.isEmpty() ? null : list.get(0);
    }

    private void askConfirm() {
        if (pendingTotal() <= 0 || minecraft == null) return;
        List<String> parts = new ArrayList<>();
        for (AttributeType t : AttributeType.values())
            if (pending[t.ordinal()] > 0) parts.add(pending[t.ordinal()] + " em " + t.displayName);
        String list = parts.size() == 1 ? parts.get(0)
                : String.join(", ", parts.subList(0, parts.size() - 1)) + " e " + parts.get(parts.size() - 1);
        Component msg = Component.literal("Colocar " + list + "? Depois de confirmar, os pontos não voltam.");
        minecraft.setScreen(new SaoConfirmScreen(this, Component.literal("Gastar pontos"), msg, yes -> {
            if (yes) commit();
            minecraft.setScreen(this);
        }));
    }

    private void commit() {
        for (AttributeType t : AttributeType.values()) {
            int n = pending[t.ordinal()];
            if (n > 0) ClientProgression.spendAttribute(t.ordinal(), n);
        }
        java.util.Arrays.fill(pending, 0);
        if (minecraft != null)
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.3F, 0.5F));
    }

    private void click(float pitch) {
        if (minecraft != null)
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4F));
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

        g.fill(px + 3, py + 3, px + pw + 3, py + ph + 3, 0x30000000);
        round(g, px, py, pw, ph, MarketScreen.PANEL);
        g.fill(px, py, px + pw, py + HEADER_H, MarketScreen.HEADER);
        g.fill(px + 6, py + HEADER_H, px + pw - 6, py + HEADER_H + 1, MarketScreen.LINE);

        List<Component> tip = null;
        if (!ClientProgression.active()) {
            g.drawString(font, title, px + (pw - font.width(title)) / 2, py + 8, MarketScreen.TEXT, false);
            Component off = Component.literal("O LV próprio está desligado neste mundo.");
            g.drawString(font, off, px + (pw - font.width(off)) / 2, py + HEADER_H + 20, MarketScreen.RED, false);
        } else {
            drawHeader(g);
            if (showStatus) drawStatus(g);
            drawList(g, mx, my);
            float slide = 1F - ease(Mth.clamp((now - selectAt) / 180F, 0F, 1F));
            g.pose().pushPose();
            g.pose().translate(slide * 10F, 0F, 0F);
            tip = drawDetail(g, mx, my);
            g.pose().popPose();
            String hint = "Setas: escolher e distribuir  •  Shift: 10 pontos  •  Enter: confirmar";
            fit(g, hint, px + 8, py + ph - 13, pw - 16, MarketScreen.TEXT_DIM, true);
        }
        g.pose().popPose();

        super.render(g, mx, my, pt);
        if (tip != null && !tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, my);
    }

    private void drawHeader(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        int x = px + 10, y = py + 8;
        if (mc.player != null) {
            g.fill(x - 1, y - 1, x + 25, y + 25, MarketScreen.LINE);
            PlayerFaceRenderer.draw(g, mc.player.getSkinTextureLocation(), x, y, 24);
            g.drawString(font, mc.player.getGameProfile().getName(), x + 32, y + 1, MarketScreen.TEXT, false);
        }
        g.pose().pushPose();
        g.pose().translate(x + 32, y + 12, 0);
        g.pose().scale(1.25F, 1.25F, 1F);
        g.drawString(font, "LV " + FMT.format(ClientProgression.level()), 0, 0, MarketScreen.GOLD, false);
        g.pose().popPose();

        long left = ClientProgression.attributePoints() - pendingTotal();
        int cx = px + pw - 10;
        cx = chip(g, cx, y, "Habilidade " + FMT.format(ClientProgression.skillPoints()), ClientProgression.skillPoints() > 0 ? BLUE : MarketScreen.TEXT_DIM);
        chip(g, cx - 4, y, "Atributo " + FMT.format(left), left > 0 ? MarketScreen.GOLD : MarketScreen.TEXT_DIM);

        float target = ClientProgression.progress();
        if (shownProgress < 0 || shownProgress > target + 0.001F) shownProgress = target;
        shownProgress = Mth.lerp(1F - (float) Math.exp(-dt * 6), shownProgress, target);
        int barX = px + 10, barW = pw - 20, by = py + HEADER_H - 10;
        g.fill(barX, by, barX + barW, by + 4, XP_BG);
        int fill = (int) (barW * shownProgress);
        g.fill(barX, by, barX + fill, by + 4, XP_FILL);
        g.fill(barX, by, barX + fill, by + 1, XP_FILL2);
        String xp = FMT.format(ClientProgression.xp()) + " / " + FMT.format(ClientProgression.xpNext()) + " XP";
        g.drawString(font, xp, px + pw - 10 - font.width(xp), by - 10, MarketScreen.TEXT_DIM, false);
    }

    /** Etiqueta de pontos alinhada à direita em {@code right}; devolve a borda esquerda. */
    private int chip(GuiGraphics g, int right, int y, String text, int color) {
        int w = font.width(text) + 10;
        round(g, right - w, y, w, 13, MarketScreen.WHITE);
        g.fill(right - w, y + 12, right, y + 13, color);
        g.drawString(font, text, right - w + 5, y + 3, color, false);
        return right - w;
    }

    /**
     * Coluna de status: o valor total de cada atributo do jogo que os pontos mexem (vida máxima, estamina,
     * armadura...), contando tudo (base, equipamento, árvores). Com pontos pendentes, mostra "agora » depois".
     */
    private void drawStatus(GuiGraphics g) {
        round(g, sx, bodyY, sw, bodyBottom - bodyY, MarketScreen.WHITE);
        g.drawString(font, "Status", sx + 6, bodyY + 6, MarketScreen.GOLD, false);
        g.fill(sx + 4, bodyY + 16, sx + sw - 4, bodyY + 17, MarketScreen.LINE);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        int[] next = new int[pending.length];
        for (int i = 0; i < next.length; i++) next[i] = ClientProgression.attribute(i) + pending[i];

        // Um atributo do jogo por linha, na ordem do config, sem repetir
        Map<ResourceLocation, List<Attributes.Effect>> byAttr = new java.util.LinkedHashMap<>();
        for (Attributes.Effect fx : Attributes.effects())
            if (fx.resolve() != null) byAttr.computeIfAbsent(fx.attribute(), k -> new ArrayList<>()).add(fx);

        int y = bodyY + 21, right = sx + sw - 6;
        for (Map.Entry<ResourceLocation, List<Attributes.Effect>> e : byAttr.entrySet()) {
            if (y > bodyBottom - 10) break;
            Attribute attr = e.getValue().get(0).resolve();
            AttributeInstance inst = mc.player.getAttribute(attr);
            if (inst == null) continue;
            boolean mine = e.getValue().stream().anyMatch(fx -> fx.type() == selected);
            if (mine) g.fill(sx + 2, y - 1, sx + 4, y + 9, MarketScreen.ACCENT);

            double now, then;
            boolean dynamic = PuffishValues.dynamic(attr);
            boolean additive = e.getValue().stream().allMatch(fx -> fx.op() == AttributeModifier.Operation.ADDITION);
            if (dynamic) {
                // Pufferfish: getValue() é NaN de propósito. Mostra o efeito sobre 100% (multiplicadores)
                // ou sobre 0 (somas, como a fortuna), e prevê somando o que os pontos pendentes mudam.
                now = PuffishValues.apply(attr, mc.player, additive ? 0 : 1);
                then = now;
                for (Attributes.Effect fx : e.getValue()) {
                    int i = fx.type().ordinal();
                    then += (Attributes.effective(next[i]) - Attributes.effective(ClientProgression.attribute(i))) * fx.perPoint();
                }
            } else {
                now = inst.getValue();
                then = predict(inst, e.getValue(), next);
            }
            boolean percent = dynamic ? !additive : isPercent(e.getKey());
            String nowText = value(now, percent, dynamic && additive);
            boolean changes = Math.abs(then - now) > 1e-6;
            int nameRight;
            if (changes) {
                String thenText = value(then, percent, dynamic && additive);
                int afterW = font.width(thenText), arrowW = font.width(ARROW) + 6;
                g.drawString(font, thenText, right - afterW, y, BLUE, false);
                g.drawString(font, ARROW, right - afterW - arrowW + 3, y, MarketScreen.TEXT_DIM, false);
                int beforeRight = right - afterW - arrowW;
                g.drawString(font, nowText, beforeRight - font.width(nowText), y, MarketScreen.TEXT_DIM, false);
                nameRight = beforeRight - font.width(nowText) - 4;
            } else {
                g.drawString(font, nowText, right - font.width(nowText), y, MarketScreen.TEXT, false);
                nameRight = right - font.width(nowText) - 4;
            }
            fit(g, Component.translatable(attr.getDescriptionId()).getString(), sx + 7, y, nameRight - (sx + 7),
                    mine ? MarketScreen.TEXT : MarketScreen.TEXT_DIM, false);
            y += 11;
        }
    }

    /**
     * O valor que o atributo terá com os níveis {@code next}: refaz a conta do jogo (base + somas, × base, × total)
     * trocando só os nossos modificadores, e mantendo os de equipamento, árvores e outros mods.
     */
    private static double predict(AttributeInstance inst, List<Attributes.Effect> ours, int[] next) {
        Map<java.util.UUID, Attributes.Effect> byId = new java.util.HashMap<>();
        for (Attributes.Effect fx : ours) byId.put(fx.uuid(), fx);
        double add = 0, base = 0, total = 1;
        java.util.Set<java.util.UUID> seen = new java.util.HashSet<>();
        List<AttributeModifier> mods = new ArrayList<>(inst.getModifiers());
        for (AttributeModifier m : mods) {
            Attributes.Effect fx = byId.get(m.getId());
            double amount = m.getAmount();
            if (fx != null) {
                seen.add(m.getId());
                amount = Attributes.effective(next[fx.type().ordinal()]) * fx.perPoint();
            }
            switch (m.getOperation()) {
                case ADDITION -> add += amount;
                case MULTIPLY_BASE -> base += amount;
                case MULTIPLY_TOTAL -> total *= 1 + amount;
            }
        }
        for (Attributes.Effect fx : ours) {
            if (seen.contains(fx.uuid())) continue; // ainda sem modificador (nível 0)
            double amount = Attributes.effective(next[fx.type().ordinal()]) * fx.perPoint();
            switch (fx.op()) {
                case ADDITION -> add += amount;
                case MULTIPLY_BASE -> base += amount;
                case MULTIPLY_TOTAL -> total *= 1 + amount;
            }
        }
        double d = inst.getBaseValue() + add;
        return inst.getAttribute().sanitizeValue((d + d * base) * total);
    }

    /** Valor total: atributos percentuais (Apothic, resistência a repulsão) em %, o resto em número. */
    private static String total(ResourceLocation id, double v) {
        return value(v, isPercent(id), false);
    }

    /** Atributos mostrados em %: os do Apothic, a resistência a repulsão e a regeneração de estamina (1 = 100%). */
    private static boolean isPercent(ResourceLocation id) {
        return id.getNamespace().equals("attributeslib") || id.getPath().endsWith("knockback_resistance")
                || id.getPath().equals("stamina_regen");
    }

    private static String value(double v, boolean percent, boolean bonus) {
        if (Double.isNaN(v)) return "—";
        if (percent) return trim(v * 100) + "%";
        return (bonus && v > 0 ? "+" : "") + trim(v);
    }

    /** Coluna do meio: pontos, os 8 atributos (atual » novo) e Confirmar/Limpar. */
    private void drawList(GuiGraphics g, int mx, int my) {
        round(g, lx, bodyY, lw, bodyBottom - bodyY, MarketScreen.WHITE);

        // Pontos: livres agora » depois de confirmar
        long have = ClientProgression.attributePoints();
        long after = have - pendingTotal();
        int valRight = lx + lw - 6 - 2 * BTN - 4;
        int beforeRight = valRight - 30;
        g.drawString(font, "Pontos", lx + 6, bodyY + 6, MarketScreen.TEXT, false);
        pair(g, FMT.format(have), FMT.format(after), beforeRight, valRight, bodyY + 6, after != have ? MarketScreen.RED : MarketScreen.TEXT);

        g.drawString(font, "Atributos", lx + 6, bodyY + 20, MarketScreen.GOLD, false);
        g.fill(lx + 4, listTop - 2, lx + lw - 4, listTop - 1, MarketScreen.LINE);

        // Faixa de seleção que desliza até a linha escolhida
        float targetY = rowY(selected.ordinal());
        if (barY < 0) barY = targetY;
        barY = approach(barY, targetY);
        int sy = Math.round(barY);
        g.fill(lx + 2, sy, lx + lw - 2, sy + rowH, SELECT);
        g.fill(lx + 2, sy, lx + 4, sy + rowH, MarketScreen.ACCENT);

        for (AttributeType t : AttributeType.values()) {
            int i = t.ordinal();
            int y = rowY(i);
            boolean over = mx >= lx && mx < valRight + 2 && my >= y && my < y + rowH;
            rowHover[i] = approach(rowHover[i], over && t != selected ? 1F : 0F);
            if (rowHover[i] > 0.02F) g.fill(lx + 2, y, lx + lw - 2, y + rowH, (Math.round(0x40 * rowHover[i]) << 24) | 0xF5C24A);

            int ty = y + (rowH - 8) / 2;
            item(g, ICONS.get(t), lx + 7, y + (rowH - 12) / 2, 0.75F);
            fit(g, t.displayName, lx + 22, ty, beforeRight - 22 - (lx + 22), t == selected ? MarketScreen.TEXT : MarketScreen.TEXT, false);

            int level = ClientProgression.attribute(i);
            int p = pending[i];
            pair(g, FMT.format(level), FMT.format(level + p), beforeRight, valRight, ty, p > 0 ? BLUE : MarketScreen.TEXT);
        }
    }

    /** "antes » depois" com os números alinhados à direita nas duas colunas. */
    private void pair(GuiGraphics g, String before, String after, int beforeRight, int afterRight, int y, int afterColor) {
        g.drawString(font, before, beforeRight - font.width(before), y, MarketScreen.TEXT_DIM, false);
        int mid = (beforeRight + afterRight - font.width(after)) / 2;
        g.drawString(font, ARROW, mid - font.width(ARROW) / 2 + 2, y, MarketScreen.TEXT_DIM, false);
        g.drawString(font, after, afterRight - font.width(after), y, afterColor, false);
    }

    /** Coluna da direita: o atributo selecionado, os efeitos (agora » depois) e as habilidades únicas. */
    private List<Component> drawDetail(GuiGraphics g, int mx, int my) {
        AttributeType t = selected;
        int i = t.ordinal();
        int level = ClientProgression.attribute(i);
        int next = level + pending[i];
        int bottom = bodyBottom;
        round(g, rx, bodyY, rw, bottom - bodyY, MarketScreen.WHITE);

        int y = bodyY + 6;
        item(g, ICONS.get(t), rx + 6, y - 1, 1.25F);
        g.drawString(font, t.displayName, rx + 30, y, MarketScreen.TEXT, false);
        String sub = t.name() + " " + FMT.format(level) + (next != level ? " " + ARROW + " " + FMT.format(next) : "")
                + "  •  próximo ponto rende " + Math.round(Attributes.nextPointEfficiency(next) * 100) + "%";
        fit(g, sub, rx + 30, y + 10, rw - 36, MarketScreen.TEXT_DIM, false);
        fit(g, t.summary, rx + 6, y + 24, rw - 12, MarketScreen.TEXT_DIM, false);

        // Efeitos: o bônus que este atributo dá agora » depois de confirmar
        y += 38;
        g.drawString(font, "Efeitos", rx + 6, y, MarketScreen.GOLD, false);
        g.fill(rx + 4, y + 10, rx + rw - 4, y + 11, MarketScreen.LINE);
        y += 14;
        int afterRight = rx + rw - 6, beforeRight = afterRight - 40;
        boolean any = false;
        for (Attributes.Effect fx : Attributes.effects()) {
            if (fx.type() != t || fx.resolve() == null) continue;
            if (y > bottom - 60) break;
            any = true;
            double now = Attributes.effective(level) * fx.perPoint();
            double then = Attributes.effective(next) * fx.perPoint();
            fit(g, name(fx).getString(), rx + 6, y, beforeRight - 44 - (rx + 6), MarketScreen.TEXT, false);
            pair(g, format(fx, now), format(fx, then), beforeRight, afterRight, y, then != now ? BLUE : MarketScreen.TEXT);
            y += 11;
        }
        if (!any) {
            g.drawString(font, "Nenhum efeito (mods ausentes?)", rx + 6, y, MarketScreen.TEXT_DIM, false);
            y += 11;
        }

        // Habilidades únicas
        List<UniqueSkill> skills = UniqueSkill.of(t);
        List<Component> tip = null;
        tileX0 = -1;
        if (skills.isEmpty()) return null;
        y += 4;
        g.drawString(font, "Habilidades únicas", rx + 6, y, MarketScreen.GOLD, false);
        g.fill(rx + 4, y + 10, rx + rw - 4, y + 11, MarketScreen.LINE);
        int tile = 22, gap = 5;
        tileX0 = rx + 6;
        tileY = y + 14;
        tilesPerRow = Math.max(1, (rw - 12 + gap) / (tile + gap));
        if (focused == null || focused.attribute != t) focused = skills.get(0);
        for (int k = 0; k < skills.size(); k++) {
            UniqueSkill u = skills.get(k);
            int tx = tileX0 + (k % tilesPerRow) * (tile + gap);
            int ty = tileY + (k / tilesPerRow) * (tile + gap);
            boolean over = mx >= tx && mx < tx + tile && my >= ty && my < ty + tile;
            if (over) focused = u;
            tileHover[u.ordinal()] = approach(tileHover[u.ordinal()], over ? 1F : 0F);
            drawTile(g, u, level, next, tx, ty, tile, tileHover[u.ordinal()], u == focused);
            if (over) tip = skillTooltip(u, next);
        }

        // Detalhe da habilidade em foco
        int rows = (skills.size() + tilesPerRow - 1) / tilesPerRow;
        int dy = tileY + rows * (tile + gap) - gap + 5;
        if (dy + 18 > bottom) return tip;
        boolean open = ClientProgression.uniqueUnlocked(focused);
        boolean opensNow = !open && next >= focused.requirement;
        boolean on = ClientProgression.uniqueEnabled(focused);
        g.drawString(font, focused.displayName, rx + 6, dy, MarketScreen.TEXT, false);
        String state = opensNow ? "Abre ao confirmar"
                : !open ? "Requer " + t.name() + " " + focused.requirement + "  •  faltam " + (focused.requirement - next)
                : (on ? "Ligada" : "Desligada") + "  •  Lv " + FMT.format(focused.skillLevel(next));
        int stateColor = opensNow ? BLUE : !open ? MarketScreen.RED : on ? MarketScreen.GREEN : MarketScreen.TEXT_DIM;
        fit(g, state, rx + 6, dy + 10, rw - 12, stateColor, false);
        int wy = dy + 22;
        for (FormattedCharSequence line : font.split(FormattedText.of(focused.describe(next)), rw - 12)) {
            if (wy > bottom - 10) break;
            g.drawString(font, line, rx + 6, wy, MarketScreen.TEXT, false);
            wy += 10;
        }
        return tip;
    }

    private void drawTile(GuiGraphics g, UniqueSkill u, int level, int next, int x, int y, int size, float h, boolean focus) {
        boolean open = ClientProgression.uniqueUnlocked(u);
        boolean opensNow = !open && next >= u.requirement;
        boolean on = ClientProgression.uniqueEnabled(u);
        int ring = opensNow ? BLUE : !open ? LOCKED : on ? ON_GLOW : OFF_RING;
        int lift = Math.round(h * 1.5F);
        y -= lift;
        if (focus || h > 0.05F) g.fill(x - 2, y - 2, x + size + 2, y + size + 2, (Math.round(0x60 * Math.max(h, focus ? 0.6F : 0)) << 24) | 0xF5C24A);
        round(g, x, y, size, size, ring);
        g.fill(x + 2, y + 2, x + size - 2, y + size - 2, open ? (on ? 0xFFFFF6DA : 0xFFF2F2F2) : 0xFFE4E4E4);
        item(g, stack(u), x + (size - 16) / 2, y + (size - 16) / 2, 1F);
        if (!open && !opensNow) {
            g.fill(x + 2, y + 2, x + size - 2, y + size - 2, 0x99E4E4E4);
            // Requisito pequeno no canto, para não cobrir o ícone
            String req = String.valueOf(u.requirement);
            g.pose().pushPose();
            g.pose().translate(x + size - 1, y + size - 6, 200);
            g.pose().scale(0.6F, 0.6F, 1F);
            g.drawString(font, req, -font.width(req), 0, MarketScreen.RED, false);
            g.pose().popPose();
        } else if (open) {
            String lv = "Lv" + u.skillLevel(next);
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
     * {@code center} centraliza o texto na largura.
     */
    private void fit(GuiGraphics g, String text, int x, int y, int maxW, int color, boolean center) {
        int w = font.width(text);
        if (w <= maxW) {
            g.drawString(font, text, center ? x + (maxW - w) / 2 : x, y, color, false);
            return;
        }
        float scale = Math.max(0.7F, (float) maxW / w);
        String shown = text;
        if (w * scale > maxW) shown = font.plainSubstrByWidth(text, (int) (maxW / scale) - font.width("…")) + "…";
        float sw = font.width(shown) * scale;
        g.pose().pushPose();
        g.pose().translate(center ? x + (maxW - sw) / 2F : x, y + (8 - 8 * scale) / 2F, 0);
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
        for (AttributeType t : AttributeType.values()) {
            int y = rowY(t.ordinal());
            if (mx >= lx && mx < lx + lw && my >= y && my < y + rowH) {
                if (t != selected) click(1.2F);
                select(t);
                return true;
            }
        }
        if (tileX0 >= 0) {
            List<UniqueSkill> skills = UniqueSkill.of(selected);
            for (int i = 0; i < skills.size(); i++) {
                UniqueSkill u = skills.get(i);
                int tx = tileX0 + (i % tilesPerRow) * (22 + 5);
                int ty = tileY + (i / tilesPerRow) * (22 + 5);
                if (mx >= tx && mx < tx + 22 && my >= ty - 2 && my < ty + 22) {
                    focused = u;
                    if (ClientProgression.uniqueUnlocked(u)) {
                        ClientProgression.toggleUnique(u);
                        click(ClientProgression.uniqueEnabled(u) ? 1.5F : 0.8F);
                    } else {
                        click(0.6F);
                    }
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientProgression.active()) {
            AttributeType[] all = AttributeType.values();
            int step = (mods & GLFW.GLFW_MOD_SHIFT) != 0 ? 10 : 1;
            switch (key) {
                case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_W -> {
                    select(all[Math.floorMod(selected.ordinal() - 1, all.length)]);
                    click(1.2F);
                    return true;
                }
                case GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_S -> {
                    select(all[Math.floorMod(selected.ordinal() + 1, all.length)]);
                    click(1.2F);
                    return true;
                }
                case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> {
                    adjust(selected, step);
                    return true;
                }
                case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> {
                    adjust(selected, -step);
                    return true;
                }
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                    askConfirm();
                    return true;
                }
                default -> {
                }
            }
        }
        if (ProgressionKeys.OPEN_ATTRIBUTES.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (ClientProgression.active() && mx >= lx && mx < lx + lw) {
            AttributeType[] all = AttributeType.values();
            select(all[Math.floorMod(selected.ordinal() + (delta < 0 ? 1 : -1), all.length)]);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    // ---------------------------------------------------------------- textos

    private static List<Component> skillTooltip(UniqueSkill u, int level) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(u.displayName).withStyle(s -> s.withColor(0x55FFFF)));
        boolean open = ClientProgression.uniqueUnlocked(u);
        if (!open && level >= u.requirement) lines.add(Component.literal("Abre ao confirmar os pontos").withStyle(s -> s.withColor(0x60B0FF)));
        else if (!open) lines.add(Component.literal("Requer " + u.attribute.name() + " " + u.requirement).withStyle(s -> s.withColor(0xFF6060)));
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
