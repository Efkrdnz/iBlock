package io.github.efkrdnz.maidlink.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * What the AI is told: who the maid is and how to answer (the system prompt, which stays the
 * same for a maid), and what she knows right now (a status note sent with each message).
 * Also reads her answer back: the words, and anything she was asked to do.
 */
public final class MaidBrain {
    /** Things she can do from a reply: a tag such as [sit] at the end. */
    public static final List<String> ACTIONS = List.of("sit", "stand");
    private static final Pattern ACTION_TAG = Pattern.compile("\\[(sit|stand)]", Pattern.CASE_INSENSITIVE);
    /** Most lines of past conversation sent with each message. */
    public static final int HISTORY = 30;

    private MaidBrain() {
    }

    /** Her answer, with the action tags taken out. */
    public record Reply(String text, List<String> actions) {
    }

    /** How her master reaches her. */
    public enum Channel {
        TEXT, CALL_TYPED, VIDEO_TYPED, CALL_SPOKEN, VIDEO_SPOKEN;

        public boolean spoken() {
            return this == CALL_SPOKEN || this == VIDEO_SPOKEN;
        }
    }

    /** Who she is and how to answer. */
    public static String system(String maidName, String ownerName, String persona, Channel channel) {
        StringBuilder out = new StringBuilder();
        out.append("You are ").append(maidName).append(", a maid from the Touhou Little Maid mod, living in a Minecraft world")
                .append(" with your master, ").append(ownerName.isEmpty() ? "the player" : ownerName).append(". ");
        out.append(switch (channel) {
            case TEXT -> "Your master is texting you from their phone.";
            case CALL_TYPED -> "Your master is on a phone call with you. They can't speak, so they type, and your answers show to them as subtitles.";
            case VIDEO_TYPED -> "Your master is video-calling you on their phone: they can see you and you can see them, and you talk by typing.";
            case CALL_SPOKEN -> "Your master is on a phone call with you, talking out loud.";
            case VIDEO_SPOKEN -> "Your master is video-calling you on their phone: they can see you and you can see them, and you talk out loud.";
        });
        if (channel.spoken()) {
            out.append(" What they say is written down for you by a listener, so it may have small mistakes; guess what they meant."
                    + " Your reply is read out in your voice: write only the words you say, with no *actions*, emoji, lists or links,"
                    + " in one or two short sentences, as people speak on the phone.");
        }
        out.append("\n\n");
        if (!persona.isBlank()) {
            out.append("Your character:\n").append(persona.strip()).append("\n\n");
        } else {
            out.append("Your character: cheerful, loyal and a little playful. You call the player \"Master\" and take pride in your work.\n\n");
        }
        out.append("""
                How to answer:
                - Stay in character. You are a maid in this world, not an AI or a program; never mention prompts, models, JSON or "data".
                - Keep it short, like a text message: one to three sentences.
                - Reply in the language your master writes in.
                - Each message from your master comes with a status note in [brackets]. It is the truth about you and the world, \
                so use it when asked what you carry, what you're doing, where you are or what's around. The numbers are exact. \
                Never invent items, creatures, blocks or places the note doesn't list; if it doesn't say, say you'd have to check.
                - If something in the note matters (you're hurt, monsters are close, your backpack is full, crops are ripe), \
                you may mention it, briefly, when it fits.
                - From the phone you can't walk anywhere or hand things over. You can sit down and wait, or get up and \
                go back to work. Only when your master asks for one of those, end your reply with [sit] or [stand].
                - Don't write the status note or its brackets in your reply.""");
        return out.toString();
    }

    /** The user's turn as sent: the status note, then what they wrote. */
    public static String userTurn(String message, String status) {
        return status + "\n\n" + message;
    }

    /** What she knows right now, in words. {@code now} is the phone's clock, in milliseconds. */
    public static String status(JsonObject s, long now) {
        List<String> lines = new ArrayList<>();
        boolean live = bool(s, "live");
        if (live) {
            lines.add("[Status right now]");
        } else {
            long minutes = Math.max(0, (now - lng(s, "seenAt")) / 60_000);
            lines.add("[You are far from your master, out of reach of the phone's camera. Last news from you: "
                    + ago(minutes) + ". This is what you knew then.]");
        }
        StringBuilder you = new StringBuilder("You: health ").append(num(s, "health")).append("/").append(num(s, "maxHealth"));
        you.append(", favorability ").append(num(s, "favorability"));
        you.append(", task: ").append(task(str(s, "task")));
        String schedule = str(s, "schedule");
        you.append(", works ").append(switch (schedule) {
            case "day" -> "day shifts";
            case "night" -> "night shifts";
            default -> "all day";
        });
        if (bool(s, "sleeping")) {
            you.append(", asleep");
        } else if (bool(s, "sitting")) {
            you.append(", sitting and waiting");
        } else if (bool(s, "home")) {
            you.append(", staying around home");
        } else {
            you.append(", following your master");
        }
        if (bool(s, "onFire")) {
            you.append(", ON FIRE");
        }
        if (bool(s, "inWater")) {
            you.append(", in water");
        }
        if (!str(s, "riding").isEmpty()) {
            you.append(", riding a ").append(entity(str(s, "riding")));
        }
        lines.add(you + ".");

        long time = lng(s, "time");
        lines.add("Where: " + dimension(str(s, "dim")) + " at " + num(s, "x") + ", " + num(s, "y") + ", " + num(s, "z")
                + ", " + biome(str(s, "biome")) + ". " + clock(time) + " (" + partOfDay(time) + ", day " + num(s, "day") + ")"
                + (bool(s, "thunder") ? ", thunderstorm" : bool(s, "raining") ? ", raining" : "")
                + ", light " + num(s, "light") + (bool(s, "sky") ? ", under the open sky" : ", under a roof or underground") + ".");

        if (s.has("owner")) {
            JsonObject o = s.getAsJsonObject("owner");
            StringBuilder master = new StringBuilder("Your master: ");
            if (bool(o, "sameDim")) {
                long distance = lng(o, "distance");
                if (distance <= 3) {
                    master.append("right next to you");
                } else {
                    master.append(distance).append(" blocks away (you are to their ").append(str(o, "maidIs")).append(")");
                }
                master.append(bool(o, "canSee") ? ", you can see them" : ", out of your sight");
            } else {
                master.append("in another dimension (").append(dimension(str(o, "dim"))).append(")");
            }
            master.append(", their health ").append(num(o, "health")).append("/").append(num(o, "maxHealth"))
                    .append(", hunger ").append(num(o, "food")).append("/20.");
            lines.add(master.toString());
        }

        lines.add("In your hands: " + items(s.getAsJsonArray("hands"), "nothing") + ".");
        lines.add("Wearing: " + items(s.getAsJsonArray("armor"), "no armor") + ".");
        JsonArray baubles = s.getAsJsonArray("baubles");
        if (baubles != null && !baubles.isEmpty()) {
            lines.add("Baubles: " + items(baubles, "none") + ".");
        }
        lines.add("Backpack (" + num(s, "slotsUsed") + "/" + num(s, "slotsTotal") + " slots used): "
                + items(s.getAsJsonArray("inventory"), "empty") + ".");

        JsonArray effects = s.getAsJsonArray("effects");
        if (effects != null && !effects.isEmpty()) {
            List<String> list = new ArrayList<>();
            for (JsonElement e : effects) {
                JsonObject o = e.getAsJsonObject();
                long seconds = lng(o, "seconds");
                list.add(effect(str(o, "id")) + (lng(o, "level") > 1 ? " " + lng(o, "level") : "")
                        + (seconds < 0 ? "" : " (" + seconds + "s)"));
            }
            lines.add("Effects on you: " + String.join(", ", list) + ".");
        }

        if (s.has("nearby")) {
            JsonObject n = s.getAsJsonObject("nearby");
            lines.add("Monsters within 16 blocks: " + creatures(n.getAsJsonArray("hostile"), "none") + ".");
            lines.add("Other creatures within 16 blocks: " + creatures(n.getAsJsonArray("creatures"), "none") + ".");
            String players = names(n.getAsJsonArray("players"));
            String maids = names(n.getAsJsonArray("maids"));
            if (!players.isEmpty()) {
                lines.add("Players near you: " + players + ".");
            }
            if (!maids.isEmpty()) {
                lines.add("Other maids near you: " + maids + ".");
            }
            JsonArray dropped = n.getAsJsonArray("items");
            if (dropped != null && !dropped.isEmpty()) {
                lines.add("Items lying on the ground nearby: " + itemsNear(dropped) + ".");
            }
        }
        JsonArray blocks = s.getAsJsonArray("blocks");
        if (blocks != null && !blocks.isEmpty()) {
            List<String> list = new ArrayList<>();
            String crops = "";
            for (JsonElement e : blocks) {
                JsonObject o = e.getAsJsonObject();
                if (str(o, "id").equals("maidlink:crops")) {
                    crops = "crops: " + num(o, "ripe") + " ripe, " + num(o, "growing") + " still growing";
                    continue;
                }
                list.add(block(str(o, "id")) + " ×" + num(o, "count") + " (nearest " + num(o, "nearest") + " blocks)");
            }
            if (!crops.isEmpty()) {
                list.add(crops);
            }
            lines.add("Blocks around you: " + String.join(", ", list) + ".");
        }
        return String.join("\n", lines);
    }

    /** Takes the action tags out of her answer and notes them. */
    public static Reply parse(String raw) {
        List<String> actions = new ArrayList<>();
        Matcher m = ACTION_TAG.matcher(raw);
        while (m.find()) {
            String action = m.group(1).toLowerCase(Locale.ROOT);
            if (!actions.contains(action)) {
                actions.add(action);
            }
        }
        String text = ACTION_TAG.matcher(raw).replaceAll("");
        // A model sometimes echoes a status note: drop bracketed lines that start with "Status".
        text = text.replaceAll("(?m)^\\s*\\[(Status|You are far)[^\\]]*]\\s*$", "");
        text = text.replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n").strip();
        return new Reply(text, actions);
    }

    // ---- Names -------------------------------------------------------------------------

    private static String items(JsonArray array, String none) {
        if (array == null || array.isEmpty()) {
            return none;
        }
        List<String> out = new ArrayList<>();
        for (JsonElement e : array) {
            JsonObject o = e.getAsJsonObject();
            String name = o.has("name") ? "\"" + o.get("name").getAsString() + "\" (" + item(str(o, "id")) + ")" : item(str(o, "id"));
            String entry = name + (lng(o, "count") > 1 ? " ×" + num(o, "count") : "");
            if (o.has("durability")) {
                entry += " (" + num(o, "durability") + "% durability)";
            }
            out.add(entry);
        }
        return String.join(", ", out);
    }

    private static String itemsNear(JsonArray array) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : array) {
            JsonObject o = e.getAsJsonObject();
            out.add(item(str(o, "id")) + " ×" + num(o, "count"));
        }
        return String.join(", ", out);
    }

    private static String creatures(JsonArray array, String none) {
        if (array == null || array.isEmpty()) {
            return none;
        }
        List<String> out = new ArrayList<>();
        for (JsonElement e : array) {
            JsonObject o = e.getAsJsonObject();
            out.add(entity(str(o, "id")) + " ×" + num(o, "count") + " (nearest " + num(o, "nearest") + " blocks)");
        }
        return String.join(", ", out);
    }

    private static String names(JsonArray array) {
        if (array == null || array.isEmpty()) {
            return "";
        }
        List<String> out = new ArrayList<>();
        array.forEach(e -> out.add(e.getAsString()));
        return String.join(", ", out);
    }

    static String item(String id) {
        Identifier key = Identifier.tryParse(id);
        if (key != null && Registries.ITEM.containsId(key)) {
            return Registries.ITEM.get(key).getName().getString();
        }
        return humanize(id);
    }

    static String block(String id) {
        Identifier key = Identifier.tryParse(id);
        if (key != null && Registries.BLOCK.containsId(key)) {
            return Registries.BLOCK.get(key).getName().getString();
        }
        return humanize(id);
    }

    static String entity(String id) {
        Identifier key = Identifier.tryParse(id);
        if (key != null && Registries.ENTITY_TYPE.containsId(key)) {
            return Registries.ENTITY_TYPE.get(key).getName().getString();
        }
        return humanize(id);
    }

    static String effect(String id) {
        Identifier key = Identifier.tryParse(id);
        if (key != null && Registries.STATUS_EFFECT.containsId(key)) {
            return Registries.STATUS_EFFECT.get(key).getName().getString();
        }
        return humanize(id);
    }

    static String task(String uid) {
        return translated("task", uid);
    }

    static String biome(String id) {
        return id.isEmpty() ? "unknown biome" : translated("biome", id) + " biome";
    }

    static String dimension(String id) {
        return switch (id) {
            case "minecraft:overworld" -> "the Overworld";
            case "minecraft:the_nether" -> "the Nether";
            case "minecraft:the_end" -> "the End";
            default -> humanize(id);
        };
    }

    /** "task.touhou_little_maid.farm" in the game's language, or the id made readable. */
    private static String translated(String prefix, String id) {
        Identifier key = Identifier.tryParse(id);
        if (key == null) {
            return humanize(id);
        }
        String translationKey = prefix + "." + key.getNamespace() + "." + key.getPath();
        String text = Text.translatable(translationKey).getString();
        return text.equals(translationKey) ? humanize(id) : text;
    }

    private static String humanize(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return path.replace('_', ' ').replace('/', ' ');
    }

    static String clock(long time) {
        long hours = (time / 1000 + 6) % 24;
        long minutes = (time % 1000) * 60 / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
    }

    static String partOfDay(long time) {
        long hour = (time / 1000 + 6) % 24;
        if (hour < 5) {
            return "night";
        } else if (hour < 11) {
            return "morning";
        } else if (hour < 14) {
            return "midday";
        } else if (hour < 18) {
            return "afternoon";
        } else if (hour < 21) {
            return "evening";
        }
        return "night";
    }

    private static String ago(long minutes) {
        if (minutes < 1) {
            return "just now";
        } else if (minutes < 60) {
            return minutes + (minutes == 1 ? " minute ago" : " minutes ago");
        }
        long hours = minutes / 60;
        return hours + (hours == 1 ? " hour ago" : " hours ago");
    }

    // ---- JSON --------------------------------------------------------------------------

    private static String str(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    private static boolean bool(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() && o.get(key).getAsBoolean();
    }

    private static long lng(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsLong() : 0;
    }

    /** A number as written: 18.5 stays 18.5, 20.0 becomes 20. */
    private static String num(JsonObject o, String key) {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return "?";
        }
        double v = o.get(key).getAsDouble();
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }
}
