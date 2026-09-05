package com.example.orepilot.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

public final class OrePilotKeyMappings {
    public static final KeyMapping OPEN_DASHBOARD = new KeyMapping(
            "key.orepilot.open_dashboard",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_O,
            "key.categories.orepilot"
    );

    private OrePilotKeyMappings() {
    }
}
