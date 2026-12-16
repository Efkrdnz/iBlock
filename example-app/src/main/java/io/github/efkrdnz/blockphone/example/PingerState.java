package io.github.efkrdnz.blockphone.example;

import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import net.minecraft.text.Text;

/** The app's state. A real app would save it, or get it from its server side. */
final class PingerState {
    static int pings;
    static int unseen;
    /** Changed in the app's settings page. */
    static boolean loud = true;

    private PingerState() {
    }

    static void ping() {
        pings++;
        unseen++;
        Text title = Text.translatable("pinger.blockphone_example.toast", pings);
        Text message = loud ? Text.translatable("pinger.blockphone_example.toast.loud") : null;
        PhoneNotifications.post(ExampleApp.APP_ID, title, message);
    }
}
