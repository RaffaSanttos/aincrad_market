package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.Config;
import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.economy.MarketService;
import io.github.raffasanttos.aincradmarket.net.Network;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/** Tela do Balcão do Mercado, no estilo dos menus do SAO: aba Comprar (tudo que tem valor) e aba Vender (o inventário). */
public class MarketScreen extends net.minecraft.client.gui.screens.Screen {
    static final int WHITE = 0xFFFFFFFF, PANEL = 0xF2ECECEC, HEADER = 0xFFFAFAFA, SLOT = 0xFFEDEDED;
    static final int HOVER = 0xFFFFEDB8, ACCENT = 0xFFF5C24A, LINE = 0xFFC8C8C8, DISABLED = 0xFFDCDCDC;
    static final int TEXT = 0xFF3A3A3A, TEXT_DIM = 0xFF9A9A9A, GOLD = 0xFFB37400, RED = 0xFFC23B3B, GREEN = 0xFF2F8A4E;

    private enum Tab { BUY, SELL, REPAIR }

    private enum Cat {
        ALL("Todos", i -> true),
        COINS("Moedas", io.github.raffasanttos.aincradmarket.economy.ColCoins::isCoin),
        BLOCKS("Blocos", i -> i instanceof BlockItem),
        GEAR("Equipamento", i -> !(i instanceof BlockItem) && (i instanceof ArmorItem || i.canBeDepleted())),
        FOOD("Comida", i -> !(i instanceof BlockItem) && i.isEdible()),
        MATERIALS("Materiais", i -> !(i instanceof BlockItem) && !(i instanceof ArmorItem) && !i.canBeDepleted() && !i.isEdible());

        final String label;
        final Predicate<Item> test;

        Cat(String label, Predicate<Item> test) {
            this.label = label;
            this.test = test;
        }
    }

    private static final String[] SORTS = {"Padrão", "Nome", "Preço ▲", "Preço ▼"};

    // Lembrado entre aberturas.
    private static Tab lastTab = Tab.BUY;
    private static Cat lastCat = Cat.ALL;
    private static String lastSearch = "";
    private static int lastSort = 0;

    private record Entry(ItemStack stack, int slot) {}

    private final BlockPos pos;
    private final String clerk;
    private final boolean repair;
    private Tab tab = lastTab;
    private Cat cat = lastCat;
    private int sort = lastSort;
    private String searchText = lastSearch;

    private List<Entry> entries = new ArrayList<>();
    private Map<Item, Long> builtFrom;
    private int scroll;
    private Entry selected;
    /** Sell tab: inventory slots marked with Ctrl+click, sold together. */
    private final java.util.LinkedHashSet<Integer> marked = new java.util.LinkedHashSet<>();
    private int qty = 1;

    private int left, top, w, h, bodyTop, bodyBottom, gridX, gridY, cols, rows, detailX, detailW;
    private EditBox search;
    private FlatButton action, sellAll;
    private final List<FlatButton> qtyButtons = new ArrayList<>();

    private Item previewItem;

    /** Para prints: abre já com este item escolhido na aba Comprar. */
    public MarketScreen preview(Item item) {
        this.previewItem = item;
        return this;
    }

    public MarketScreen(BlockPos pos, String clerk, boolean repair) {
        super(Component.literal("Mercado"));
        this.pos = pos;
        this.clerk = clerk;
        this.repair = repair;
        if (tab == Tab.REPAIR && !repair) tab = Tab.BUY;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------------------------------------------------------------- layout

    @Override
    protected void init() {
        w = Math.min(width - 16, 480);
        h = Math.min(height - 16, 280);
        left = (width - w) / 2;
        top = (height - h) / 2;
        bodyTop = top + 46;
        bodyBottom = top + h - 18;
        detailW = 140;
        detailX = left + w - detailW - 6;
        int filterW = tab == Tab.BUY ? 78 : 0;
        gridX = left + 8 + (filterW > 0 ? filterW + 6 : 0);
        gridY = bodyTop + 3;
        cols = Math.max(1, (detailX - 12 - gridX) / 18);
        rows = Math.max(1, (bodyBottom - gridY - 2) / 18);

        addRenderableWidget(new FlatButton(left + 6, top + 27, 70, 15, Component.literal("Comprar"), () -> switchTab(Tab.BUY))
                .selected(tab == Tab.BUY));
        addRenderableWidget(new FlatButton(left + 78, top + 27, 70, 15, Component.literal("Vender"), () -> switchTab(Tab.SELL))
                .selected(tab == Tab.SELL));
        if (repair) {
            addRenderableWidget(new FlatButton(left + 150, top + 27, 70, 15, Component.literal("Consertar"), () -> switchTab(Tab.REPAIR))
                    .selected(tab == Tab.REPAIR));
        }

        search = null;
        if (tab == Tab.BUY) {
            int sx = left + (repair ? 232 : 160);
            search = new EditBox(font, sx, top + 31, Math.min(130, detailX - sx - 80), 10, Component.literal("Buscar"));
            search.setBordered(false);
            search.setTextColor(TEXT);
            search.setMaxLength(50);
            search.setValue(searchText);
            search.setHint(Component.literal("Buscar... (@mod)").withStyle(ChatFormatting.GRAY));
            search.setResponder(s -> {
                searchText = s;
                scroll = 0;
                rebuildEntries();
            });
            addRenderableWidget(search);
            addRenderableWidget(new FlatButton(search.getX() + search.getWidth() + 8, top + 27, 64, 15,
                    Component.literal(SORTS[sort]), () -> {
                        sort = (sort + 1) % SORTS.length;
                        rebuildWidgets();
                    }));
            for (int i = 0; i < Cat.values().length; i++) {
                Cat c = Cat.values()[i];
                addRenderableWidget(new FlatButton(left + 6, bodyTop + 3 + i * 18, filterW, 16, Component.literal(c.label), () -> {
                    cat = c;
                    scroll = 0;
                    rebuildWidgets();
                }).selected(cat == c));
            }
        }

        int dx = detailX + 6, dw = detailW - 12;
        qtyButtons.clear();
        int qy = bodyTop + 76;
        if (tab != Tab.REPAIR) {
        qtyButtons.add(addRenderableWidget(new FlatButton(dx, qy, 16, 14, Component.literal("-"), () -> setQty(qty - step()))));
        qtyButtons.add(addRenderableWidget(new FlatButton(dx + dw - 16, qy, 16, 14, Component.literal("+"), () -> setQty(qty + step()))));
        int bw = (dw - 6) / 4;
        String[] quick = {"1", "16", "64", "Máx"};
        for (int i = 0; i < 4; i++) {
            String q = quick[i];
            qtyButtons.add(addRenderableWidget(new FlatButton(dx + i * (bw + 2), qy + 18, bw, 14, Component.literal(q),
                    () -> setQty(q.equals("Máx") ? maxQty() : Integer.parseInt(q)))));
        }
        }

        if (tab == Tab.BUY) {
            action = addRenderableWidget(new FlatButton(dx, bodyBottom - 22, dw, 16, Component.literal("Comprar"), this::buy));
            sellAll = null;
        } else if (tab == Tab.REPAIR) {
            action = addRenderableWidget(new FlatButton(dx, bodyBottom - 40, dw, 16, Component.literal("Consertar"), this::repairOne));
            sellAll = addRenderableWidget(new FlatButton(dx, bodyBottom - 22, dw, 16, Component.literal("Consertar tudo"), this::repairAll));
        } else {
            action = addRenderableWidget(new FlatButton(dx, bodyBottom - 40, dw, 16, Component.literal("Vender"), this::sell));
            sellAll = addRenderableWidget(new FlatButton(dx, bodyBottom - 22, dw, 16, Component.literal("Vender todos iguais"), this::sellAll));
        }
        rebuildEntries();
        updateButtons();
    }

    private void switchTab(Tab t) {
        if (tab == t) return;
        tab = t;
        selected = null;
        marked.clear();
        scroll = 0;
        qty = 1;
        rebuildWidgets();
    }

    private int step() {
        return hasShiftDown() ? 16 : 1;
    }

    // ---------------------------------------------------------------- dados

    private void rebuildEntries() {
        List<Entry> list = new ArrayList<>();
        if (tab == Tab.BUY) {
            builtFrom = Values.table();
            String q = searchText.trim().toLowerCase(Locale.ROOT);
            for (Item item : BuiltInRegistries.ITEM) {
                if (item == Items.AIR || Values.of(item) <= 0 || !cat.test.test(item)) continue;
                ItemStack st = new ItemStack(item);
                if (!q.isEmpty()) {
                    var id = BuiltInRegistries.ITEM.getKey(item);
                    boolean match = q.startsWith("@")
                            ? id.getNamespace().startsWith(q.substring(1))
                            : st.getHoverName().getString().toLowerCase(Locale.ROOT).contains(q) || id.getPath().contains(q);
                    if (!match) continue;
                }
                list.add(new Entry(st, -1));
            }
            Comparator<Entry> byName = Comparator.comparing(e -> e.stack().getHoverName().getString(), String.CASE_INSENSITIVE_ORDER);
            Comparator<Entry> byPrice = Comparator.comparingLong(e -> Values.of(e.stack().getItem()));
            switch (sort) {
                case 1 -> list.sort(byName);
                case 2 -> list.sort(byPrice.thenComparing(byName));
                case 3 -> list.sort(byPrice.reversed().thenComparing(byName));
                default -> {}
            }
            if (selected != null && list.stream().noneMatch(e -> e.stack().getItem() == selected.stack().getItem())) selected = null;
        } else if (tab == Tab.REPAIR) {
            Player p = minecraft != null ? minecraft.player : null;
            if (p != null) {
                Inventory inv = p.getInventory();
                // Armadura e mão secundária primeiro, depois bolsa e hotbar.
                int[] order = new int[41];
                int k = 0;
                for (int i = 39; i >= 36; i--) order[k++] = i;
                order[k++] = 40;
                for (int i = 0; i < 36; i++) order[k++] = i;
                for (int i : order) {
                    ItemStack st = inv.getItem(i);
                    if (MarketService.repairCost(st) > 0) list.add(new Entry(st, i));
                }
            }
            if (selected != null) {
                selected = list.stream().filter(e -> e.slot() == selected.slot()
                        && e.stack().getItem() == selected.stack().getItem()).findFirst().orElse(null);
            }
        } else {
            Player p = minecraft != null ? minecraft.player : null;
            if (p != null) {
                Inventory inv = p.getInventory();
                // Mesma ordem da tela de inventário: bolsa e depois a hotbar.
                for (int i = 9; i < 36; i++) addSellable(list, inv, i);
                for (int i = 0; i < 9; i++) addSellable(list, inv, i);
            }
            if (selected != null) {
                Entry now = list.stream().filter(e -> e.slot() == selected.slot()
                        && e.stack().getItem() == selected.stack().getItem()).findFirst().orElse(null);
                selected = now;
            }
            marked.removeIf(slot -> list.stream().noneMatch(e -> e.slot() == slot));
        }
        entries = list;
        if (previewItem != null && tab == Tab.BUY) {
            list.stream().filter(en -> en.stack().getItem() == previewItem).findFirst().ifPresent(en -> selected = en);
            previewItem = null;
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private static void addSellable(List<Entry> list, Inventory inv, int slot) {
        ItemStack s = inv.items.get(slot);
        if (!s.isEmpty() && Values.unit(s) > 0) list.add(new Entry(s, slot));
    }

    private int totalRows() {
        return (entries.size() + cols - 1) / cols;
    }

    private int maxScroll() {
        return Math.max(0, totalRows() - rows);
    }

    private long balance() {
        return ClientMarket.balance();
    }

    private boolean levelOk(Item item) {
        Player p = minecraft.player;
        return p != null && (p.isCreative() || ClientProgression.level() >= Values.requiredLevel(item));
    }

    /** Desconto pelos materiais da receita que já estão no inventário (a mesma conta do servidor). */
    private long credit(Item item, int count) {
        if (minecraft == null || minecraft.player == null) return 0;
        return io.github.raffasanttos.aincradmarket.economy.CraftCredit.plan(minecraft.player, item, count).credit();
    }

    private long buyTotal(Item item, int count) {
        long full = Values.buyFor(item, count);
        return full - Math.min(full, credit(item, count));
    }

    private int maxQty() {
        if (selected == null) return 1;
        if (tab == Tab.SELL) return selected.stack().getCount();
        Item selItem = selected.stack().getItem();
        long unit = Values.of(selItem);
        if (unit <= 0) return 1;
        long coin = io.github.raffasanttos.aincradmarket.economy.ColCoins.value(selItem);
        long n = coin > 0 ? balance() / coin : (long) Math.floor(balance() / (unit * Config.BUY_MULTIPLIER.get()));
        n = Math.min(n, MarketService.MAX_BUY);
        while (n > 1 && Values.buyFor(selItem, n) > balance()) n--;
        return (int) Math.max(1, n);
    }

    private void setQty(int q) {
        int max = tab == Tab.SELL ? maxQty() : MarketService.MAX_BUY;
        qty = Mth.clamp(q, 1, Math.max(1, max));
        updateButtons();
    }

    private int identicalCount() {
        if (selected == null || minecraft.player == null) return 0;
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = minecraft.player.getInventory().items.get(i);
            if (!s.isEmpty() && ItemStack.isSameItemSameTags(s, selected.stack())) n += s.getCount();
        }
        return n;
    }

    private void updateButtons() {
        boolean has = selected != null;
        for (FlatButton b : qtyButtons) b.active = has;
        if (tab == Tab.BUY) {
            if (has) {
                Item item = selected.stack().getItem();
                long total = buyTotal(item, qty);
                action.active = levelOk(item) && total <= balance();
            } else {
                action.active = false;
            }
        } else if (tab == Tab.REPAIR) {
            action.active = has && MarketService.repairCost(selected.stack()) <= balance();
            sellAll.active = !entries.isEmpty();
        } else {
            if (has && qty > selected.stack().getCount()) qty = selected.stack().getCount();
            action.active = has || !marked.isEmpty();
            action.setMessage(Component.literal(marked.isEmpty() ? "Vender" : "Vender marcados (" + marked.size() + ")"));
            if (sellAll != null) sellAll.active = has;
        }
    }

    // ---------------------------------------------------------------- ações

    private void buy() {
        if (selected != null) Network.CHANNEL.sendToServer(Network.Trade.buy(pos, selected.stack().getItem(), qty));
    }

    private void sell() {
        if (!marked.isEmpty()) {
            sellStacks(markedEntries());
            return;
        }
        if (selected != null) Network.CHANNEL.sendToServer(Network.Trade.sell(pos, selected.stack().getItem(), selected.slot(), qty));
    }

    private void sellAll() {
        if (selected != null) Network.CHANNEL.sendToServer(Network.Trade.sellAll(pos, selected.stack().getItem(), selected.slot()));
    }

    private void repairOne() {
        if (selected != null) Network.CHANNEL.sendToServer(Network.Trade.repair(pos, selected.stack().getItem(), selected.slot()));
    }

    private void repairAll() {
        Network.CHANNEL.sendToServer(Network.Trade.repairAll(pos));
    }

    @Override
    public void tick() {
        if (search != null) search.tick();
        Player p = minecraft.player;
        if (p == null || !p.isAlive() || p.distanceToSqr(Vec3.atCenterOf(pos)) > 8 * 8) {
            onClose();
            return;
        }
        if (tab != Tab.BUY || builtFrom != Values.table()) rebuildEntries();
        updateButtons();
    }

    @Override
    public void removed() {
        lastTab = tab;
        lastCat = cat;
        lastSort = sort;
        lastSearch = searchText;
        super.removed();
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        Entry e = entryAt(mx, my);
        if (e != null && tab == Tab.SELL && button == 0 && hasControlDown()) {
            if (!marked.remove(e.slot())) marked.add(e.slot());
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4F, 0.4F));
            updateButtons();
            return true;
        }
        if (e != null && tab == Tab.SELL && button == 0 && hasShiftDown()) {
            quickSell(e);
            return true;
        }
        if (e != null) {
            selected = e;
            qty = tab == Tab.SELL ? e.stack().getCount() : 1;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4F, 0.4F));
            updateButtons();
            return true;
        }
        return false;
    }

    /** Shift-click in the sell tab: blocks sell at once, other items ask first. */
    private void quickSell(Entry e) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4F, 0.4F));
        sellStacks(List.of(e));
    }

    /** Sells whole stacks. Only blocks go straight through; any other item asks first. */
    private void sellStacks(List<Entry> list) {
        if (list.isEmpty()) return;
        Runnable doSell = () -> {
            for (Entry e : list)
                Network.CHANNEL.sendToServer(Network.Trade.sell(pos, e.stack().getItem(), e.slot(), e.stack().getCount()));
            marked.clear();
            selected = null;
        };
        if (list.stream().allMatch(e -> e.stack().getItem() instanceof net.minecraft.world.item.BlockItem)) {
            doSell.run();
            return;
        }
        long sum = 0;
        for (Entry e : list) sum += Values.sellFor(e.stack(), e.stack().getCount());
        String what = list.size() == 1
                ? list.get(0).stack().getCount() + "x " + list.get(0).stack().getHoverName().getString()
                : list.size() + " pilhas de itens";
        minecraft.setScreen(new SaoConfirmScreen(this, Component.literal(list.size() == 1 ? "Vender item?" : "Vender itens?"),
                Component.literal("Vender " + what + " por " + Col.format(sum) + "?"), ok -> {
            if (ok) doSell.run();
            minecraft.setScreen(this);
        }));
    }

    private List<Entry> markedEntries() {
        return entries.stream().filter(e -> marked.contains(e.slot())).toList();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scroll = Mth.clamp(scroll - (int) Math.signum(delta), 0, maxScroll());
        return true;
    }

    private Entry entryAt(double mx, double my) {
        if (mx < gridX || my < gridY) return null;
        int c = (int) ((mx - gridX) / 18), r = (int) ((my - gridY) / 18);
        if (c >= cols || r >= rows) return null;
        int idx = (scroll + r) * cols + c;
        return idx < entries.size() ? entries.get(idx) : null;
    }

    // ---------------------------------------------------------------- desenho

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fill(left, top, left + w, top + h, PANEL);
        g.fill(left, top, left + w, top + 22, HEADER);
        g.fill(left, top + 22, left + w, top + 23, ACCENT);

        g.drawString(font, "Mercado", left + 8, top + 7, TEXT, false);
        if (!clerk.isEmpty()) {
            g.drawString(font, "· atendido por " + clerk, left + 12 + font.width("Mercado"), top + 7, TEXT_DIM, false);
        }
        String bal = "Saldo: " + Col.format(balance());
        g.drawString(font, bal, left + w - 8 - font.width(bal), top + 7, GOLD, false);

        if (search != null) {
            g.fill(search.getX() - 4, top + 27, search.getX() + search.getWidth() + 2, top + 42, WHITE);
            g.fill(search.getX() - 4, top + 41, search.getX() + search.getWidth() + 2, top + 42, LINE);
        }

        g.fill(gridX - 3, bodyTop, detailX - 6, bodyBottom, WHITE);
        g.fill(detailX, bodyTop, detailX + detailW, bodyBottom, WHITE);

        Entry hovered = renderGrid(g, mx, my);
        renderDetail(g);

        String msg = ClientMarket.message();
        if (!msg.isEmpty()) {
            g.drawString(font, msg, left + 8, top + h - 13, ClientMarket.messageOk() ? GREEN : RED, false);
        } else {
            g.drawString(font, tab == Tab.BUY ? "Clique num item para comprar. Shift + −/+ muda de 16 em 16."
                    : tab == Tab.SELL ? "Clique: escolher. Shift+clique: vender. Ctrl+clique: marcar vários."
                    : "O conserto custa o valor que o desgaste tirou do item. Encantamentos ficam.", left + 8, top + h - 13, TEXT_DIM, false);
        }

        super.render(g, mx, my, pt);
        if (hovered != null) g.renderTooltip(font, hovered.stack(), mx, my);
    }

    private Entry renderGrid(GuiGraphics g, int mx, int my) {
        Entry hovered = null;
        long bal = balance();
        for (int i = 0; i < rows * cols; i++) {
            int idx = scroll * cols + i;
            if (idx >= entries.size()) break;
            Entry e = entries.get(idx);
            int x = gridX + (i % cols) * 18, y = gridY + (i / cols) * 18;
            boolean hov = mx >= x && mx < x + 18 && my >= y && my < y + 18;
            boolean sel = selected != null && (tab == Tab.BUY
                    ? selected.stack().getItem() == e.stack().getItem() : selected.slot() == e.slot());
            g.fill(x, y, x + 17, y + 17, sel ? ACCENT : hov ? HOVER : SLOT);
            if (tab == Tab.SELL && marked.contains(e.slot())) g.renderOutline(x, y, 17, 17, 0xFFFFD24A);
            g.renderItem(e.stack(), x + 1, y + 1);
            if (tab != Tab.BUY) g.renderItemDecorations(font, e.stack(), x + 1, y + 1);
            if (tab == Tab.BUY) {
                Item item = e.stack().getItem();
                if (!levelOk(item) || Values.buyFor(item, 1) > bal) {
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 300);
                    g.fill(x + 1, y + 15, x + 16, y + 16, RED);
                    g.pose().popPose();
                }
            }
            if (hov) hovered = e;
        }
        if (entries.isEmpty()) {
            String s = tab == Tab.BUY ? "Nenhum item encontrado." : tab == Tab.SELL ? "Nada para vender no inventário." : "Nada gasto para consertar.";
            g.drawString(font, s, (gridX + detailX - 6 - font.width(s)) / 2, (bodyTop + bodyBottom) / 2 - 4, TEXT_DIM, false);
        }
        int total = totalRows();
        if (total > rows) {
            int tx = detailX - 10, ty = bodyTop + 3, th = bodyBottom - bodyTop - 6;
            g.fill(tx, ty, tx + 2, ty + th, SLOT);
            int thumb = Math.max(10, th * rows / total);
            int thumbY = ty + (th - thumb) * scroll / Math.max(1, total - rows);
            g.fill(tx, thumbY, tx + 2, thumbY + thumb, ACCENT);
        }
        return hovered;
    }

    private void renderDetail(GuiGraphics g) {
        int dx = detailX + 6, y = bodyTop + 6, dw = detailW - 12;
        if (selected == null) {
            List<FormattedCharSequence> lines = font.split(Component.literal(
                    tab == Tab.BUY ? "Escolha um item para ver o preço." : tab == Tab.SELL ? "Escolha um item para vender."
                            : "Escolha um item gasto para consertar."), dw);
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), dx, y + i * 10, TEXT_DIM, false);
            return;
        }
        ItemStack st = selected.stack();
        g.pose().pushPose();
        g.pose().translate(dx, y, 0);
        g.pose().scale(2, 2, 1);
        g.renderItem(st, 0, 0);
        g.pose().popPose();
        List<FormattedCharSequence> name = font.split(st.getHoverName(), dw - 38);
        for (int i = 0; i < Math.min(3, name.size()); i++) g.drawString(font, name.get(i), dx + 38, y + 2 + i * 10, TEXT, false);

        int ly = bodyTop + 44;
        if (tab == Tab.REPAIR) {
            int max = st.getMaxDamage(), left = max - st.getDamageValue();
            g.drawString(font, "Durabilidade: " + left + "/" + max, dx, ly, left * 4 < max ? RED : TEXT, false);
            long cost = MarketService.repairCost(st);
            g.drawString(font, "Conserto: " + Col.format(cost), dx, ly + 14, cost <= balance() ? GOLD : RED, false);
            if (cost > balance()) g.drawString(font, "Falta " + Col.format(cost - balance()), dx, ly + 25, RED, false);
            long all = 0;
            for (Entry e : entries) all += MarketService.repairCost(e.stack());
            g.drawString(font, "Tudo: " + Col.format(all), dx, ly + 40, TEXT_DIM, false);
            return;
        }
        long total;
        if (tab == Tab.BUY) {
            Item item = st.getItem();
            long unit = Values.of(item);
            boolean coin = io.github.raffasanttos.aincradmarket.economy.ColCoins.isCoin(item);
            g.drawString(font, (coin ? "Sacar: " : "Preço: ") + Col.format(Values.buyFor(item, 1)), dx, ly, GOLD, false);
            int lvl = Values.requiredLevel(item);
            if (lvl > 0) g.drawString(font, "Nível " + lvl + " para comprar", dx, ly + 11, levelOk(item) ? GREEN : RED, false);
            total = buyTotal(item, qty);
        } else {
            long unit = Values.unit(st);
            g.drawString(font, "Valor: " + Col.format(unit), dx, ly, GOLD, false);
            g.drawString(font, "Na pilha: " + st.getCount(), dx, ly + 11, TEXT_DIM, false);
            total = Values.sellFor(st, qty);
        }

        String q = "Qtd: " + qty;
        g.drawString(font, q, dx + (dw - font.width(q)) / 2, bodyTop + 79, TEXT, false);

        int ty = bodyTop + 114;
        boolean afford = tab == Tab.SELL || total <= balance();
        g.drawString(font, (tab == Tab.BUY ? "Total: " : "Recebe: ") + Col.format(total), dx, ty, afford ? GOLD : RED, false);
        int below = ty + 11;
        if (tab == Tab.BUY && selected != null) {
            long credit = credit(selected.stack().getItem(), qty);
            if (credit > 0) {
                g.drawString(font, "Seus materiais: -" + Col.format(credit), dx, below, GREEN, false);
                below += 11;
            }
        }
        if (tab == Tab.BUY && !afford) {
            g.drawString(font, "Falta " + Col.format(total - balance()), dx, below, RED, false);
        }
        if (tab == Tab.SELL) {
            int same = identicalCount();
            g.drawString(font, "Iguais: " + same + " → " + Col.format(Values.sellFor(st, same)), dx, ty + 11, TEXT_DIM, false);
        }
    }
}
