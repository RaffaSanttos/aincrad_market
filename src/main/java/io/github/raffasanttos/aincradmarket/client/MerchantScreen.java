package io.github.raffasanttos.aincradmarket.client;

import io.github.raffasanttos.aincradmarket.Config;
import io.github.raffasanttos.aincradmarket.economy.Col;
import io.github.raffasanttos.aincradmarket.merchant.TravelingMerchant.Offer;
import io.github.raffasanttos.aincradmarket.net.Network;
import io.github.raffasanttos.aincradmarket.value.Values;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static io.github.raffasanttos.aincradmarket.client.MarketScreen.*;

/** Ofertas do mercador ambulante: poucos itens, com desconto e unidades contadas. */
public class MerchantScreen extends Screen {
    private static final int ROW = 24;

    private final int entityId;
    private List<Offer> offers;
    private final List<FlatButton> buttons = new ArrayList<>();
    private int left, top, w, h;

    public MerchantScreen(int entityId, List<Offer> offers) {
        super(Component.literal("Mercador Ambulante"));
        this.entityId = entityId;
        this.offers = offers;
    }

    public int entityId() {
        return entityId;
    }

    public void setOffers(List<Offer> offers) {
        this.offers = offers;
        updateButtons();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        w = Math.min(width - 16, 300);
        h = Math.min(height - 16, 40 + offers.size() * ROW + 24);
        left = (width - w) / 2;
        top = (height - h) / 2;
        buttons.clear();
        for (int i = 0; i < offers.size(); i++) {
            int idx = i;
            buttons.add(addRenderableWidget(new FlatButton(left + w - 70, top + 30 + i * ROW + 4, 62, 15,
                    Component.literal("Comprar"), () -> Network.CHANNEL.sendToServer(new Network.MerchantBuy(entityId, idx)))));
        }
        updateButtons();
    }

    private boolean levelOk(Offer o) {
        Player p = minecraft.player;
        return p != null && (p.isCreative() || ClientProgression.level() >= Config.requiredLevel(Values.of(o.item())));
    }

    private void updateButtons() {
        for (int i = 0; i < buttons.size() && i < offers.size(); i++) {
            Offer o = offers.get(i);
            buttons.get(i).active = o.stock() > 0 && o.price() <= ClientMarket.balance() && levelOk(o);
            buttons.get(i).setMessage(Component.literal(o.stock() > 0 ? "Comprar" : "Esgotado"));
        }
    }

    @Override
    public void tick() {
        Entity e = minecraft.level == null ? null : minecraft.level.getEntity(entityId);
        if (e == null || !e.isAlive() || minecraft.player == null || minecraft.player.distanceToSqr(e) > 8 * 8) {
            onClose();
            return;
        }
        updateButtons();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fill(left, top, left + w, top + h, PANEL);
        g.fill(left, top, left + w, top + 22, HEADER);
        g.fill(left, top + 22, left + w, top + 23, ACCENT);
        g.drawString(font, "Mercador Ambulante", left + 8, top + 7, TEXT, false);
        String bal = Col.format(ClientMarket.balance());
        g.drawString(font, bal, left + w - 8 - font.width(bal), top + 7, GOLD, false);

        ItemStack hovered = ItemStack.EMPTY;
        for (int i = 0; i < offers.size(); i++) {
            Offer o = offers.get(i);
            int y = top + 30 + i * ROW;
            g.fill(left + 6, y, left + w - 6, y + ROW - 2, WHITE);
            ItemStack st = new ItemStack(o.item());
            g.renderItem(st, left + 10, y + 3);
            if (mx >= left + 8 && mx < left + 28 && my >= y && my < y + ROW - 2) hovered = st;
            String name = font.plainSubstrByWidth(st.getHoverName().getString(), w - 170);
            g.drawString(font, name, left + 32, y + 3, o.stock() > 0 ? TEXT : TEXT_DIM, false);
            String old = Col.format(o.normal());
            g.drawString(font, old, left + 32, y + 13, TEXT_DIM, false);
            g.fill(left + 32, y + 16, left + 32 + font.width(old), y + 17, TEXT_DIM);
            g.drawString(font, Col.format(o.price()), left + 38 + font.width(old), y + 13,
                    o.price() <= ClientMarket.balance() ? GOLD : RED, false);
            String stock = o.stock() > 0 ? "×" + o.stock() : "";
            g.drawString(font, stock, left + w - 76 - font.width(stock), y + 8, TEXT_DIM, false);
            if (!levelOk(o)) g.drawString(font, "LV " + Config.requiredLevel(Values.of(o.item())), left + w - 100, y + 8, RED, false);
        }

        String msg = ClientMarket.message();
        g.drawString(font, msg.isEmpty() ? "Agache e clique nele para as trocas normais." : msg, left + 8, top + h - 14,
                msg.isEmpty() ? TEXT_DIM : ClientMarket.messageOk() ? GREEN : RED, false);

        super.render(g, mx, my, pt);
        if (!hovered.isEmpty()) g.renderTooltip(font, hovered, mx, my);
    }
}
