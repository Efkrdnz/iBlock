package io.github.efkrdnz.blocksocial.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.efkrdnz.blocksocial.BlockSocial;
import io.github.efkrdnz.blocksocial.server.SocialServer.Refused;
import io.github.efkrdnz.blocksocial.PageKey;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * BlockWeb: small sites the players of a world make on their phones, at addresses like
 * {@code shop.block}. Each site has pages written in a little markup (see the client's
 * WebMarkup). Everything is checked and stored here, in the world.
 */
final class WebServer {
    static final int MAX_SITES_PER_PLAYER = 3;
    static final int MAX_PAGES = 10;
    static final int MAX_IMAGES = 20;
    static final int MAX_MARKUP = 6000;
    static final int MAX_LINES = 400;
    static final int TITLE = 40;
    static final int COLORS = 8;
    private static final int DIRECTORY = 100;
    private static final long VIEW_AGAIN_MS = 30 * 60 * 1000L;
    private static final Pattern ADDRESS = Pattern.compile("[a-z0-9][a-z0-9-]{1,18}[a-z0-9]");
    private static final Pattern PAGE = Pattern.compile("[a-z0-9][a-z0-9-]{0,19}");
    private static final Set<String> RESERVED = Set.of("blockweb", "block", "www", "help", "search", "new", "admin", "server");

    /** When each player last counted as a visitor of each site. */
    private static final Map<UUID, Map<String, Long>> lastView = new HashMap<>();

    private WebServer() {
    }

    static JsonObject handle(ServerPlayerEntity player, String action, JsonObject args, SocialData social) {
        WebData data = WebData.get(player.getServer());
        if (action.equals("web_image")) return image(player, data, args);
        if (action.equals("web_delete_site")) return deleteSite(player, data, args);
        return dispatch(player.getUuid(), action, args, data, social);
    }

    static JsonObject dispatch(UUID player, String action, JsonObject args, WebData data, SocialData social) {
        return switch (action) {
            case "web_directory" -> directory(player, data, social, args);
            case "web_get" -> get(player, data, social, args);
            case "web_create" -> create(player, data, social, args);
            case "web_save_page" -> savePage(player, data, social, args);
            case "web_delete_page" -> deletePage(player, data, social, args);
            case "web_settings" -> settings(player, data, social, args);
            case "web_lock" -> lock(player, data, social, args);
            default -> throw new Refused("unknown_action");
        };
    }

    static void forget(ServerPlayerEntity player) {
        lastView.remove(player.getUuid());
        WebData.get(player.getServer()).challenges.remove(player.getUuid());
    }

    // ---- actions ----

    private static JsonObject directory(UUID player, WebData data, SocialData social, JsonObject args) {
        boolean popular = SocialServer.Fields.string(args, "sort").equals("popular");
        Comparator<WebData.Site> order = popular
                ? Comparator.comparingInt((WebData.Site s) -> s.views).reversed().thenComparing(s -> -s.updated)
                : Comparator.comparingLong((WebData.Site s) -> s.updated).reversed();
        JsonArray list = new JsonArray();
        data.sites.values().stream().filter(s -> !s.unlisted).sorted(order).limit(DIRECTORY).forEach(site -> list.add(summary(social, site)));
        JsonArray mine = new JsonArray();
        data.sites.values().stream().filter(s -> s.ownedBy(player))
                .sorted(Comparator.comparingLong((WebData.Site s) -> s.created))
                .forEach(site -> mine.add(summary(social, site)));
        JsonObject out = new JsonObject();
        out.add("sites", list);
        out.add("mine", mine);
        out.addProperty("total", data.sites.values().stream().filter(s -> !s.unlisted).count());
        out.addProperty("limit", MAX_SITES_PER_PLAYER);
        return out;
    }

    private static JsonObject get(UUID player, WebData data, SocialData social, JsonObject args) {
        WebData.Site site = requireSite(data, args);
        String page = SocialServer.Fields.string(args, "page");
        if (page.isEmpty()) {
            page = "home";
        }
        String markup = site.pages.get(page);
        if (markup == null) {
            throw new Refused("web_no_page");
        }
        if (!site.ownedBy(player)) {
            WebData.Lock lock = site.locks.get(page);
            if (lock != null) {
                if (!lock.valid()) throw new Refused("not_allowed");
                WebData.Challenge challenge = data.challenges.remove(player);
                String proof = SocialServer.Fields.string(args, "proof");
                if (challenge == null || challenge.lock() != lock
                        || System.nanoTime() - challenge.issued() > 120_000_000_000L
                        || !proof.matches("[0-9a-f]{64}")
                        || !MessageDigest.isEqual(HexFormat.of().parseHex(proof),
                                HexFormat.of().parseHex(PageKey.proof(lock.verifier, challenge.nonce())))) {
                    String nonce = PageKey.random();
                    data.challenges.put(player, new WebData.Challenge(lock, nonce, System.nanoTime()));
                    JsonObject prompt = new JsonObject();
                    prompt.addProperty("nonce", nonce);
                    prompt.addProperty("salt", lock.salt);
                    return prompt;
                }
            }
            long now = System.currentTimeMillis();
            Map<String, Long> seen = lastView.computeIfAbsent(player, k -> new HashMap<>());
            Long last = seen.get(site.address);
            if (last == null || now - last > VIEW_AGAIN_MS) {
                seen.put(site.address, now);
                site.views++;
                data.markDirty();
            }
        }
        JsonObject out = new JsonObject();
        out.add("site", summary(social, site));
        out.addProperty("page", page);
        out.addProperty("markup", markup);
        out.addProperty("protected", site.locks.containsKey(page));
        JsonArray pages = new JsonArray();
        site.pages.keySet().forEach(pages::add);
        out.add("pages", pages);
        out.addProperty("canEdit", site.ownedBy(player));
        out.addProperty("isOwner", site.ownedBy(player));
        return out;
    }

    private static JsonObject create(UUID player, WebData data, SocialData social, JsonObject args) {
        String address = normalize(SocialServer.Fields.string(args, "address"));
        if (!ADDRESS.matcher(address).matches()) {
            throw new Refused("web_bad_address");
        }
        if (RESERVED.contains(address)) {
            throw new Refused("web_reserved");
        }
        if (data.sites.containsKey(address)) {
            throw new Refused("web_taken");
        }
        if (data.sitesOf(player) >= MAX_SITES_PER_PLAYER) {
            throw new Refused("web_too_many_sites");
        }
        String title = TextRules.clean(SocialServer.Fields.string(args, "title"), TITLE);
        if (title.isEmpty()) {
            title = address;
        }
        WebData.Site site = new WebData.Site();
        site.address = address;
        site.owner = player;
        site.unlisted = args.has("unlisted") && args.get("unlisted").getAsBoolean();
        site.title = title;
        site.color = Math.floorMod(args.has("color") ? args.get("color").getAsInt() : 0, COLORS);
        site.created = site.updated = System.currentTimeMillis();
        site.pages.put("home", "# " + title + "\nWelcome to my site on BlockWeb!\n\n## About\n"
                + "Tap the pencil at the top to edit this page.");
        data.sites.put(address, site);
        data.markDirty();
        JsonObject query = new JsonObject();
        query.addProperty("address", address);
        return get(player, data, social, query);
    }

    private static JsonObject savePage(UUID player, WebData data, SocialData social, JsonObject args) {
        WebData.Site site = requireEditable(player, data, args);
        String page = SocialServer.Fields.string(args, "page");
        if (!PAGE.matcher(page).matches()) {
            throw new Refused("web_bad_page");
        }
        if (!site.pages.containsKey(page) && site.pages.size() >= MAX_PAGES) {
            throw new Refused("web_too_many_pages");
        }
        site.pages.put(page, cleanMarkup(SocialServer.Fields.string(args, "markup")));
        site.updated = System.currentTimeMillis();
        data.markDirty();
        JsonObject query = new JsonObject();
        query.addProperty("address", site.address);
        query.addProperty("page", page);
        return get(player, data, social, query);
    }

    private static JsonObject deletePage(UUID player, WebData data, SocialData social, JsonObject args) {
        WebData.Site site = requireEditable(player, data, args);
        String page = SocialServer.Fields.string(args, "page");
        if (page.equals("home")) {
            throw new Refused("web_keep_home");
        }
        if (site.pages.remove(page) != null) {
            site.locks.remove(page);
            site.updated = System.currentTimeMillis();
            data.markDirty();
        }
        JsonObject out = new JsonObject();
        out.add("site", summary(social, site));
        return out;
    }

    private static JsonObject lock(UUID player, WebData data, SocialData social, JsonObject args) {
        WebData.Site site = requireEditable(player, data, args);
        String page = SocialServer.Fields.string(args, "page");
        if (!site.pages.containsKey(page)) throw new Refused("web_no_page");
        if (args.has("clear") && args.get("clear").getAsBoolean()) {
            site.locks.remove(page);
        } else {
            WebData.Lock key = new WebData.Lock(SocialServer.Fields.string(args, "salt"), SocialServer.Fields.string(args, "verifier"));
            if (!key.valid()) throw new Refused("not_allowed");
            site.locks.put(page, key);
        }
        site.updated = System.currentTimeMillis();
        data.markDirty();
        return get(player, data, social, args);
    }

    private static JsonObject settings(UUID player, WebData data, SocialData social, JsonObject args) {
        WebData.Site site = requireEditable(player, data, args);
        String title = TextRules.clean(SocialServer.Fields.string(args, "title"), TITLE);
        if (!title.isEmpty()) {
            site.title = title;
        }
        if (args.has("unlisted")) site.unlisted = args.get("unlisted").getAsBoolean();
        if (args.has("color")) {
            site.color = Math.floorMod(args.get("color").getAsInt(), COLORS);
        }
        site.updated = System.currentTimeMillis();
        data.markDirty();
        JsonObject out = new JsonObject();
        out.add("site", summary(social, site));
        return out;
    }

    private static JsonObject deleteSite(ServerPlayerEntity player, WebData data, JsonObject args) {
        WebData.Site site = requireEditable(player.getUuid(), data, args);
        data.sites.remove(site.address);
        data.markDirty();
        MinecraftServer server = player.getServer();
        site.images.forEach(id -> ImageStore.delete(server, id));
        return new JsonObject();
    }

    private static JsonObject image(ServerPlayerEntity player, WebData data, JsonObject args) {
        WebData.Site site = requireEditable(player.getUuid(), data, args);
        if (site.images.size() >= MAX_IMAGES) {
            throw new Refused("web_too_many_images");
        }
        byte[] png = SocialServer.takeUpload(player, args.get("upload").getAsInt());
        int[] size = ImageStore.inspect(png);
        if (size == null) {
            throw new Refused("bad_image");
        }
        String id;
        try {
            id = ImageStore.save(player.getServer(), png);
        } catch (IOException e) {
            BlockSocial.LOGGER.error("Could not save a BlockWeb image", e);
            throw new Refused("server_error");
        }
        site.images.add(id);
        data.markDirty();
        JsonObject out = new JsonObject();
        out.addProperty("image", id);
        out.addProperty("width", size[0]);
        out.addProperty("height", size[1]);
        return out;
    }

    // ---- helpers ----

    /** Lower case, without a leading "www." or a trailing ".block" and anything after a slash. */
    static String normalize(String address) {
        String a = address.strip().toLowerCase(java.util.Locale.ROOT);
        int slash = a.indexOf('/');
        if (slash >= 0) {
            a = a.substring(0, slash);
        }
        if (a.startsWith("www.")) {
            a = a.substring(4);
        }
        if (a.endsWith(".block")) {
            a = a.substring(0, a.length() - 6);
        }
        return a;
    }

    private static WebData.Site requireSite(WebData data, JsonObject args) {
        WebData.Site site = data.sites.get(normalize(SocialServer.Fields.string(args, "address")));
        if (site == null) {
            throw new Refused("web_no_site");
        }
        return site;
    }

    private static WebData.Site requireEditable(UUID player, WebData data, JsonObject args) {
        WebData.Site site = requireSite(data, args);
        if (!site.ownedBy(player)) {
            throw new Refused("not_allowed");
        }
        return site;
    }

    private static JsonObject summary(SocialData social, WebData.Site site) {
        JsonObject out = new JsonObject();
        out.addProperty("address", site.address);
        out.addProperty("title", site.title);
        out.addProperty("owner", site.owner == null ? "" : site.owner.toString());
        out.addProperty("ownerName", site.owner == null ? "Unknown" : social.names.getOrDefault(site.owner, "?"));
        out.addProperty("color", site.color);
        out.addProperty("updated", site.updated);
        out.addProperty("views", site.views);
        out.addProperty("unlisted", site.unlisted);
        out.addProperty("pages", site.pages.size());
        return out;
    }

    /** Keeps line breaks; drops formatting codes and other control characters; caps length and lines. */
    static String cleanMarkup(String text) {
        StringBuilder out = new StringBuilder(Math.min(text.length(), MAX_MARKUP));
        int lines = 1;
        for (int i = 0; i < text.length() && out.length() < MAX_MARKUP; i++) {
            char c = text.charAt(i);
            if (c == '§') {
                i++;
            } else if (c == '\n') {
                if (++lines > MAX_LINES) {
                    break;
                }
                out.append(c);
            } else if (c == '\t') {
                out.append(' ');
            } else if (!Character.isISOControl(c) && Character.getType(c) != Character.FORMAT) {
                out.append(c);
            }
        }
        return out.toString();
    }
}
