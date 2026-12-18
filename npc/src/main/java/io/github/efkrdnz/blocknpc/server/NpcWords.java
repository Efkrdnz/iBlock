package io.github.efkrdnz.blocknpc.server;

import io.github.efkrdnz.blocknpc.NpcEntity;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * What NPCs say by themselves: they look for words they know in what they are told, in English or
 * Turkish, and answer in English. No AI and nothing sent anywhere.
 */
public final class NpcWords {
    static final Random RANDOM = new Random();

    public enum Action {
        NONE, CALL, VIDEO, PHOTO, FOLLOW, COME, STAY, HANG_UP
    }

    public record Reply(String text, Action action) {
        /** For a comment, where nothing is done: a plain thank you instead of a promise. */
        String withoutAction() {
            return action == Action.NONE ? text : pick(List.of("Thank you!", "Thanks for the comment :)"));
        }
    }

    /** Words that start one of a message's words (ending in *) or are a whole word or phrase of it. */
    private static final String[] NOT = {"don t", "dont", "do not", "never", "sakin"};
    private static final String[] VIDEO = {"video call", "facetime", "goruntulu*", "videolu ara"};
    private static final String[] CALL = {"call me", "ring me", "phone me", "ara beni", "beni ara", "ara", "arar misin*", "arasana", "telefon et"};
    /** A photo is only a request with one of each: "nice photo!" must not post where you are. */
    private static final String[] PHOTO = {"photo*", "picture", "pic", "selfie*", "foto*", "resmimi", "resim", "beni"};
    private static final String[] TAKE = {"take", "snap", "cek", "ceksene", "ceker misin*", "cekelim", "cekip", "cekiver"};
    private static final String[] FOLLOW = {"follow me", "come with me", "takip et*", "pesimden*", "benimle gel", "pesime*"};
    private static final String[] STAY = {"stay", "wait here", "stop", "dur", "bekle*", "burada kal", "kal"};
    private static final String[] COME = {"come", "come here", "gel", "gelir misin", "gelsene", "yanima*", "buraya gel"};
    private static final String[] WHERE = {"where*", "nerde*", "nerede*", "konum*", "neredesin"};
    private static final String[] HOW = {"how are you", "how r u", "what s up", "whats up", "sup", "nasilsin*", "naber", "ne haber",
            "napiyo*", "ne yapiyo*", "nbr", "iyi misin"};
    private static final String[] WHO = {"who are you", "your name", "kimsin*", "adin ne", "ismin ne", "sen kim*"};
    private static final String[] THANKS = {"thanks", "thank you", "thx", "ty", "tesekkur*", "sag ol*", "sagol*", "eyvallah"};
    private static final String[] BYE = {"bye", "goodbye", "see you", "cya", "gorusuruz", "hosca kal", "hoscakal", "bay bay", "bb", "kapat*"};
    private static final String[] LOVE = {"love you", "i like you", "seviyorum*", "askim", "canim*"};
    private static final String[] JOKE = {"joke", "saka*", "fikra*", "guldur*"};
    private static final String[] HELLO = {"hi", "hello", "hey", "yo", "selam*", "merhaba*", "slm", "sa", "gunaydin", "iyi aksamlar"};

    private NpcWords() {
    }

    // ---- understanding ----

    /** Lower case, without accents or punctuation, one space round every word: "Beni ARA!" is " beni ara ". */
    static String plain(String text) {
        StringBuilder out = new StringBuilder(" ");
        for (char c : text.toLowerCase(Locale.ROOT).toCharArray()) {
            char p = switch (c) {
                case 'ı' -> 'i';
                case 'ş' -> 's';
                case 'ğ' -> 'g';
                case 'ç' -> 'c';
                case 'ö' -> 'o';
                case 'ü' -> 'u';
                default -> c;
            };
            if (c == '̇') {
                continue; // What lower-casing İ leaves behind.
            }
            if (Character.isLetterOrDigit(p)) {
                out.append(p);
            } else if (out.charAt(out.length() - 1) != ' ') {
                out.append(' ');
            }
        }
        return out.charAt(out.length() - 1) == ' ' ? out.toString() : out.append(' ').toString();
    }

    private static boolean has(String plain, String[] phrases) {
        for (String phrase : phrases) {
            String find = phrase.endsWith("*") ? " " + phrase.substring(0, phrase.length() - 1) : " " + phrase + " ";
            if (plain.contains(find)) {
                return true;
            }
        }
        return false;
    }

    private static String pick(List<String> from) {
        return from.get(RANDOM.nextInt(from.size()));
    }

    // ---- answering ----

    /** Only its owner may send it about; anyone may ask for a call or a photo of themselves. */
    static Reply reply(Npc npc, ServerPlayerEntity from, String text, boolean onCall) {
        String said = plain(text);
        boolean owner = npc.owner.equals(from.getUuid());
        if (text.isBlank()) {
            return new Reply(pick(List.of("Oh, nice!", "I like this one :)")), Action.NONE);
        }
        if (has(said, NOT)) {
            return new Reply(pick(List.of("Okay, I won't.")), Action.NONE);
        }
        if (has(said, PHOTO) && has(said, TAKE)) {
            return new Reply(pick(List.of("On my way, strike a pose! It goes on Blockgram with the location.", "Sure! Hold still, I'll post it on Blockgram.")), Action.PHOTO);
        }
        if (has(said, VIDEO) || has(said, CALL)) {
            if (onCall) {
                return new Reply(pick(List.of("We're already talking :)")), Action.NONE);
            }
            return new Reply(pick(List.of("Okay, calling you!", "Calling now, pick up.")),
                    has(said, VIDEO) ? Action.VIDEO : Action.CALL);
        }
        if (has(said, FOLLOW) || has(said, COME) || has(said, STAY)) {
            if (!owner) {
                return new Reply(pick(List.of("Sorry, I only go where my owner tells me.")), Action.NONE);
            }
            if (has(said, FOLLOW)) {
                return new Reply(pick(List.of("Right behind you!", "Okay, following you.")), Action.FOLLOW);
            }
            if (has(said, COME)) {
                return new Reply(pick(List.of("Coming!", "Be right there.")), Action.COME);
            }
            return new Reply(pick(List.of("Okay, I'll wait here.")), Action.STAY);
        }
        if (has(said, WHERE)) {
            return new Reply(where(npc, from), Action.NONE);
        }
        if (has(said, HOW)) {
            return new Reply(pick(List.of("I'm good, how are you?", "Just hanging around. You?", "Great! What about you?")), Action.NONE);
        }
        if (has(said, WHO)) {
            return new Reply("I'm " + npc.name() + ", did you forget me?", Action.NONE);
        }
        if (has(said, THANKS)) {
            return new Reply(pick(List.of("You're welcome!", "Any time :)")), Action.NONE);
        }
        if (has(said, BYE)) {
            return new Reply(pick(List.of("See you!", "Take care!")), onCall ? Action.HANG_UP : Action.NONE);
        }
        if (has(said, LOVE)) {
            return new Reply(pick(List.of("Love you too <3", "You're making me blush :)")), Action.NONE);
        }
        if (has(said, JOKE)) {
            return new Reply(pick(List.of("Why wasn't the creeper invited? He always blows up the party.", "Why are skeletons so calm? Nothing gets under their skin.")), Action.NONE);
        }
        if (has(said, HELLO)) {
            return new Reply(pick(List.of("Hi!", "Hey, what's up?", "Hello :)")), Action.NONE);
        }
        if (text.strip().endsWith("?")) {
            return new Reply(pick(List.of("Not sure, what do you think?", "Good question, let me think.", "I'd say yes!", "I don't think so.")), Action.NONE);
        }
        return new Reply(pick(List.of("Right :)", "Really? Tell me more.", "I see.", "Haha, nice.", "Call me if you want to talk.")), Action.NONE);
    }

    private static String where(Npc npc, ServerPlayerEntity from) {
        NpcEntity body = npc.body(from.getServer());
        if (body != null && body.getWorld() == from.getWorld() && body.distanceTo(from) < 10) {
            return "Right next to you, look!";
        }
        var pos = body != null ? body.getBlockPos() : npc.lastPos();
        String at = "X: " + pos.getX() + " Y: " + pos.getY() + " Z: " + pos.getZ();
        return "I'm at " + at;
    }

    static String hello(ServerPlayerEntity player) {
        String name = player.getGameProfile().getName();
        return pick(List.of("Hello! Hi " + name + ", how are you?", "Hey " + name + "! Good to hear from you."));
    }

    static String missed() {
        return pick(List.of("I called but you didn't pick up :(", "Call me back when you can."));
    }

    static String comment() {
        return pick(List.of("This is amazing!", "Wow, great shot!", "Where is this? I want to come too!", "Love this one :)",
                        "You should frame this!", "Looks awesome!"));
    }

    static String caption(ServerPlayerEntity player) {
        String name = player.getGameProfile().getName();
        return pick(List.of("Out here with " + name + "!", "Look who I found: " + name, "Shot of the day: " + name));
    }
}
