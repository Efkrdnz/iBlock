package io.github.efkrdnz.blocksocial.client.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * BlockWeb's page markup: one block per line, so it is easy to type on a phone.
 * <pre>
 * # Big heading          ## Small heading
 * - a bullet             > a quote
 * ---                    (a line across)
 * [Label](page)          a button to another page, or to name.block/page
 * ![Caption](img:ID)     a picture uploaded with the editor's photo button
 * </pre>
 * Any other line is a paragraph; an empty line adds a little space.
 */
public final class WebMarkup {
    /** The site colours a player can pick, by index. */
    public static final int[] COLORS = {
            0xFF8A5A2B, 0xFF3A6FC4, 0xFF3F8F4F, 0xFFC04848, 0xFFD9A62E, 0xFF8A5AC0, 0xFF2A9A9A, 0xFF5A5A66,
    };
    public static final Pattern PAGE = Pattern.compile("[a-z0-9][a-z0-9-]{0,19}");
    private static final Pattern ADDRESS = Pattern.compile("[a-z0-9][a-z0-9-]{1,18}[a-z0-9]");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)]\\(([^)]*)\\)");
    private static final Pattern IMAGE = Pattern.compile("!\\[([^\\]]*)]\\(img:([A-Za-z0-9_-]+)\\)");

    public enum Kind { H1, H2, PARAGRAPH, BULLET, QUOTE, DIVIDER, SPACE, LINK, IMAGE }

    /** One line of a page. For links {@code target} is the raw target; for images it is the image id. */
    public record Block(Kind kind, String text, String target) {
    }

    /** Where a link goes. */
    public record Target(String address, String page) {
    }

    private WebMarkup() {
    }

    public static int color(int index) {
        return COLORS[Math.floorMod(index, COLORS.length)];
    }

    public static List<Block> parse(String markup) {
        List<Block> blocks = new ArrayList<>();
        for (String raw : markup.split("\n", -1)) {
            String line = raw.strip();
            if (line.isEmpty()) {
                // Several empty lines in a row still make one gap.
                if (!blocks.isEmpty() && blocks.get(blocks.size() - 1).kind() != Kind.SPACE) {
                    blocks.add(new Block(Kind.SPACE, "", ""));
                }
                continue;
            }
            Matcher image = IMAGE.matcher(line);
            Matcher link = LINK.matcher(line);
            if (image.matches()) {
                blocks.add(new Block(Kind.IMAGE, image.group(1).strip(), image.group(2)));
            } else if (link.matches()) {
                String label = link.group(1).strip();
                String target = link.group(2).strip();
                blocks.add(new Block(Kind.LINK, label.isEmpty() ? target : label, target));
            } else if (line.startsWith("## ")) {
                blocks.add(new Block(Kind.H2, line.substring(3).strip(), ""));
            } else if (line.startsWith("# ")) {
                blocks.add(new Block(Kind.H1, line.substring(2).strip(), ""));
            } else if (line.startsWith("- ") || line.startsWith("* ")) {
                blocks.add(new Block(Kind.BULLET, line.substring(2).strip(), ""));
            } else if (line.startsWith(">")) {
                blocks.add(new Block(Kind.QUOTE, line.substring(1).strip(), ""));
            } else if (line.chars().allMatch(c -> c == '-') && line.length() >= 3) {
                blocks.add(new Block(Kind.DIVIDER, "", ""));
            } else {
                blocks.add(new Block(Kind.PARAGRAPH, line, ""));
            }
        }
        return blocks;
    }

    /**
     * Resolves a link from a page of {@code site}: {@code page}, {@code /page}, {@code name.block}
     * or {@code name.block/page}. Returns null for anything else, which is drawn as a dead link.
     */
    public static @Nullable Target resolve(String site, String target) {
        String t = target.strip().toLowerCase(Locale.ROOT);
        if (t.startsWith("/")) {
            t = t.substring(1);
            return t.isEmpty() ? new Target(site, "home") : PAGE.matcher(t).matches() ? new Target(site, t) : null;
        }
        int slash = t.indexOf('/');
        String host = slash >= 0 ? t.substring(0, slash) : t;
        String page = slash >= 0 ? t.substring(slash + 1) : "";
        if (host.endsWith(".block")) {
            String address = host.substring(0, host.length() - 6);
            if (address.startsWith("www.")) {
                address = address.substring(4);
            }
            if (!ADDRESS.matcher(address).matches()) {
                return null;
            }
            if (page.isEmpty()) {
                return new Target(address, "home");
            }
            return PAGE.matcher(page).matches() ? new Target(address, page) : null;
        }
        return slash < 0 && PAGE.matcher(t).matches() ? new Target(site, t) : null;
    }

    /** What the address bar shows for a page. */
    public static String url(String address, String page) {
        return page.equals("home") ? address + ".block" : address + ".block/" + page;
    }
}
