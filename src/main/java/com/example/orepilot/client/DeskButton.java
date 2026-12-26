package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Keeps vanilla focus, keyboard navigation, narration and the user's click sounds. */
final class DeskButton extends Button {
    enum Tone {
        STANDARD,
        PRIMARY,
        ALERT,
        TAB,
        SELECTED
    }

    private Tone tone = Tone.STANDARD;

    DeskButton(int x, int y, int width, Component text, Runnable action) {
        super(x, y, width, 20, text, ignored -> action.run(), DEFAULT_NARRATION);
    }

    DeskButton tone(Tone value) {
        tone = value;
        return this;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hover = active && isHoveredOrFocused();
        int fill, ink, line;
        if (!active) {
            fill = 0xff132332;
            line = 0xff253747;
            ink = 0xff77909e;
        } else {
            fill =
                    switch (tone) {
                        case PRIMARY -> hover ? 0xffa0f3d6 : 0xff69e1bc;
                        case ALERT -> hover ? 0xff713c40 : 0xff392c35;
                        case TAB -> hover ? 0xff213e50 : 0xff122433;
                        case SELECTED -> 0xff174942;
                        default -> hover ? 0xff31546a : 0xff20394d;
                    };
            ink =
                    switch (tone) {
                        case PRIMARY -> 0xff0a2626;
                        case ALERT -> 0xffffc4b4;
                        case SELECTED -> 0xff9dfae0;
                        default -> hover ? 0xffffffff : DeskScreen.LIGHT;
                    };
            line =
                    hover
                            ? 0xffb7fbea
                            : switch (tone) {
                                case PRIMARY -> 0xff9af1d7;
                                case ALERT -> 0xff694449;
                                case SELECTED -> 0xff48847c;
                                case TAB -> 0xff213747;
                                default -> 0xff365266;
                            };
        }
        g.fill(x, y, x + w, y + h, line);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        if (tone == Tone.SELECTED) g.fill(x, y + h - 2, x + w, y + h, DeskScreen.ACCENT);
        var font = Minecraft.getInstance().font;
        renderScrollingString(g, font, getMessage(), x + 3, y, x + w - 3, y + h, ink);
    }
}
