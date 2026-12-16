package io.github.efkrdnz.blocksocial.client.profile;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocksocial.client.blockgram.PostListScreen;
import io.github.efkrdnz.blocksocial.client.net.SocialClient;
import io.github.efkrdnz.blocksocial.client.net.SocialException;
import io.github.efkrdnz.blocksocial.client.ui.PlayerFaces;
import io.github.efkrdnz.blocksocial.client.ui.SocialScreen;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Who follows a player, or whom they follow. Tap a name for their profile. */
public class FollowListScreen extends SocialScreen {
    private static final int ROW = 14;
    private final List<JsonObject> players = new ArrayList<>();

    public FollowListScreen(Screen parent, String playerId, String playerName, boolean followers) {
        super(Text.translatable(followers ? "profile.blocksocial.followers_of" : "profile.blocksocial.following_of", playerName),
                parent, PostListScreen.ACCENT);
        if (SocialClient.available()) {
            status = Text.translatable("social.blocksocial.loading");
            JsonObject args = new JsonObject();
            args.addProperty("id", playerId);
            args.addProperty("kind", followers ? "followers" : "following");
            SocialClient.request("follow_list", args).whenComplete((json, error) -> {
                if (error != null) {
                    status = SocialException.describe(error);
                    return;
                }
                for (JsonElement player : json.getAsJsonArray("players")) {
                    players.add(player.getAsJsonObject());
                }
                status = players.isEmpty() ? Text.translatable("profile.blocksocial.nobody") : null;
            });
        }
    }

    @Override
    protected int renderScrolled(DrawContext ctx, int left, int top, int width, int mouseX, int mouseY) {
        int y = top + 2;
        for (JsonObject player : players) {
            String id = player.get("id").getAsString();
            String name = player.get("name").getAsString();
            if (visible(y, ROW)) {
                if (mouseX >= left && mouseX < left + width && mouseY >= y && mouseY < y + ROW && mouseY >= scrollTop()) {
                    ctx.fill(left, y, left + width, y + ROW, PhoneAppearance.modern() ? ModernUi.colors().tint() : 0x18FFFFFF);
                }
                PlayerFaces.draw(ctx, id, left + 5, y + 3, 8);
                ctx.drawText(textRenderer, name, left + 17, y + 3, player.get("online").getAsBoolean() ? ink() : mutedInk(), false);
            }
            hit(left, y, width, ROW, () -> client.setScreen(new ProfileScreen(this, id, name)));
            y += ROW;
        }
        return y - top;
    }
}
