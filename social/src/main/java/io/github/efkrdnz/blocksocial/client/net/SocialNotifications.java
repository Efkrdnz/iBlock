package io.github.efkrdnz.blocksocial.client.net;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.client.messages.ChatScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Pop-ups for things that happen while the phone is in your pocket, through the phone's notifications. */
public final class SocialNotifications {
    private static final Identifier BLOCKGRAM = BlockSocial.id("blockgram");
    private static final Identifier MESSAGES = BlockSocial.id("messages");

    private SocialNotifications() {
    }

    static void onEvent(String type, JsonObject json) {
        MinecraftClient client = MinecraftClient.getInstance();
        String name = json.has("name") ? json.get("name").getAsString() : "?";
        switch (type) {
            case "message" -> {
                String from = json.getAsJsonObject("message").get("from").getAsString();
                // No pop-up for the conversation that is open on the phone.
                if (client.currentScreen instanceof ChatScreen chat && chat.peer().equals(from)) {
                    return;
                }
                String text = io.github.efkrdnz.blocksocial.client.voice.VoiceText.preview(json.getAsJsonObject("message"));
                PhoneNotifications.post(MESSAGES, Text.translatable("social.blocksocial.toast.message", name), Text.literal(text));
            }
            case "like" -> PhoneNotifications.post(BLOCKGRAM, Text.translatable("social.blocksocial.toast.like", name), null);
            case "comment" -> PhoneNotifications.post(BLOCKGRAM, Text.translatable("social.blocksocial.toast.comment", name),
                    Text.literal(json.get("text").getAsString()));
            case "follow" -> PhoneNotifications.post(BLOCKGRAM, Text.translatable("social.blocksocial.toast.follow", name), null);
            case "post" -> PhoneNotifications.post(BLOCKGRAM, Text.translatable("social.blocksocial.toast.post", name), null);
            default -> {
            }
        }
    }
}
