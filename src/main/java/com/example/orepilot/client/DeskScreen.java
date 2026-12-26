package com.example.orepilot.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

abstract class DeskScreen extends Screen {
    static final int LIGHT = 0xFFE1EEF4, DIM = 0xFFA3BDCE, ACCENT = 0xFF72E3C5, WARN = 0xFFFFB67A;
    final Screen parent;
    int x, y, w;
    String tooltip;

    DeskScreen(Screen parent, Component title) {
        super(title);
        this.parent = parent;
    }

    @Override
    protected void init() {
        w = Math.min(width - 22, 414);
        x = (width - w) / 2;
        y = (height - 226) / 2;
    }

    DeskButton button(Component text, int left, int top, int size, Runnable action) {
        return addRenderableWidget(new DeskButton(x + left, y + top, size, text, action));
    }

    EditBox input(int left, int top, int size, int max, String value, Component hint) {
        var field = new EditBox(font, x + left, y + top, size, 18, hint);
        field.setMaxLength(max);
        field.setValue(value);
        field.setHint(hint);
        return addRenderableWidget(field);
    }

    void frame(GuiGraphics g, String right) {
        tooltip = null;
        renderBackground(g);
        g.fill(x - 5, y - 3, x + w + 8, y + 233, 0x6c000000);
        g.fill(x - 6, y - 5, x + w + 6, y + 231, 0xff385164);
        g.fillGradient(x - 5, y - 4, x + w + 5, y + 230, 0xfa142735, 0xfe0e1a27);
        g.fill(x - 6, y - 5, x + w + 6, y - 4, 0xff527282);
        g.fill(x - 6, y - 5, x + 50, y - 3, ACCENT);
        g.fill(x + 1, y + 3, x + 4, y + 12, ACCENT);
        g.drawString(font, title, x + 9, y + 3, LIGHT, false);
        right = font.plainSubstrByWidth(right, Math.max(10, w - font.width(title) - 20));
        g.drawString(font, right, x + w - 2 - font.width(right), y + 3, ACCENT, false);
    }

    void line(GuiGraphics g, int left, int top, int size, String value, int color, int mx, int my) {
        if (font.width(value) > size) {
            if (mx >= x + left && mx < x + left + size && my >= y + top - 2 && my < y + top + 11)
                tooltip = value;
            value = font.plainSubstrByWidth(value, size - 9) + "…";
        }
        g.drawString(font, value, x + left, y + top, color, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        if (tooltip != null)
            g.renderTooltip(
                    font, font.split(Component.literal(tooltip), Math.min(w - 20, 265)), mx, my);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
