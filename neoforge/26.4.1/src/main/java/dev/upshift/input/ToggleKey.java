package dev.upshift.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/**
 * Toggle key for upscaling (F9 by default).
 */
public final class ToggleKey {
    private static final KeyMapping.Category CATEGORY =
        KeyMapping.Category.register(Identifier.parse("upshift:controls"));
    public static final KeyMapping MENU = new KeyMapping(
        "key.upshift.settings", InputConstants.Type.KEYBOARD, InputConstants.KEY_F8, CATEGORY);
    public static final KeyMapping MAPPING = new KeyMapping(
        "key.upshift.toggle_upscaling",
        InputConstants.Type.KEYBOARD,
        InputConstants.KEY_F9,
        CATEGORY
    );

    private ToggleKey() {
    }
}