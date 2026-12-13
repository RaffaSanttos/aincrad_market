package io.github.raffasanttos.aincradmarket.client;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Confirmation popup in the Sword Art Online menu style: a pale panel with the title on top and
 * two round buttons, a blue circle (yes) and a red cross (no). Drawn entirely in code, no textures.
 * Enter confirms, Esc cancels.
 */
public class SaoConfirmScreen extends Screen {

    private static final int PANEL_TOP = 0xF2F4F4F4, PANEL_BODY = 0xEDE2E2E2, PANEL_FOOT = 0xE8D2D2D2;
    private static final int LINE = 0xFFB8B8B8, SHADOW = 0x40000000;
    private static final int TEXT = 0xFF505050, TITLE = 0xFF3A3A3A;
    private static final int BLUE = 0xFF3D8FE0, BLUE_HOVER = 0xFF62A8F0;
    private static final int RED = 0xFFD8414F, RED_HOVER = 0xFFEE6370;
    private static final int RADIUS = 13, OPEN_TICKS = 4;

    private final Screen parent;
    private final Component message;
    private final BooleanConsumer callback;
    private int px, py, pw, ph, yesX, noX, btnY;
    private int age;
    private boolean answered;

    public SaoConfirmScreen(Screen parent, Component title, Component message, BooleanConsumer callback) {
        super(title);
        this.parent = parent;
        this.message = message;
        this.callback = callback;
    }

    @Override
    protected void init() {
        if (parent != null) parent.init(minecraft, width, height);
        pw = Math.min(220, width - 20);
        int lines = font.split(message, pw - 20).size();
        ph = 24 + 10 + lines * 10 + 8 + RADIUS * 2 + 14;
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        btnY = py + ph - 7 - RADIUS;
        yesX = px + pw / 2 - 34;
        noX = px + pw / 2 + 34;
        if (age == 0) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.6F, 0.5F));
    }

    @Override
    public void tick() {
        age++;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (parent != null) parent.render(g, -1, -1, pt);
        g.fill(0, 0, width, height, 0x66000000);

        float open = Mth.clamp((age + pt) / OPEN_TICKS, 0F, 1F);
        float scale = 0.85F + 0.15F * open;
        g.pose().pushPose();
        g.pose().translate(width / 2F, height / 2F, 400F);
        g.pose().scale(scale, scale, 1F);
        g.pose().translate(-width / 2F, -height / 2F, 0F);

        int bodyTop = py + 22, footTop = btnY - RADIUS - 7;
        g.fill(px + 2, py + 2, px + pw + 2, py + ph + 2, SHADOW);
        g.fill(px, py, px + pw, bodyTop, PANEL_TOP);
        g.fill(px, bodyTop, px + pw, footTop, PANEL_BODY);
        g.fill(px, footTop, px + pw, py + ph, PANEL_FOOT);
        g.fill(px + 6, bodyTop, px + pw - 6, bodyTop + 1, LINE);
        g.fill(px + 6, footTop, px + pw - 6, footTop + 1, LINE);

        g.drawString(font, title, px + (pw - font.width(title)) / 2, py + 8, TITLE, false);
        List<FormattedCharSequence> lines = font.split(message, pw - 20);
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence l = lines.get(i);
            g.drawString(font, l, px + (pw - font.width(l)) / 2, bodyTop + 9 + i * 10, TEXT, false);
        }

        boolean overYes = over(mx, my, yesX), overNo = over(mx, my, noX);
        drawButton(g, yesX, btnY, overYes ? BLUE_HOVER : BLUE, true);
        drawButton(g, noX, btnY, overNo ? RED_HOVER : RED, false);
        g.pose().popPose();
    }

    /** White rimmed disc with a ring (yes) or a cross (no) in the middle. */
    private static void drawButton(GuiGraphics g, int cx, int cy, int color, boolean yes) {
        disc(g, cx, cy + 1, RADIUS + 1, 0x30000000);
        disc(g, cx, cy, RADIUS + 1, 0xFFFFFFFF);
        disc(g, cx, cy, RADIUS - 1, color);
        if (yes) {
            disc(g, cx, cy, 6, 0xFFFFFFFF);
            disc(g, cx, cy, 4, color);
        } else {
            for (int i = -5; i <= 5; i++) {
                g.fill(cx + i - 1, cy + i - 1, cx + i + 2, cy + i + 2, 0xFFFFFFFF);
                g.fill(cx + i - 1, cy - i - 1, cx + i + 2, cy - i + 2, 0xFFFFFFFF);
            }
        }
    }

    private static void disc(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int w = (int) Math.round(Math.sqrt(r * r - dy * dy + 0.5));
            g.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, color);
        }
    }

    private boolean over(double mx, double my, int cx) {
        double dx = mx - cx, dy = my - btnY;
        return dx * dx + dy * dy <= (RADIUS + 1) * (RADIUS + 1);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && age >= OPEN_TICKS) {
            if (over(mx, my, yesX)) return answer(true);
            if (over(mx, my, noX)) return answer(false);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) return answer(true);
        if (key == GLFW.GLFW_KEY_ESCAPE) return answer(false);
        return super.keyPressed(key, scan, mods);
    }

    private boolean answer(boolean yes) {
        if (answered) return true;
        answered = true;
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), yes ? 1.4F : 0.8F, 0.5F));
        callback.accept(yes);
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
