package io.github.efkrdnz.blockphone.client.api;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.settings.PhoneSettings;
import net.minecraft.util.Identifier;

/** Local presentation. Query at open time, not once at mod initialization. */
public final class PhoneAppearance {
    public static final Identifier CLASSIC_OS = BlockPhone.id("iblock");
    public static final Identifier SKY_OS = BlockPhone.id("sky");
    public static final Identifier CLASSIC_MODEL = BlockPhone.id("standard");
    public static final Identifier PRO_MODEL = BlockPhone.id("pro");

    private static final String SKY_ID = SKY_OS.toString();

    private PhoneAppearance() {
    }

    public static boolean modern() {
        return SKY_ID.equals(PhoneSettings.get().operatingSystem);
    }

    public static Identifier os() {
        return modern() ? SKY_OS : CLASSIC_OS;
    }

    public static Identifier model() {
        return modern() ? PRO_MODEL : CLASSIC_MODEL;
    }

    /** Switch the local preset. Reopen the current screen to lay it out again. */
    public static void setModern(boolean modern) {
        if (modern != modern()) {
            PhoneSettings.get().operatingSystem = (modern ? SKY_OS : CLASSIC_OS).toString();
            PhoneSettings.save();
        }
    }
}
