package io.github.raffasanttos.aincradmarket.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** Botão chapado no estilo dos menus do SAO: branco, destaque amarelo no selecionado. */
public class FlatButton extends AbstractButton {
    private final Runnable action;
    private boolean selected;

    public FlatButton(int x, int y, int w, int h, Component label, Runnable action) {
        super(x, y, w, h, label);
        this.action = action;
    }

    public FlatButton selected(boolean s) {
        selected = s;
        return this;
    }

    @Override
    public void onPress() {
        action.run();
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
        int x = getX(), y = getY();
        int bg = !active ? MarketScreen.DISABLED : selected ? MarketScreen.ACCENT : isHovered() ? MarketScreen.HOVER : MarketScreen.WHITE;
        g.fill(x, y, x + width, y + height, bg);
        g.fill(x, y + height - 1, x + width, y + height, MarketScreen.LINE);
        var font = Minecraft.getInstance().font;
        int color = active ? MarketScreen.TEXT : MarketScreen.TEXT_DIM;
        int tw = font.width(getMessage());
        g.drawString(font, getMessage(), x + (width - tw) / 2, y + (height - 8) / 2, color, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
