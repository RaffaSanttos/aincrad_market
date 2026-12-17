package io.github.raffasanttos.aincradmarket.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/** Desenho comum às telas no estilo dos menus do SAO (Atributos e Árvores). */
final class SaoDraw {
    private SaoDraw() {}

    /** Retângulo com cantos cortados (1 px), o "arredondado" dos menus do SAO. */
    static void round(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 1, y, x + w - 1, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    static void item(GuiGraphics g, ItemStack s, float x, float y, float scale) {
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
    static void fit(GuiGraphics g, Font font, String text, int x, int y, int maxW, int color) {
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

    /** Linha com espessura em qualquer ângulo (um quad). */
    static void line(GuiGraphics g, float x1, float y1, float x2, float y2, float width, int color) {
        float dx = x2 - x1, dy = y2 - y1;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 0.01F) return;
        float nx = -dy / len * width / 2F, ny = dx / len * width / 2F;
        float a = (color >>> 24) / 255F, r = (color >> 16 & 255) / 255F, gr = (color >> 8 & 255) / 255F, b = (color & 255) / 255F;
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        // As duas voltas, para aparecer seja qual for o sentido da linha.
        vc.vertex(m, x1 + nx, y1 + ny, 0).color(r, gr, b, a).endVertex();
        vc.vertex(m, x1 - nx, y1 - ny, 0).color(r, gr, b, a).endVertex();
        vc.vertex(m, x2 - nx, y2 - ny, 0).color(r, gr, b, a).endVertex();
        vc.vertex(m, x2 + nx, y2 + ny, 0).color(r, gr, b, a).endVertex();
        vc.vertex(m, x1 + nx, y1 + ny, 0).color(r, gr, b, a).endVertex();
        vc.vertex(m, x2 + nx, y2 + ny, 0).color(r, gr, b, a).endVertex();
        vc.vertex(m, x2 - nx, y2 - ny, 0).color(r, gr, b, a).endVertex();
        vc.vertex(m, x1 - nx, y1 - ny, 0).color(r, gr, b, a).endVertex();
    }

    /** Aproxima do alvo com a mesma velocidade em qualquer FPS. */
    static float approach(float current, float target, float dt, float speed) {
        return Mth.lerp(1F - (float) Math.exp(-dt * speed), current, target);
    }

    static float ease(float t) {
        float u = 1 - t;
        return 1 - u * u * u;
    }

    /** Mistura duas cores ARGB. */
    static int mix(int a, int b, float t) {
        t = Mth.clamp(t, 0F, 1F);
        int r = 0;
        for (int s = 0; s < 32; s += 8) {
            int ca = a >>> s & 255, cb = b >>> s & 255;
            r |= Math.round(ca + (cb - ca) * t) << s;
        }
        return r;
    }
}
