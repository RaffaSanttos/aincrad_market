package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.net.Network;
import io.github.raffasanttos.aincradmarket.storage.StorageAccess.Entry;
import io.github.raffasanttos.aincradmarket.storage.StorageMenu;
import io.github.raffasanttos.aincradmarket.storage.StorageService.FolderInfo;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.lwjgl.glfw.GLFW;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static io.github.raffasanttos.aincradmarket.client.MarketScreen.*;

/**
 * Tela do Cristal de Armazém. À esquerda as pastas; no meio o conteúdo da pasta aberta, somado;
 * embaixo o inventário de verdade (pega com o mouse, como num baú).
 * Armazém: clique = pegar uma pilha, direito = meia pilha, Shift + clique = uma pilha para o inventário;
 * com item no mouse, clique guarda tudo e direito guarda 1.
 */
public class StorageScreen extends AbstractContainerScreen<StorageMenu> {
    private static final NumberFormat FMT = NumberFormat.getIntegerInstance(new Locale("pt", "BR"));
    private static final String[] SORTS = {"Quantidade", "Nome", "Mod"};
    private static final int ALL = 0;
    // mais contraste que as cores do mercado: texto secundário escuro, slots que se destacam do painel
    private static final int DIM = 0xFF5E5E5E, CELL = 0xFFD9D9D9, FRAME = 0xFFB4B4B4;
    private static String lastSearch = "";
    private static int lastSort = 0;

    // layout, relativo ao canto da tela
    private static final int FX = 6, FW = 94, FY = 26, ROW = 12;
    private static final int CTRL_Y = 180;
    private static final int GX = 108, GY = 46, COLS = 12;
    private static final int ROWS = (StorageMenu.INV_Y - 14 - GY) / 18;
    private static final int FOLDER_ROWS = (CTRL_Y - 4 - FY) / ROW;

    private List<Entry> all = new ArrayList<>();
    private List<Entry> shown = new ArrayList<>();
    private List<FolderInfo> folders = new ArrayList<>();
    private int view = ALL, target = -1;
    private String searchText = lastSearch;
    private int sort = lastSort;
    private int scroll, folderScroll;
    private int ticks;
    private boolean confirmDelete;
    /** O clique foi na grade ou nas pastas: o soltar do botão não é clique de slot. */
    private boolean ownPress;

    private EditBox search, name;
    private FlatButton sortButton, targetButton, deleteButton;

    public StorageScreen(StorageMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = StorageMenu.WIDTH;
        imageHeight = StorageMenu.HEIGHT;
    }

    public void setView(Network.StorageView v) {
        boolean changed = v.view() != view;
        all = v.entries();
        folders = v.folders();
        view = v.view();
        target = v.target();
        if (changed) {
            scroll = 0;
            confirmDelete = false;
        }
        filter();
        updateControls(changed);
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos, y = topPos;
        search = new PlainEditBox(font, x + GX + 4, y + 29, 130, 10, Component.literal("Buscar"));
        search.setBordered(false);
        search.setTextColor(TEXT);
        search.setMaxLength(50);
        search.setValue(searchText);
        search.setHint(Component.literal("Buscar... (@mod)").withStyle(ChatFormatting.GRAY));
        search.setResponder(s -> {
            searchText = s;
            scroll = 0;
            filter();
        });
        addRenderableWidget(search);
        sortButton = addRenderableWidget(new FlatButton(x + GX + COLS * 18 - 72, y + 26, 72, 14, Component.literal(SORTS[sort]), () -> {
            sort = (sort + 1) % SORTS.length;
            sortButton.setMessage(Component.literal(SORTS[sort]));
            filter();
        }));

        name = new PlainEditBox(font, x + FX + 4, y + CTRL_Y + 3, FW - 8, 10, Component.literal("Nome"));
        name.setBordered(false);
        name.setTextColor(TEXT);
        name.setMaxLength(32);
        addRenderableWidget(name);
        targetButton = addRenderableWidget(new FlatButton(x + FX, y + CTRL_Y + 17, FW, 14, Component.literal("Ligar aqui"),
                () -> send(Network.StorageAction.of(6, view))));
        addRenderableWidget(new FlatButton(x + FX, y + CTRL_Y + 34, FW, 14, Component.literal("+ Nova pasta"),
                () -> send(Network.StorageAction.of(3, 0))));
        deleteButton = addRenderableWidget(new FlatButton(x + FX, y + CTRL_Y + 51, FW, 14, Component.literal("Apagar pasta"), () -> {
            if (!confirmDelete) {
                confirmDelete = true;
                updateControls(false);
            } else {
                confirmDelete = false;
                send(Network.StorageAction.of(5, view));
            }
        }));
        if (ClientMarket.storageView != null) setView(ClientMarket.storageView);
        else updateControls(true);
        filter();
    }

    private void updateControls(boolean resetName) {
        if (name == null) return;
        FolderInfo f = folder(view);
        boolean real = f != null;
        name.visible = real;
        targetButton.visible = real;
        deleteButton.visible = real;
        if (real && (resetName || !name.isFocused())) name.setValue(f.name());
        targetButton.setMessage(Component.literal(target == view ? "✔ Ligando aqui" : "Ligar aqui"));
        targetButton.selected(target == view);
        deleteButton.setMessage(Component.literal(confirmDelete ? "Confirmar?" : "Apagar pasta"));
        deleteButton.selected(confirmDelete);
    }

    private FolderInfo folder(int id) {
        for (FolderInfo f : folders) if (f.id() == id) return f;
        return null;
    }

    private void send(Network.StorageAction a) {
        Network.CHANNEL.sendToServer(a);
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4F, 0.4F));
    }

    private void filter() {
        String q = searchText.trim().toLowerCase(Locale.ROOT);
        List<Entry> list = new ArrayList<>();
        for (Entry e : all) {
            if (!q.isEmpty()) {
                var id = BuiltInRegistries.ITEM.getKey(e.stack().getItem());
                boolean match = q.startsWith("@")
                        ? id.getNamespace().startsWith(q.substring(1))
                        : e.stack().getHoverName().getString().toLowerCase(Locale.ROOT).contains(q) || id.getPath().contains(q);
                if (!match) continue;
            }
            list.add(e);
        }
        Comparator<Entry> byName = Comparator.comparing(e -> e.stack().getHoverName().getString(), String.CASE_INSENSITIVE_ORDER);
        switch (sort) {
            case 1 -> list.sort(byName);
            case 2 -> list.sort(Comparator.comparing((Entry e) -> BuiltInRegistries.ITEM.getKey(e.stack().getItem()).getNamespace()).thenComparing(byName));
            default -> list.sort(Comparator.comparingLong(Entry::count).reversed().thenComparing(byName));
        }
        shown = list;
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private int maxScroll() {
        return Math.max(0, (shown.size() + COLS - 1) / COLS - ROWS);
    }

    @Override
    protected void containerTick() {
        search.tick();
        name.tick();
        // Atualiza sozinho: outras pessoas, a colônia ou máquinas mexem nos baús.
        if (++ticks % 40 == 0) Network.CHANNEL.sendToServer(Network.StorageAction.of(0, 0));
    }

    @Override
    public void removed() {
        lastSearch = searchText;
        lastSort = sort;
        super.removed();
    }

    // ---------------------------------------------------------------- entrada

    private boolean inGrid(double mx, double my) {
        double x = mx - leftPos, y = my - topPos;
        return x >= GX - 2 && x < GX + COLS * 18 + 2 && y >= GY - 2 && y < GY + ROWS * 18 + 2;
    }

    private Entry entryAt(double mx, double my) {
        double x = mx - leftPos - GX, y = my - topPos - GY;
        if (x < 0 || y < 0) return null;
        int c = (int) (x / 18), r = (int) (y / 18);
        if (c >= COLS || r >= ROWS) return null;
        int idx = (scroll + r) * COLS + c;
        return idx < shown.size() ? shown.get(idx) : null;
    }

    /** -1 = fora; 0 = "Todas"; senão o índice+1 na lista de pastas. */
    private int folderRowAt(double mx, double my) {
        double x = mx - leftPos - FX, y = my - topPos - FY;
        if (x < 0 || x >= FW || y < 0) return -1;
        int r = (int) (y / ROW);
        if (r >= FOLDER_ROWS) return -1;
        if (r == 0) return 0;
        int idx = folderScroll + r;
        return idx <= folders.size() ? idx : -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (name.isFocused() && !name.isMouseOver(mx, my)) commitName();
        if (inGrid(mx, my) && (button == 0 || button == 1)) {
            Entry e = entryAt(mx, my);
            boolean carrying = !menu.getCarried().isEmpty();
            if (carrying || e != null) {
                boolean take = e != null && !carrying;
                send(Network.StorageAction.grid(button, hasShiftDown(), take ? e.stack() : net.minecraft.world.item.ItemStack.EMPTY,
                        take ? all.indexOf(e) : -1));
            }
            setFocused(null);
            ownPress = true;
            return true;
        }
        int row = folderRowAt(mx, my);
        if (row >= 0 && button == 0) {
            int id = row == 0 ? ALL : folders.get(row - 1).id();
            if (id != view) send(Network.StorageAction.of(2, id));
            setFocused(null);
            ownPress = true;
            return true;
        }
        if (confirmDelete && !deleteButton.isMouseOver(mx, my)) {
            confirmDelete = false;
            updateControls(false);
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (ownPress) {
            ownPress = false;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return ownPress || super.mouseDragged(mx, my, button, dx, dy);
    }

    private void commitName() {
        FolderInfo f = folder(view);
        String v = name.getValue().trim();
        if (f != null && !v.isEmpty() && !v.equals(f.name())) send(Network.StorageAction.rename(f.id(), v));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (name.isFocused()) {
                name.setFocused(false);
                setFocused(null);
                updateControls(true);
                return true;
            }
            onClose();
            return true;
        }
        if (name.isFocused()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                commitName();
                name.setFocused(false);
                setFocused(null);
                return true;
            }
            name.keyPressed(key, scan, mods);
            return true; // não fecha a tela com o E
        }
        if (search.isFocused()) {
            search.keyPressed(key, scan, mods);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        int step = -(int) Math.signum(delta);
        if (mx - leftPos < GX - 4) {
            folderScroll = Mth.clamp(folderScroll + step, 0, Math.max(0, folders.size() + 1 - FOLDER_ROWS));
        } else {
            scroll = Mth.clamp(scroll + step, 0, maxScroll());
        }
        return true;
    }

    // ---------------------------------------------------------------- desenho

    private static String shortCount(long n) {
        if (n < 1000) return Long.toString(n);
        if (n < 1_000_000) return (n < 10_000 ? String.format(Locale.ROOT, "%.1f", n / 1000.0) : Long.toString(n / 1000)) + "k";
        if (n < 1_000_000_000) return (n < 10_000_000 ? String.format(Locale.ROOT, "%.1f", n / 1e6) : Long.toString(n / 1_000_000)) + "M";
        return (n / 1_000_000_000) + "B";
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x0 = leftPos, y0 = topPos;
        g.fill(x0, y0, x0 + imageWidth, y0 + imageHeight, PANEL);
        g.fill(x0, y0, x0 + imageWidth, y0 + 20, HEADER);
        g.fill(x0, y0 + 20, x0 + imageWidth, y0 + 21, ACCENT);
        FolderInfo open = folder(view);
        String title = open == null ? "Armazém · Todas as pastas" : "Armazém · " + open.name();
        g.drawString(font, font.plainSubstrByWidth(title, 150), x0 + 8, y0 + 6, TEXT, false);

        String msg = ClientMarket.message();
        String info;
        int infoColor = DIM;
        if (!msg.isEmpty()) {
            info = msg;
            infoColor = ClientMarket.messageOk() ? GREEN : RED;
        } else {
            long total = 0;
            for (Entry e : all) total += e.count();
            int blocks = 0;
            if (open != null) blocks = open.blocks();
            else for (FolderInfo f : folders) blocks += f.blocks();
            info = FMT.format(blocks) + " blocos · " + FMT.format(all.size()) + " tipos · " + FMT.format(total) + " itens";
        }
        info = font.plainSubstrByWidth(info, imageWidth - 170);
        g.drawString(font, info, x0 + imageWidth - 8 - font.width(info), y0 + 6, infoColor, false);

        // Pastas
        int fx = x0 + FX, fy = y0 + FY;
        g.fill(fx - 1, fy - 1, fx + FW + 1, y0 + CTRL_Y - 3, FRAME);
        g.fill(fx, fy, fx + FW, y0 + CTRL_Y - 4, WHITE);
        for (int r = 0; r < FOLDER_ROWS; r++) {
            int idx = r == 0 ? 0 : folderScroll + r;
            if (idx > folders.size()) break;
            FolderInfo f = idx == 0 ? null : folders.get(idx - 1);
            int id = f == null ? ALL : f.id();
            int ry = fy + r * ROW;
            boolean hov = mx >= fx && mx < fx + FW && my >= ry && my < ry + ROW;
            if (id == view) g.fill(fx, ry, fx + FW, ry + ROW, ACCENT);
            else if (hov) g.fill(fx, ry, fx + FW, ry + ROW, HOVER);
            String label = f == null ? "Todas" : f.name();
            String count = f == null ? "" : FMT.format(f.blocks());
            int maxW = FW - 8 - font.width(count) - (f != null && f.id() == target ? 8 : 0);
            g.drawString(font, font.plainSubstrByWidth(label, maxW), fx + 3, ry + 2, f == null ? DIM : TEXT, false);
            if (f != null && f.id() == target) g.drawString(font, "+", fx + FW - 4 - font.width(count) - 8, ry + 2, GOLD, false);
            g.drawString(font, count, fx + FW - 3 - font.width(count), ry + 2, DIM, false);
            if (r == 0) g.fill(fx, ry + ROW - 1, fx + FW, ry + ROW, LINE);
        }
        if (folders.isEmpty()) {
            g.drawString(font, "Agache + botão", fx + 3, fy + 2 * ROW + 2, DIM, false);
            g.drawString(font, "direito num baú", fx + 3, fy + 3 * ROW + 2, DIM, false);
            g.drawString(font, "para ligar.", fx + 3, fy + 4 * ROW + 2, DIM, false);
        }
        if (name.visible) {
            g.fill(fx, y0 + CTRL_Y, fx + FW, y0 + CTRL_Y + 14, name.isFocused() ? HOVER : WHITE);
            g.fill(fx, y0 + CTRL_Y + 13, fx + FW, y0 + CTRL_Y + 14, LINE);
        }

        // Busca
        g.fill(x0 + GX, y0 + 26, x0 + GX + 140, y0 + 40, WHITE);
        g.fill(x0 + GX, y0 + 39, x0 + GX + 140, y0 + 40, LINE);

        // Armazém
        int gx = x0 + GX, gy = y0 + GY;
        g.fill(gx - 2, gy - 2, gx + COLS * 18 + 1, gy + ROWS * 18 + 1, FRAME);
        // Fundo das casas, os itens e por fim as quantidades. Fundos e números vão
        // em um lote só cada; desenhar texto a texto mandava centenas de chamadas
        // separadas para a placa de vídeo por frame.
        int cells = Math.min(ROWS * COLS, Math.max(0, shown.size() - scroll * COLS));
        g.drawManaged(() -> {
            for (int i = 0; i < ROWS * COLS; i++) {
                int x = gx + (i % COLS) * 18, y = gy + (i / COLS) * 18;
                boolean hov = mx >= x && mx < x + 18 && my >= y && my < y + 18;
                g.fill(x, y, x + 17, y + 17, hov ? HOVER : CELL);
            }
        });
        for (int i = 0; i < cells; i++) {
            int x = gx + (i % COLS) * 18, y = gy + (i / COLS) * 18;
            g.renderItem(shown.get(scroll * COLS + i).stack(), x + 1, y + 1);
        }
        g.drawManaged(() -> {
            for (int i = 0; i < cells; i++) {
                int x = gx + (i % COLS) * 18, y = gy + (i / COLS) * 18;
                String c = shortCount(shown.get(scroll * COLS + i).count());
                g.pose().pushPose();
                g.pose().translate(x + 17, y + 11, 300);
                g.pose().scale(0.75F, 0.75F, 1);
                font.drawInBatch8xOutline(Component.literal(c).getVisualOrderText(), -font.width(c), 0,
                        0xFFFFFFFF, 0xFF000000, g.pose().last().pose(), g.bufferSource(), LightTexture.FULL_BRIGHT);
                g.pose().popPose();
            }
        });
        if (shown.isEmpty()) {
            String s = folders.isEmpty() ? "Nada ligado ainda." : all.isEmpty() ? "Pasta vazia." : "Nada encontrado.";
            g.drawString(font, s, gx + (COLS * 18 - font.width(s)) / 2, gy + ROWS * 9 - 4, DIM, false);
        }
        int totalRows = (shown.size() + COLS - 1) / COLS;
        if (totalRows > ROWS) {
            int tx = gx + COLS * 18 + 3, th = ROWS * 18;
            g.fill(tx, gy, tx + 2, gy + th, FRAME);
            int thumb = Math.max(10, th * ROWS / totalRows);
            int thumbY = gy + (th - thumb) * scroll / Math.max(1, totalRows - ROWS);
            g.fill(tx, thumbY, tx + 2, thumbY + thumb, ACCENT);
        }

        // Inventário
        for (Slot s : menu.slots) {
            g.fill(x0 + s.x - 2, y0 + s.y - 2, x0 + s.x + 17, y0 + s.y + 17, FRAME);
            g.fill(x0 + s.x - 1, y0 + s.y - 1, x0 + s.x + 16, y0 + s.y + 16, CELL);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        int y = StorageMenu.INV_Y - 11;
        g.drawString(font, "Inventário", StorageMenu.INV_X - 1, y, DIM, false);
        String hint = "Shift: 1 pilha";
        g.drawString(font, hint, StorageMenu.INV_X + 9 * 18 - 1 - font.width(hint), y, DIM, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        super.render(g, mx, my, pt);
        if (menu.getCarried().isEmpty()) {
            Entry e = inGrid(mx, my) ? entryAt(mx, my) : null;
            if (e != null) {
                List<Component> tip = new ArrayList<>(getTooltipFromContainerItem(e.stack()));
                tip.add(Component.literal("No armazém: " + FMT.format(e.count())).withStyle(ChatFormatting.GOLD));
                tip.add(Component.literal("Clique: pegar · Direito: metade · Shift: ao inventário").withStyle(ChatFormatting.DARK_GRAY));
                g.renderTooltip(font, tip, Optional.empty(), mx, my);
                return;
            }
        }
        renderTooltip(g, mx, my);
    }
}
