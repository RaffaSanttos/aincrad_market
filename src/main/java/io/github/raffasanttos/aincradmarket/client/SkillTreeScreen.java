package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.progression.ProgressionNetwork;
import io.github.raffasanttos.aincradmarket.progression.skills.TreeDefs;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.text.NumberFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Árvores de habilidade no visual dos menus do SAO, ao lado da tela de Atributos (mesmas abas, mesmo painel).
 * À esquerda a lista de árvores; no meio a árvore, que se arrasta e tem zoom; embaixo o nó em foco e o botão de aprender.
 * Tudo anima por tempo real, então fica suave em qualquer FPS.
 */
public class SkillTreeScreen extends Screen {
    private static final NumberFormat FMT = NumberFormat.getIntegerInstance(new Locale("pt", "BR"));
    private static final int HEADER_H = 50, TAB_H = 14, DETAIL_H = 40, LIST_W = 100;
    private static final int NODE = 22, NODE_SPECIAL = 26;
    private static final int CANVAS = 0xFFF7F7F7, GRID_DOT = 0x18000000;
    private static final int ON_GLOW = 0xFFF5C24A, LOCKED = 0xFFB8B8B8, BLUE = 0xFF2A8FC4, BLUE_SOFT = 0xFF9FBFD0;
    private static final int XP_BG = 0xFFDADADA, XP_FILL = 0xFF2ADDF5, XP_FILL2 = 0xFF8AF0FF;
    /** A árvore aberta da última vez (a tela volta nela). */
    private static String lastTree;

    private final Screen parent;
    private final boolean animateOpen;
    private int px, py, pw, ph, listX, rowH, cx, cy, cw, ch;
    private TreeDefs.Tree tree;
    private TreeDefs.Node selected, hovered;
    private float camX, camY, zoom = 1F, tCamX, tCamY, tZoom = 1F;
    private long openedAt = -1, treeAt, lastFrame, lastClickAt;
    private float dt, shownProgress = -1;
    private boolean dragging, dragMoved;
    private double pressX, pressY;
    private final Map<String, Float> nodeHover = new HashMap<>();
    private final float[] rowHover = new float[64];
    private FlatButton learn;

    public SkillTreeScreen(Screen parent) {
        this(parent, true);
    }

    SkillTreeScreen(Screen parent, boolean animateOpen) {
        super(Component.literal("Árvores de habilidade"));
        this.parent = parent;
        this.animateOpen = animateOpen;
    }

    // ---------------------------------------------------------------- layout

    @Override
    protected void init() {
        clearWidgets();
        pw = Mth.clamp(width - 40, 320, 560);
        ph = Mth.clamp(height - 40, 240, 340);
        px = (width - pw) / 2;
        py = Math.max(TAB_H + 4, (height - ph) / 2 + TAB_H / 2);

        addRenderableWidget(new FlatButton(px, py - TAB_H, 64, TAB_H, Component.literal("Atributos"), () -> {
            click(1.0F);
            if (minecraft != null) minecraft.setScreen(new AttributesScreen(parent, false));
        }));
        addRenderableWidget(new FlatButton(px + 66, py - TAB_H, 64, TAB_H, Component.literal("Árvores"), () -> {}).selected(true));
        addRenderableWidget(new FlatButton(px + pw - 64, py - TAB_H, 64, TAB_H,
                Component.literal(parent != null ? "‹ Menu" : "Fechar ✕"), () -> {
            click(0.9F);
            onClose();
        }));

        int bodyY = py + HEADER_H + 6, bodyH = ph - HEADER_H - 22;
        listX = px + 6;
        int n = Math.max(1, ClientTrees.trees().size());
        rowH = Mth.clamp(bodyH / n, 16, 24);
        cx = listX + LIST_W + 6;
        cy = bodyY;
        cw = px + pw - 6 - cx;
        ch = bodyH - DETAIL_H - 4;
        learn = addRenderableWidget(new FlatButton(cx + cw - 88, cy + ch + 4 + 6, 82, 14, Component.literal("Aprender"), this::learnSelected));

        resolveTree();
        if (tree != null) fitView(true);
        refresh();
        if (openedAt < 0) {
            openedAt = animateOpen ? Util.getMillis() : 0;
            treeAt = Util.getMillis();
            if (animateOpen) click(1.6F);
        }
    }

    /** Acha a árvore aberta na lista atual (a lista muda depois de um /reload). */
    private void resolveTree() {
        List<TreeDefs.Tree> all = ClientTrees.trees();
        String want = tree != null ? tree.id() : lastTree;
        tree = null;
        for (TreeDefs.Tree t : all) if (t.id().equals(want)) tree = t;
        if (tree == null && !all.isEmpty()) tree = all.get(0);
        if (tree != null && selected != null) selected = tree.node(selected.id());
        else selected = null;
    }

    /** Chamado quando chega estado ou definição nova do servidor. */
    public void refresh() {
        TreeDefs.Tree before = tree;
        resolveTree();
        if (tree != null && before != null && !tree.id().equals(before.id())) fitView(false);
        if (learn == null) return;
        String block = tree == null || selected == null ? "" : ClientTrees.blocker(tree, selected);
        learn.active = block == null;
        learn.setMessage(Component.literal(selected != null && block == null ? "Aprender (" + selected.cost() + ")" : "Aprender"));
    }

    private void selectTree(TreeDefs.Tree t) {
        if (t == tree) return;
        tree = t;
        lastTree = t.id();
        selected = null;
        hovered = null;
        shownProgress = -1;
        treeAt = Util.getMillis();
        nodeHover.clear();
        fitView(false);
        click(1.2F);
        refresh();
    }

    /** Centra a árvore e escolhe um zoom que a mostre inteira (dentro dos limites). */
    private void fitView(boolean snap) {
        if (tree == null || tree.nodes().isEmpty()) return;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (TreeDefs.Node n : tree.nodes()) {
            minX = Math.min(minX, n.x());
            maxX = Math.max(maxX, n.x());
            minY = Math.min(minY, n.y());
            maxY = Math.max(maxY, n.y());
        }
        tCamX = (minX + maxX) / 2F;
        tCamY = (minY + maxY) / 2F;
        float fit = Math.min((cw - 24F) / (maxX - minX + NODE_SPECIAL), (ch - 24F) / (maxY - minY + NODE_SPECIAL));
        tZoom = Mth.clamp(fit, 0.5F, 1.4F);
        if (snap) {
            camX = tCamX;
            camY = tCamY;
            zoom = tZoom;
        }
    }

    private void click(float pitch) {
        if (minecraft != null)
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.4F));
    }

    private void learnSelected() {
        if (tree == null || selected == null) return;
        if (ClientTrees.blocker(tree, selected) == null) {
            ClientTrees.unlock(tree, selected);
            click(1.5F);
        } else {
            click(0.6F);
        }
    }

    // ---------------------------------------------------------------- desenho

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        long now = Util.getMillis();
        dt = lastFrame == 0 ? 0F : Math.min(0.1F, (now - lastFrame) / 1000F);
        lastFrame = now;
        camX = SaoDraw.approach(camX, tCamX, dt, 12F);
        camY = SaoDraw.approach(camY, tCamY, dt, 12F);
        zoom = SaoDraw.approach(zoom, tZoom, dt, 14F);

        // Entrada: o painel sobe 6 px e aparece (sem escala, para o recorte da árvore não sair do lugar).
        float open = openedAt == 0 ? 1F : SaoDraw.ease(Mth.clamp((now - openedAt) / 220F, 0F, 1F));
        g.pose().pushPose();
        g.pose().translate(0F, (1F - open) * 6F, 0F);

        g.fill(px + 3, py + 3, px + pw + 3, py + ph + 3, 0x30000000);
        SaoDraw.round(g, px, py, pw, ph, MarketScreen.PANEL);
        g.fill(px, py, px + pw, py + HEADER_H, MarketScreen.HEADER);
        g.fill(px + 6, py + HEADER_H, px + pw - 6, py + HEADER_H + 1, MarketScreen.LINE);

        if (!ClientProgression.active() || tree == null) {
            Component msg = Component.literal(!ClientProgression.active() ? "O LV próprio está desligado neste mundo."
                    : "Nenhuma árvore de habilidade carregada.");
            g.drawString(font, title, px + (pw - font.width(title)) / 2, py + 8, MarketScreen.TEXT, false);
            g.drawString(font, msg, px + (pw - font.width(msg)) / 2, py + HEADER_H + 20, MarketScreen.RED, false);
            g.pose().popPose();
            super.render(g, mx, my, pt);
            return;
        }

        drawHeader(g, now);
        drawList(g, mx, my);
        drawCanvas(g, mx, my, now);
        drawDetail(g);
        String hint = "Arraste para mover  •  Roda: zoom  •  Clique duplo: aprender";
        SaoDraw.fit(g, font, hint, px + Math.max(6, (pw - font.width(hint)) / 2), py + ph - 13, pw - 12, MarketScreen.TEXT_DIM);
        g.pose().popPose();

        super.render(g, mx, my, pt);
    }

    private void drawHeader(GuiGraphics g, long now) {
        ProgressionNetwork.TreeState st = ClientTrees.state(tree.id());
        int x = px + 10, y = py + 8;
        g.fill(x - 1, y - 1, x + 25, y + 25, MarketScreen.LINE);
        g.fill(x, y, x + 24, y + 24, MarketScreen.WHITE);
        SaoDraw.item(g, stack(tree.icon()), x + 2, y + 2, 1.25F);
        g.drawString(font, tree.title(), x + 32, y + 1, MarketScreen.TEXT, false);
        g.pose().pushPose();
        g.pose().translate(x + 32, y + 12, 0);
        g.pose().scale(1.25F, 1.25F, 1F);
        String lvl = !ClientTrees.available(tree) ? "Fechada" : tree.ownXp() ? "Nível " + FMT.format(st == null ? 0 : st.level()) : "Aberta";
        g.drawString(font, lvl, 0, 0, ClientTrees.available(tree) ? MarketScreen.GOLD : MarketScreen.RED, false);
        g.pose().popPose();

        int right = px + pw - 10;
        long general = ClientTrees.generalFree();
        long free = ClientTrees.free(tree);
        right = chip(g, right, y, "Gerais " + FMT.format(general), general > 0 ? BLUE : MarketScreen.TEXT_DIM);
        chip(g, right - 4, y, "Nesta árvore " + FMT.format(free), free > 0 ? MarketScreen.GOLD : MarketScreen.TEXT_DIM);

        int barX = px + 10, barW = pw - 20, barY = py + HEADER_H - 10;
        g.fill(barX, barY, barX + barW, barY + 4, XP_BG);
        String text;
        if (tree.ownXp() && st != null) {
            float target = (float) Math.min(1.0, st.xp() / (double) Math.max(1, st.xpNext()));
            if (shownProgress < 0 || shownProgress > target + 0.001F) shownProgress = target;
            shownProgress = SaoDraw.approach(shownProgress, target, dt, 6F);
            int fill = (int) (barW * shownProgress);
            g.fill(barX, barY, barX + fill, barY + 4, XP_FILL);
            g.fill(barX, barY, barX + fill, barY + 1, XP_FILL2);
            text = FMT.format(st.xp()) + " / " + FMT.format(st.xpNext()) + " XP de uso";
        } else {
            text = ClientTrees.available(tree) ? "Usa só pontos gerais do LV" : "Abre no LV " + ClientTrees.transcendenceLevel() + "  •  usa só pontos gerais";
        }
        g.drawString(font, text, px + pw - 10 - font.width(text), barY - 10, MarketScreen.TEXT_DIM, false);
    }

    private int chip(GuiGraphics g, int right, int y, String text, int color) {
        int w = font.width(text) + 10;
        SaoDraw.round(g, right - w, y, w, 13, MarketScreen.WHITE);
        g.fill(right - w, y + 12, right, y + 13, color);
        g.drawString(font, text, right - w + 5, y + 3, color, false);
        return right - w;
    }

    private void drawList(GuiGraphics g, int mx, int my) {
        List<TreeDefs.Tree> all = ClientTrees.trees();
        for (int i = 0; i < all.size() && i < rowHover.length; i++) {
            TreeDefs.Tree t = all.get(i);
            int y = cy + i * rowH, h = rowH - 2;
            boolean over = mx >= listX && mx < listX + LIST_W && my >= y && my < y + h;
            rowHover[i] = SaoDraw.approach(rowHover[i], over || t == tree ? 1F : 0F, dt, 15F);
            boolean sel = t == tree, avail = ClientTrees.available(t);
            SaoDraw.round(g, listX, y, LIST_W, h, sel ? MarketScreen.WHITE : SaoDraw.mix(0xFFF3F3F3, MarketScreen.HOVER, over ? rowHover[i] : 0F));
            int stripe = sel ? 3 : Math.round(rowHover[i] * 2);
            if (stripe > 0) g.fill(listX, y + 1, listX + stripe, y + h - 1, avail ? MarketScreen.ACCENT : LOCKED);
            float s = h >= 18 ? 1F : 0.8F;
            SaoDraw.item(g, stack(t.icon()), listX + 5, y + (h - 16 * s) / 2F, s);
            ProgressionNetwork.TreeState st = ClientTrees.state(t.id());
            String tag = !avail ? "LV" + ClientTrees.transcendenceLevel() : t.ownXp() && st != null ? String.valueOf(st.level()) : "";
            int tagW = tag.isEmpty() ? 0 : font.width(tag);
            SaoDraw.fit(g, font, t.title(), listX + 24, y + (h - 8) / 2, LIST_W - 30 - tagW, avail ? MarketScreen.TEXT : MarketScreen.TEXT_DIM);
            if (!tag.isEmpty()) g.drawString(font, tag, listX + LIST_W - 4 - tagW, y + (h - 8) / 2, avail ? MarketScreen.GOLD : MarketScreen.RED, false);
            // ponto azul: tem pontos próprios desta árvore para gastar
            if (avail && st != null && st.free() - ClientTrees.generalFree() > 0) g.fill(listX + 19, y + 2, listX + 22, y + 5, BLUE);
        }
    }

    private float sx(TreeDefs.Node n) {
        return cx + cw / 2F + (n.x() - camX) * zoom;
    }

    private float sy(TreeDefs.Node n) {
        return cy + ch / 2F + (n.y() - camY) * zoom;
    }

    private boolean inCanvas(double mx, double my) {
        return mx >= cx && mx < cx + cw && my >= cy && my < cy + ch;
    }

    private TreeDefs.Node nodeAt(double mx, double my) {
        if (tree == null || !inCanvas(mx, my)) return null;
        TreeDefs.Node best = null;
        double bestD = Double.MAX_VALUE;
        for (TreeDefs.Node n : tree.nodes()) {
            float half = (n.special() ? NODE_SPECIAL : NODE) * zoom / 2F + 1;
            double dx = mx - sx(n), dy = my - sy(n);
            if (Math.abs(dx) <= half && Math.abs(dy) <= half && dx * dx + dy * dy < bestD) {
                best = n;
                bestD = dx * dx + dy * dy;
            }
        }
        return best;
    }

    /** Animação de entrada de cada nó: nasce da raiz para fora. */
    private float pop(TreeDefs.Node n, long now) {
        float dist = Mth.sqrt(n.x() * n.x() + n.y() * n.y());
        return SaoDraw.ease(Mth.clamp((now - treeAt - dist * 1.4F) / 200F, 0F, 1F));
    }

    private void drawCanvas(GuiGraphics g, int mx, int my, long now) {
        SaoDraw.round(g, cx, cy, cw, ch, CANVAS);
        g.fill(cx + 1, cy + ch - 1, cx + cw - 1, cy + ch, MarketScreen.LINE);
        hovered = dragging && dragMoved ? null : nodeAt(mx, my);
        g.enableScissor(cx + 1, cy + 1, cx + cw - 1, cy + ch - 1);

        // grade de pontos que acompanha o arraste e o zoom
        float step = 24F * zoom;
        if (step >= 8F) {
            float ox = cx + cw / 2F - camX * zoom, oy = cy + ch / 2F - camY * zoom;
            float startX = ox - (float) Math.floor((ox - cx) / step) * step, startY = oy - (float) Math.floor((oy - cy) / step) * step;
            for (float gx = startX; gx < cx + cw; gx += step) {
                for (float gy = startY; gy < cy + ch; gy += step) g.fill((int) gx, (int) gy, (int) gx + 1, (int) gy + 1, GRID_DOT);
            }
        }

        // ligações
        float w = Math.max(1.5F, 2.5F * zoom);
        for (TreeDefs.Node n : tree.nodes()) {
            if (n.parent() == null) continue;
            TreeDefs.Node p = tree.node(n.parent());
            if (p == null) continue;
            float k = pop(n, now);
            if (k <= 0) continue;
            int color = ClientTrees.unlocked(tree, n) ? ON_GLOW : ClientTrees.reachable(tree, n) ? 0xFF8CC8E6 : 0xFFD2D2D2;
            float x1 = sx(p), y1 = sy(p);
            SaoDraw.line(g, x1, y1, Mth.lerp(k, x1, sx(n)), Mth.lerp(k, y1, sy(n)), w, color);
        }

        // nós
        float pulse = (Mth.sin(now / 260F) + 1F) / 2F;
        for (TreeDefs.Node n : tree.nodes()) {
            float k = pop(n, now);
            if (k <= 0) continue;
            float h = SaoDraw.approach(nodeHover.getOrDefault(n.id(), 0F), n == hovered ? 1F : 0F, dt, 16F);
            nodeHover.put(n.id(), h);
            boolean on = ClientTrees.unlocked(tree, n), reach = ClientTrees.reachable(tree, n);
            boolean afford = reach && ClientTrees.free(tree) >= n.cost();
            int size = n.special() ? NODE_SPECIAL : NODE;
            int ring = on ? ON_GLOW : afford ? SaoDraw.mix(BLUE, 0xFF8AD8FF, pulse) : reach ? BLUE_SOFT : LOCKED;
            int fill = on ? 0xFFFFF6DA : reach ? MarketScreen.WHITE : 0xFFE9E9E9;

            g.pose().pushPose();
            g.pose().translate(sx(n), sy(n), 0F);
            float scale = zoom * (0.6F + 0.4F * k) * (1F + 0.1F * h);
            g.pose().scale(scale, scale, 1F);
            g.pose().translate(-size / 2F, -size / 2F, 0F);
            if (n == selected) SaoDraw.round(g, -3, -3, size + 6, size + 6, 0x66F5C24A);
            else if (h > 0.05F) SaoDraw.round(g, -2, -2, size + 4, size + 4, (Math.round(0x50 * h) << 24) | 0xF5C24A);
            SaoDraw.round(g, 0, 0, size, size, ring);
            if (n.special()) {
                g.fill(2, 2, size - 2, size - 2, fill);
                SaoDraw.round(g, 3, 3, size - 6, size - 6, ring);
                g.fill(4, 4, size - 4, size - 4, fill);
            } else {
                g.fill(2, 2, size - 2, size - 2, fill);
            }
            SaoDraw.item(g, stack(n.icon()), (size - 16) / 2F, (size - 16) / 2F, 1F);
            g.pose().translate(0, 0, 200);
            if (!on && !reach) g.fill(2, 2, size - 2, size - 2, 0x88E9E9E9);
            if (!on && n.cost() > 1) {
                String c = String.valueOf(n.cost());
                g.pose().pushPose();
                g.pose().translate(size - 2, size - 6, 0);
                g.pose().scale(0.6F, 0.6F, 1F);
                g.drawString(font, c, -font.width(c), 0, afford ? BLUE : MarketScreen.TEXT_DIM, false);
                g.pose().popPose();
            }
            g.pose().popPose();
        }
        g.disableScissor();
    }

    private void drawDetail(GuiGraphics g) {
        int x = cx, y = cy + ch + 4, w = cw, h = DETAIL_H;
        SaoDraw.round(g, x, y, w, h, MarketScreen.WHITE);
        TreeDefs.Node n = hovered != null ? hovered : selected;
        int textW = w - 28 - 96;
        if (n == null) {
            g.drawString(font, "Clique num nó para ver o que ele dá", x + 8, y + 6, MarketScreen.TEXT_DIM, false);
            int ly = y + 17;
            for (FormattedCharSequence line : font.split(FormattedText.of(tree.description()), w - 16 - 96)) {
                if (ly > y + h - 9) break;
                g.drawString(font, line, x + 8, ly, MarketScreen.TEXT, false);
                ly += 10;
            }
            return;
        }
        SaoDraw.item(g, stack(n.icon()), x + 6, y + (h - 16) / 2F, 1F);
        String head = n.title() + "  •  custo " + n.cost();
        SaoDraw.fit(g, font, head, x + 28, y + 5, textW, MarketScreen.TEXT);
        int ly = y + 16;
        for (FormattedCharSequence line : font.split(FormattedText.of(n.description()), textW)) {
            if (ly > y + h - 9) break;
            g.drawString(font, line, x + 28, ly, MarketScreen.TEXT_DIM, false);
            ly += 10;
        }
        String block = ClientTrees.blocker(tree, n);
        String state = block == null ? "Pode aprender" : block;
        int color = block == null ? MarketScreen.GREEN : ClientTrees.unlocked(tree, n) ? MarketScreen.GOLD : MarketScreen.RED;
        g.pose().pushPose();
        g.pose().translate(x + w - 90, y + 25, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        SaoDraw.fit(g, font, state, 0, 0, (int) (86 / 0.75F), color);
        g.pose().popPose();
    }

    private static ItemStack stack(ResourceLocation id) {
        var item = BuiltInRegistries.ITEM.get(id);
        return new ItemStack(item == Items.AIR ? Items.BOOK : item);
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0 || tree == null) return false;
        List<TreeDefs.Tree> all = ClientTrees.trees();
        if (mx >= listX && mx < listX + LIST_W) {
            int i = (int) Math.floor((my - cy) / rowH);
            if (my >= cy && i >= 0 && i < all.size()) {
                selectTree(all.get(i));
                return true;
            }
        }
        if (inCanvas(mx, my)) {
            dragging = true;
            dragMoved = false;
            pressX = mx;
            pressY = my;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            if (Math.abs(mx - pressX) + Math.abs(my - pressY) > 3) dragMoved = true;
            tCamX -= (float) (dx / zoom);
            tCamY -= (float) (dy / zoom);
            camX = tCamX;
            camY = tCamY;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging && button == 0) {
            dragging = false;
            if (!dragMoved) {
                TreeDefs.Node n = nodeAt(mx, my);
                long now = Util.getMillis();
                if (n != null && n == selected && now - lastClickAt < 350) {
                    learnSelected();
                } else if (n != null) {
                    selected = n;
                    click(1.3F);
                } else {
                    selected = null;
                }
                lastClickAt = now;
                refresh();
            }
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (tree != null && inCanvas(mx, my)) {
            // zoom em volta do ponto sob o mouse
            float ox = cx + cw / 2F, oy = cy + ch / 2F;
            float wx = tCamX + (float) (mx - ox) / tZoom, wy = tCamY + (float) (my - oy) / tZoom;
            tZoom = Mth.clamp(tZoom * (float) Math.pow(1.15, delta), 0.45F, 2.2F);
            tCamX = wx - (float) (mx - ox) / tZoom;
            tCamY = wy - (float) (my - oy) / tZoom;
            return true;
        }
        List<TreeDefs.Tree> all = ClientTrees.trees();
        if (tree != null && mx >= listX && mx < listX + LIST_W && !all.isEmpty()) {
            int i = Math.floorMod(all.indexOf(tree) + (delta < 0 ? 1 : -1), all.size());
            selectTree(all.get(i));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE && selected != null) {
            learnSelected();
            return true;
        }
        if (ProgressionKeys.OPEN_ATTRIBUTES.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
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
