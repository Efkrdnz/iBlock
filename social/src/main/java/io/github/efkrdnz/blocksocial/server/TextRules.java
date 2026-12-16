package io.github.efkrdnz.blocksocial.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Map;

/** Cleans what players type before it is stored or shown to anyone else. */
public final class TextRules {
    public static final int CAPTION = 200;
    public static final int COMMENT = 200;
    public static final int MESSAGE = 256;
    public static final int BIO = 120;
    private static final int DETAIL_KEYS = 24;
    private static final int DETAIL_KEY_LENGTH = 32;
    private static final int DETAIL_VALUE_LENGTH = 96;

    private TextRules() {
    }

    /** Removes formatting codes and control characters, squeezes spaces, and cuts to {@code max}. */
    public static String clean(String text, int max) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(Math.min(text.length(), max));
        boolean space = false;
        for (int i = 0; i < text.length() && out.length() < max; i++) {
            char c = text.charAt(i);
            if (c == '\u00A7') {
                i++; // a formatting code: drop the code letter too
                continue;
            }
            if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT) {
                continue;
            }
            if (Character.isWhitespace(c)) {
                space = out.length() > 0;
                continue;
            }
            if (space && out.length() < max - 1) {
                out.append(' ');
            }
            space = false;
            out.append(c);
        }
        return out.toString();
    }

    /** Keeps only short, flat key/value pairs from the photo details a poster chose to share. */
    public static JsonObject cleanDetails(JsonElement details) {
        JsonObject out = new JsonObject();
        if (details == null || !details.isJsonObject()) {
            return out;
        }
        for (Map.Entry<String, JsonElement> entry : details.getAsJsonObject().entrySet()) {
            if (out.size() >= DETAIL_KEYS) {
                break;
            }
            String key = entry.getKey();
            JsonElement value = entry.getValue();
            if (key.isEmpty() || key.length() > DETAIL_KEY_LENGTH || !key.matches("[A-Za-z0-9_]+")) {
                continue;
            }
            if (value.isJsonArray()) {
                // Lists such as the names of nearby players: short strings only.
                JsonArray list = new JsonArray();
                for (JsonElement item : value.getAsJsonArray()) {
                    if (list.size() < 16 && item.isJsonPrimitive()) {
                        list.add(clean(item.getAsString(), 32));
                    }
                }
                out.add(key, list);
                continue;
            }
            if (!value.isJsonPrimitive()) {
                continue;
            }
            JsonPrimitive primitive = value.getAsJsonPrimitive();
            if (primitive.isString()) {
                out.addProperty(key, clean(primitive.getAsString(), DETAIL_VALUE_LENGTH));
            } else if (primitive.isNumber()) {
                double number = primitive.getAsDouble();
                if (Double.isFinite(number)) {
                    out.add(key, primitive);
                }
            } else {
                out.add(key, primitive);
            }
        }
        return out;
    }
}
