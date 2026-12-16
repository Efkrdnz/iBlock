package io.github.efkrdnz.blocktech.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/** The MinePro's record key (F7 by default): starts and stops filming yourself. */
final class TechClientKeys {
    private static KeyBinding record;

    private TechClientKeys() {
    }

    static void register() {
        record = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.blocktech.minepro_record",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F7, "key.categories.blocktech"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (record.wasPressed()) {
                MineProRecorder.toggleSelf();
            }
            MineProRecorder.tick(client);
        });
    }

    static String recordKeyName() {
        return record == null ? "F7" : record.getBoundKeyLocalizedText().getString();
    }
}
