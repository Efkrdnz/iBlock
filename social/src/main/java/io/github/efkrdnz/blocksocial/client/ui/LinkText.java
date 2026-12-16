package io.github.efkrdnz.blocksocial.client.ui;

import io.github.efkrdnz.blockphone.client.api.PhoneAppearance;
import io.github.efkrdnz.blockphone.client.screen.ModernUi;

import io.github.efkrdnz.blockphone.client.browser.BrowserApp;
import io.github.efkrdnz.blockphone.client.maps.MapScreen;
import io.github.efkrdnz.blocksocial.client.web.WebMarkup;
import io.github.efkrdnz.blocksocial.client.web.WebPageScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Style;
import org.jetbrains.annotations.Nullable;

/**
 * Text that players typed, with its links underlined and tappable: coordinates such as
 * {@code 100 64 -200} or {@code x 100 z -200} open Maps centred there, a BlockWeb address such as
 * {@code shop.block} or {@code shop.block/prices} opens in BlockWeb, and a web address
 * ({@code https://...}, {@code www....}) opens in the phone's Browser.
 */
public final class LinkText {
    public static final int LINK = 0xFF8EC8FF;
    private static final Pattern URL = Pattern.compile(
            "(?i)(?<![\\w.@/-])((?:https?://|www\\.)[^\\s<>\"]+|[a-z0-9][a-z0-9-]*\\.block(?:/[a-z0-9-]*)?)(?![\\w.-]*\\w)");

    /** Coordinates with letters: {@code x 100 z -200}, {@code X: 100, Y: 64, Z: -200}. */
    private static final Pattern LABELLED = Pattern.compile(
            "(?i)(?<![\\w-])x\\s*[:=]?\\s*(-?\\d{1,8})[\\s,;]+(?:y\\s*[:=]?\\s*(-?\\d{1,4})[\\s,;]+)?z\\s*[:=]?\\s*(-?\\d{1,8})(?![\\w])");
    /** Three numbers, as Minecraft writes a block: {@code 100 64 -200} or {@code 100, 64, -200}. */
    private static final Pattern TRIPLE = Pattern.compile(
            "(?<![\\w.:/-])(?<!\\d[\\s,]{1,3})(-?\\d{1,8})(?:\\s*,\\s*|\\s+)(-?\\d{1,4})(?:\\s*,\\s*|\\s+)(-?\\d{1,8})(?![\\w:/]|\\.\\d|\\s*,?\\s*-?\\d)");
    /** How a coordinate link is stored: {@code coords:x,y,z}, y being "~" when not given. */
    private static final String COORDS = "coords:";

    private LinkText() {
    }

    /** A link in a text: characters {@code start} to {@code end}. */
    public record Link(int start, int end, String url) {
    }

    /** A wrapped line: characters {@code start} to {@code end} of the text. */
    public record Line(int start, int end) {
    }

    /** What a screen gives to make the links tappable: its hit areas, and which rows are visible. */
    public interface Area {
        void hit(int x, int y, int w, int h, Runnable action);

        boolean visible(int y, int h);
    }

    /** The links in {@code text}, with trailing punctuation left out. */
    public static List<Link> find(String text) {
        SharedLocation pin = SharedLocation.parse(text);
        if (pin != null) {
            return List.of(new Link(0, text.length(), COORDS + text));
        }
        List<Link> links = new ArrayList<>();
        Matcher m = URL.matcher(text);
        while (m.find()) {
            int start = m.start(1);
            int end = m.end(1);
            while (end > start && ".,!?;:)]}'\"".indexOf(text.charAt(end - 1)) >= 0) {
                end--;
            }
            String url = text.substring(start, end);
            if (isBlockWeb(url) && blockTarget(url) == null) {
                continue;
            }
            if (end > start) {
                links.add(new Link(start, end, url));
            }
        }
        // Coordinates: each becomes a link to that spot on the map.
        for (Pattern pattern : new Pattern[] {LABELLED, TRIPLE}) {
            Matcher c = pattern.matcher(text);
            while (c.find()) {
                if (overlaps(links, c.start(), c.end())) {
                    continue;
                }
                String y = c.group(2);
                if (y != null) {
                    int height = Integer.parseInt(y);
                    if (height < -64 || height > 320) {
                        continue;
                    }
                }
                links.add(new Link(c.start(), c.end(), COORDS + c.group(1) + "," + (y == null ? "~" : y) + "," + c.group(3)));
            }
        }
        links.sort(java.util.Comparator.comparingInt(Link::start));
        return links;
    }

    private static boolean overlaps(List<Link> links, int start, int end) {
        for (Link l : links) {
            if (start < l.end() && end > l.start()) {
                return true;
            }
        }
        return false;
    }

    public static boolean isCoords(String url) {
        return url.startsWith(COORDS);
    }

    public static boolean isBlockWeb(String url) {
        if (isCoords(url)) {
            return false;
        }
        String host = url.toLowerCase(java.util.Locale.ROOT);
        int slash = host.indexOf('/');
        return (slash >= 0 ? host.substring(0, slash) : host).endsWith(".block");
    }

    private static @Nullable WebMarkup.Target blockTarget(String url) {
        return WebMarkup.resolve("", url);
    }

    /** {@code text} wrapped to {@code width}. */
    public static List<Line> wrap(TextRenderer renderer, String text, int width) {
        List<Line> lines = new ArrayList<>();
        renderer.getTextHandler().wrapLines(text, width, Style.EMPTY, false, (style, start, end) -> lines.add(new Line(start, end)));
        if (lines.isEmpty()) {
            lines.add(new Line(0, 0));
        }
        return lines;
    }

    /** The widest line of {@code text} wrapped to {@code width}. */
    public static int width(TextRenderer renderer, String text, List<Line> lines) {
        int w = 0;
        for (Line line : lines) {
            w = Math.max(w, renderer.getWidth(text.substring(line.start(), line.end()).stripTrailing()));
        }
        return w;
    }

    /** Draws {@code text} wrapped to {@code width}, links underlined in blue; returns its height. */
    public static int draw(DrawContext ctx, TextRenderer renderer, String text, int x, int y, int width, int color,
            Area area, Screen screen) {
        return draw(ctx, renderer, text, x, y, wrap(renderer, text, width), color, area, screen);
    }

    static int draw(DrawContext ctx, TextRenderer renderer, String text, int x, int y, List<Line> lines, int color,
            Area area, Screen screen) {
        return draw(ctx, renderer, text, x, y, lines, find(text), color, area, screen);
    }

    static int draw(DrawContext ctx, TextRenderer renderer, String text, int x, int y, List<Line> lines,
                    List<Link> links, int color, Area area, Screen screen) {
        int linkColor = PhoneAppearance.modern() ? (color == SocialScreen.TEXT ? SocialScreen.TEXT : ModernUi.colors().blue()) : LINK;
        int ty = y;
        for (Line line : lines) {
            boolean shown = area.visible(ty, 9);
            int cx = x;
            int at = line.start();
            while (at < line.end()) {
                Link link = linkAt(links, at);
                int next;
                if (link != null) {
                    next = Math.min(line.end(), link.end());
                } else {
                    next = line.end();
                    for (Link l : links) {
                        if (l.start() > at && l.start() < next) {
                            next = l.start();
                        }
                    }
                }
                String piece = text.substring(at, next);
                int w = renderer.getWidth(piece);
                if (shown) {
                    ctx.drawText(renderer, piece, cx, ty, link != null ? linkColor : color, false);
                    if (link != null) {
                        int uw = renderer.getWidth(piece.stripTrailing());
                        ctx.fill(cx, ty + 8, cx + uw, ty + 9, linkColor);
                    }
                }
                if (link != null) {
                    String url = link.url();
                    area.hit(cx, ty - 1, w, 10, () -> open(screen, url));
                }
                cx += w;
                at = next;
            }
            ty += 9;
        }
        return ty - y;
    }

    private static @Nullable Link linkAt(List<Link> links, int at) {
        for (Link l : links) {
            if (at >= l.start() && at < l.end()) {
                return l;
            }
        }
        return null;
    }

    /** Opens a link: coordinates on the map, a BlockWeb page in BlockWeb, anything else in the Browser. */
    public static void open(Screen parent, String url) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (isCoords(url)) {
            String target = url.substring(COORDS.length());
            SharedLocation pin = SharedLocation.parse(target);
            if (pin != null) {
                if (client.world == null || !pin.dimension().equals(client.world.getRegistryKey().getValue())) {
                    client.inGameHud.setOverlayMessage(net.minecraft.text.Text.translatable(
                            "messages.blocksocial.location.other", pin.dimension().toString()), false);
                    return;
                }
                client.setScreen(MapScreen.showing(parent, pin.x(), pin.y(), pin.z()));
                return;
            }
            String[] xyz = target.split(",");
            try {
                int y = xyz[1].equals("~") ? Integer.MIN_VALUE : Integer.parseInt(xyz[1]);
                client.setScreen(MapScreen.showing(parent, Integer.parseInt(xyz[0]), y, Integer.parseInt(xyz[2])));
            } catch (NumberFormatException e) {
                // Too big for a block position: not a place.
            }
            return;
        }
        if (isBlockWeb(url)) {
            WebMarkup.Target target = blockTarget(url);
            if (target != null) {
                client.setScreen(new WebPageScreen(parent, target.address(), target.page()));
            }
            return;
        }
        String full = url.regionMatches(true, 0, "http", 0, 4) ? url : "https://" + url;
        client.setScreen(BrowserApp.open(parent, full));
    }
}
