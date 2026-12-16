package io.github.efkrdnz.blocksocial.server;

import com.google.gson.JsonObject;
import io.github.efkrdnz.blocksocial.PageKey;
import io.github.efkrdnz.blocksocial.client.ui.LinkText;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

public final class WebAccessCheck {
    private final UUID owner = UUID.randomUUID();
    private final UUID reader = UUID.randomUUID();
    private final SocialData social = new SocialData();
    private WebData data = new WebData();
    private final JsonObject args = new JsonObject();

    public static void main(String[] ignored) {
        new WebAccessCheck().run();
        System.out.println("BlockWeb access checks passed");
    }

    private JsonObject call(UUID actor, String action) {
        return WebServer.dispatch(actor, action, args, data, social);
    }

    private void denied(UUID actor, String action) {
        try {
            call(actor, action);
            throw new AssertionError(action);
        } catch (SocialServer.Refused refused) {
            check("not_allowed".equals(refused.getMessage()));
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private String change() {
        String salt = PageKey.random();
        String key = PageKey.derive(PageKey.random().toCharArray(), salt);
        args.addProperty("salt", salt);
        args.addProperty("verifier", key);
        call(owner, "web_lock");
        args.remove("salt");
        args.remove("verifier");
        return key;
    }

    private JsonObject prompt() {
        JsonObject reply = call(reader, "web_get");
        check(reply.size() == 2 && reply.has("salt") && reply.has("nonce"));
        return reply;
    }

    private void run() {
        check(LinkText.find("See orchard.block/notes").getFirst().url().equals("orchard.block/notes"));
        args.addProperty("address", "orchard.block");
        args.addProperty("unlisted", true);
        check(call(owner, "web_create").get("canEdit").getAsBoolean());
        check(call(owner, "web_directory").getAsJsonArray("mine").size() == 1);
        for (String sort : new String[]{"popular", "new"}) {
            args.addProperty("sort", sort);
            JsonObject directory = call(reader, "web_directory");
            check(directory.getAsJsonArray("sites").isEmpty() && directory.getAsJsonArray("mine").isEmpty()
                    && directory.get("total").getAsInt() == 0);
        }
        check(call(reader, "web_get").has("markup"));
        args.addProperty("page", "notes");
        args.addProperty("markup", "Spring notes");
        call(owner, "web_save_page");
        String key = change();
        for (String action : new String[]{"web_save_page", "web_settings", "web_delete_page", "web_lock"}) {
            denied(reader, action);
        }
        data = WebData.read(data.writeNbt(new NbtCompound(), null), null);
        check(data.sites.get("orchard").unlisted && data.sitesOf(owner) == 1);
        JsonObject first = prompt();
        args.addProperty("proof", PageKey.proof(key, first.get("nonce").getAsString()));
        JsonObject unlocked = call(reader, "web_get");
        check("Spring notes".equals(unlocked.get("markup").getAsString()) && !unlocked.get("canEdit").getAsBoolean());
        args.remove("proof");
        args.addProperty("unlisted", false);
        call(owner, "web_settings");
        check(call(reader, "web_directory").getAsJsonArray("sites").size() == 1);
        String oldNonce = prompt().get("nonce").getAsString();
        String next = change();
        args.addProperty("proof", PageKey.proof(key, oldNonce));
        JsonObject retry = prompt();
        args.addProperty("proof", PageKey.proof(next, retry.get("nonce").getAsString()));
        check(call(reader, "web_get").has("markup"));
        args.remove("proof");
        args.addProperty("clear", true);
        call(owner, "web_lock");
        args.remove("clear");
        check(call(reader, "web_get").has("markup"));
        change();
        call(owner, "web_delete_page");
        call(owner, "web_save_page");
        check(call(reader, "web_get").has("markup"));
        NbtCompound legacy = data.writeNbt(new NbtCompound(), null);
        var site = legacy.getList("sites", NbtElement.COMPOUND_TYPE).getCompound(0);
        site.remove("unlisted");
        site.remove("owner");
        data = WebData.read(legacy, null);
        check(!call(reader, "web_get").get("canEdit").getAsBoolean());
        denied(reader, "web_settings");
        denied(owner, "web_save_page");
        check(data.sites.get("orchard").owner == null && !data.sites.get("orchard").unlisted);
    }
}
