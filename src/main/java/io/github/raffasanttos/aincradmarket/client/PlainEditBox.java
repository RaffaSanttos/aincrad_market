package io.github.raffasanttos.aincradmarket.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/** Campo de texto sem a sombra do texto (o EditBox do Minecraft sempre desenha com sombra). */
public class PlainEditBox extends EditBox {
    public PlainEditBox(Font font, int x, int y, int w, int h, Component label) {
        super(font, x, y, w, h, label);
    }

    @Override
    public void renderWidget(GuiGraphics g, int mx, int my, float pt) {
        Minecraft mc = Minecraft.getInstance();
        GuiGraphics plain = new GuiGraphics(mc, mc.renderBuffers().bufferSource()) {
            @Override
            public int drawString(Font font, @Nullable String text, int x, int y, int color, boolean shadow) {
                return super.drawString(font, text, x, y, color, false);
            }

            @Override
            public int drawString(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
                return super.drawString(font, text, x, y, color, false);
            }
        };
        plain.pose().last().pose().set(g.pose().last().pose());
        super.renderWidget(plain, mx, my, pt);
        plain.flush();
    }
}
