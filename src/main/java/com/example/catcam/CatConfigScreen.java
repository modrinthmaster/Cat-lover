package com.example.catcam;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.function.IntConsumer;

public class CatConfigScreen extends Screen {

    private static final int PANEL_W = 260;
    private static final int PANEL_H = 240;

    private static final String[] HEART = {
            ".OOO...OOO.",
            "OLLRO.ORRRO",
            "OLRRROORRRO",
            "ORRRRRRRRRO",
            "ORRRRRRRRRO",
            ".ORRRRRRRO.",
            "..ORRRRRO..",
            "...ORRRO...",
            "....ORO....",
            ".....O....."
    };

    private int px, py;

    public CatConfigScreen() {
        super(Component.literal("Настройки котиков"));
    }

    @Override
    protected void init() {
        px = (width - PANEL_W) / 2;
        py = (height - PANEL_H) / 2;
        int x = px + 20;
        int w = PANEL_W - 40;

        addRenderableWidget(new HeartSlider(x, py + 52, w, 28, "Количество котов", "",
                1, 12, 1, CatConfig.catCount, v -> CatConfig.catCount = v));

        addRenderableWidget(new PoseToggle(x, py + 88, w, 28));

        addRenderableWidget(new HeartSlider(x, py + 124, w, 28, "Количество сердец", "",
                1, 10, 1, CatConfig.hearts, v -> CatConfig.hearts = v));

        addRenderableWidget(new HeartSlider(x, py + 160, w, 28, "Радиус камеры", " бл.",
                10, 80, 10, CatConfig.radiusTenths, v -> CatConfig.radiusTenths = v));

        addRenderableWidget(new SoftButton(x + 40, py + 200, w - 80, 22, "Готово", this::onClose));
    }

    @Override
    public void onClose() {
        CatConfig.save();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------- рисование ----------

    private static void heart(GuiGraphics g, int x, int y, int s, int alpha, int fill, int outline, int shine) {
        int a = alpha << 24;
        for (int r = 0; r < HEART.length; r++) {
            String line = HEART[r];
            for (int c = 0; c < line.length(); c++) {
                char ch = line.charAt(c);
                int rgb;
                if (ch == 'O') rgb = outline;
                else if (ch == 'L') rgb = shine;
                else if (ch == 'R') rgb = fill;
                else continue;
                g.fill(x + c * s, y + r * s, x + c * s + s, y + r * s + s, a | rgb);
            }
        }
    }

    private static void heartPink(GuiGraphics g, int x, int y, int s, int alpha) {
        heart(g, x, y, s, alpha, 0xFF3D6B, 0x8A0A2B, 0xFFC2D1);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        double sec = System.nanoTime() / 1_000_000_000.0;

        // фон: тёмная вишня -> розовый
        g.fillGradient(0, 0, width, height, 0xFF2A0A1E, 0xFF7A1F4A);

        // плавающие сердечки на фоне
        for (int i = 0; i < 22; i++) {
            int s = 2 + (i % 3);
            double speed = 12 + (i % 5) * 7;
            int x = (i * 67) % Math.max(1, width - 30) + 5 + (int) (Math.sin(sec + i) * 6);
            int y = height - (int) ((sec * speed + i * 53) % (height + 40)) + 10;
            heartPink(g, x, y, s, 70 + (i % 4) * 15);
        }

        // карточка-открытка
        g.fill(px - 2, py - 2, px + PANEL_W + 2, py + PANEL_H + 2, 0xFFC2185B);
        g.fill(px, py, px + PANEL_W, py + PANEL_H, 0xFFFFF0F5);
        g.fill(px + 2, py + 2, px + PANEL_W - 2, py + PANEL_H - 2, 0xFFFFB3C8);
        g.fillGradient(px + 4, py + 4, px + PANEL_W - 4, py + PANEL_H - 4, 0xFF3A0F2A, 0xFF6A1C45);

        // сердечки по углам карточки
        heartPink(g, px - 8, py - 8, 3, 255);
        heartPink(g, px + PANEL_W - 25, py - 8, 3, 255);
        heartPink(g, px - 8, py + PANEL_H - 22, 3, 255);
        heartPink(g, px + PANEL_W - 25, py + PANEL_H - 22, 3, 255);

        // заголовок
        g.pose().pushPose();
        g.pose().translate(width / 2f, py + 16, 0);
        g.pose().scale(1.5f, 1.5f, 1f);
        g.drawCenteredString(font, "Настройки котиков", 0, 0, 0xFFFFE0EA);
        g.pose().popPose();

        // маленькие сердечки по бокам заголовка
        int bounce = (int) (Math.sin(sec * 5) * 1.5);
        heartPink(g, px + 18, py + 14 + bounce, 2, 255);
        heartPink(g, px + PANEL_W - 40, py + 14 - bounce, 2, 255);

        // линия-разделитель
        g.fill(px + 20, py + 38, px + PANEL_W - 20, py + 39, 0xFFFF8FB3);
        g.fill(px + 20, py + 39, px + PANEL_W - 20, py + 40, 0x55000000);

        super.render(g, mouseX, mouseY, partialTick);
    }

    // ---------- свои элементы ----------

    private static class HeartSlider extends AbstractWidget {
        private final String label, suffix;
        private final int min, max, divisor;
        private final IntConsumer callback;
        private int val;

        HeartSlider(int x, int y, int w, int h, String label, String suffix,
                    int min, int max, int divisor, int value, IntConsumer callback) {
            super(x, y, w, h, Component.literal(label));
            this.label = label;
            this.suffix = suffix;
            this.min = min;
            this.max = max;
            this.divisor = divisor;
            this.val = value;
            this.callback = callback;
        }

        private void setFromMouse(double mx) {
            double t = Mth.clamp((mx - (getX() + 6)) / (width - 12), 0, 1);
            val = min + (int) Math.round(t * (max - min));
            callback.accept(val);
        }

        @Override
        public void onClick(double mx, double my) {
            setFromMouse(mx);
        }

        @Override
        protected void onDrag(double mx, double my, double dx, double dy) {
            setFromMouse(mx);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            int x = getX(), y = getY();
            String shown = divisor == 1 ? String.valueOf(val)
                    : String.format("%.1f", val / (double) divisor);

            Font font = Minecraft.getInstance().font;
            g.drawString(font, label, x, y, 0xFFFFD6E3, true);
            String v = shown + suffix;
            g.drawString(font, v, x + width - font.width(v), y, 0xFFFF7BA5, true);

            int ty = y + 16;
            int th = 8;
            g.fill(x, ty - 1, x + width, ty + th + 1, 0xFFC2185B);
            g.fill(x + 1, ty, x + width - 1, ty + th, 0xFF2A0A1E);

            double t = (val - min) / (double) (max - min);
            int fillW = (int) ((width - 2) * t);
            for (int i = 0; i < fillW; i++) {
                float k = i / (float) Math.max(1, width - 2);
                int r = (int) (255 - 40 * k);
                int gg = (int) (140 - 100 * k);
                int b = (int) (180 - 90 * k);
                g.fill(x + 1 + i, ty, x + 2 + i, ty + th, 0xFF000000 | (r << 16) | (gg << 8) | b);
            }
            g.fill(x + 1, ty, x + 1 + fillW, ty + 2, 0x55FFFFFF);

            int kx = x + 6 + (int) ((width - 12) * t) - 8;
            int ky = ty + th / 2 - 8;
            heartPink(g, kx, ky, 2, 255);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    private static class PoseToggle extends AbstractWidget {
        PoseToggle(int x, int y, int w, int h) {
            super(x, y, w, h, Component.literal("Поза котов"));
        }

        @Override
        public void onClick(double mx, double my) {
            CatConfig.sitting = mx < getX() + width / 2.0;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            int x = getX(), y = getY();
            Font font = Minecraft.getInstance().font;
            g.drawString(font, "Поза котов", x, y, 0xFFFFD6E3, true);

            int by = y + 14;
            int bh = 14;
            int half = width / 2;
            g.fill(x, by - 1, x + width, by + bh + 1, 0xFFC2185B);

            drawSegment(g, font, x + 1, by, half - 1, bh, "Сидят", CatConfig.sitting);
            drawSegment(g, font, x + half, by, width - half - 1, bh, "Стоят", !CatConfig.sitting);
        }

        private void drawSegment(GuiGraphics g, Font font, int x, int y, int w, int h, String text, boolean on) {
            if (on) {
                g.fillGradient(x, y, x + w, y + h, 0xFFFF7BA5, 0xFFD81B60);
                g.fill(x, y, x + w, y + 1, 0x66FFFFFF);
            } else {
                g.fill(x, y, x + w, y + h, 0xFF2A0A1E);
            }
            g.drawCenteredString(font, text, x + w / 2, y + 3, on ? 0xFFFFFFFF : 0xFFB5809A);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    private static class SoftButton extends AbstractWidget {
        private final Runnable action;

        SoftButton(int x, int y, int w, int h, String text, Runnable action) {
            super(x, y, w, h, Component.literal(text));
            this.action = action;
        }

        @Override
        public void onClick(double mx, double my) {
            action.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            int x = getX(), y = getY();
            boolean hot = isHoveredOrFocused();
            g.fill(x, y, x + width, y + height, 0xFFFFF0F5);
            g.fillGradient(x + 1, y + 1, x + width - 1, y + height - 1,
                    hot ? 0xFFFF8FB3 : 0xFFFF5C8D, hot ? 0xFFE91E63 : 0xFFC2185B);
            g.fill(x + 1, y + 1, x + width - 1, y + 2, 0x66FFFFFF);
            Font font = Minecraft.getInstance().font;
            g.drawCenteredString(font, getMessage(), x + width / 2, y + (height - 8) / 2, 0xFFFFFFFF);
            heartPink(g, x + 8, y + height / 2 - 5, 1, 255);
            heartPink(g, x + width - 19, y + height / 2 - 5, 1, 255);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}