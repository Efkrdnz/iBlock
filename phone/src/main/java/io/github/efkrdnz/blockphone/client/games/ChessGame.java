package io.github.efkrdnz.blockphone.client.games;

import com.google.gson.Gson;
import io.github.efkrdnz.blockphone.chess.ChessBot;
import io.github.efkrdnz.blockphone.chess.OfflineChess;
import io.github.efkrdnz.blockphone.chess.ChessLobby.View;
import io.github.efkrdnz.blockphone.chess.ChessServer;
import io.github.efkrdnz.blockphone.client.screen.PhoneScreen;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

public final class ChessGame extends PhoneScreen {
    private static final Gson JSON = new Gson();
    private static WeakReference<ChessGame> active = new WeakReference<>(null);
    private static OfflineChess local;
    private static final ChessBot[] BOTS = ChessBot.values();
    private ChessBot opponent = ChessBot.PIP;
    private boolean bots;
    private static final int INK = 0xFF101D23, PAPER = 0xFFF6F1DB, MINT = 0xFF82EDBD, TILE = 0xFF27444B;
    private static final int[] MINUTES = {1,2,3,5,10,15,20,30,45,60};
    private static final int[] SECONDS = {0,1,2,3,5,10,15,30,60};
    // Nine-bit silhouettes, top to bottom.
    private static final int[][] PIECES = {
            {0,56,124,124,56,56,124,254,0,254},
            {238,254,254,124,56,56,124,254,0,254},
            {24,60,126,246,510,462,158,60,0,254},
            {16,56,108,230,254,124,56,254,0,254},
            {146,0,273,443,511,254,124,254,0,254},
            {16,56,16,238,511,254,124,254,0,254}
    };
    private record Hit(int x, int y, int width, int height, Runnable action) {}
    private final List<Hit> hits = new ArrayList<>();
    private String code, name = "", promotion = "", intended = "";
    private View view;
    private boolean editCode, resign;
    private int minutes = 3, seconds = 2, color, selected = -1;
    private long received;
    private float scale;
    private int left, top, mx, my;

    ChessGame(Screen parent) {
        super(Text.literal("Chess"), parent);
        code = "";
    }

    void preview(String code) {
        this.code = code;
    }

    static boolean playingOffline() {
        return local != null && local.view().phase().equals("play");
    }

    public static void register() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            if (local != null) local.close();
            local = null;
            active.clear();
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (local == null) return;
            local.tick(Util.getMeasuringTimeMs());
            ChessGame game = active.get();
            if (game != null && game.view != local.view()) game.receive(local.view());
        });
        ClientPlayNetworking.registerGlobalReceiver(ChessServer.State.ID, (payload, context) -> {
            ChessGame game = active.get();
            if (game != null && local == null) game.receive(JSON.fromJson(payload.json(), View.class));
        });
    }

    private void receive(View next) {
        if (view == null || next.ply() != view.ply() || !next.phase().equals(view.phase())) {
            selected = -1;
            intended = "";
            promotion = "";
            resign = false;
            hits.clear();
        }
        view = next;
        received = Util.getMeasuringTimeMs();
    }

    @Override
    protected void init() {
        super.init();
        active = new WeakReference<>(this);
        if (!code.isEmpty() && local != null && !playingOffline()) local = null;
        if (local != null) {
            opponent = local.bot;
            bots = true;
            receive(local.view());
        } else if (!ClientPlayNetworking.canSend(ChessServer.Request.ID)) {
            bots = true;
        } else {
            send(code.length() == 8 ? "open " + code : "open");
        }
    }

    private void send(String command) {
        if (local != null) {
            if (command.equals("done local")) {
                local.close();
                local = null;
                view = null;
                hits.clear();
                send("open");
            } else {
                local.play(command, Util.getMeasuringTimeMs());
                receive(local.view());
            }
            return;
        }
        if (ClientPlayNetworking.canSend(ChessServer.Request.ID))
            ClientPlayNetworking.send(new ChessServer.Request(command));
    }

    private void label(DrawContext ctx, int center, int y, int width, String value, int color) {
        String text = textRenderer.trimToWidth(value, width);
        ctx.drawText(textRenderer, text, center - textRenderer.getWidth(text) / 2, y, color, false);
    }

    private void button(DrawContext ctx, int x, int y, int w, String text, boolean bright, Runnable action) {
        hits.add(new Hit(x, y, w, 14, action));
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 14;
        ctx.fill(x, y, x + w, y + 14, hover ? PAPER : bright ? MINT : TILE);
        label(ctx, x + w / 2, y + 3, w - 2, text, hover || bright ? INK : PAPER);
    }

    @Override
    protected void renderContent(DrawContext ctx, int mouseX, int mouseY, float delta) {
        hits.clear();
        int height = frame.screenBottom() - frame.contentTop();
        scale = Math.min(frame.screenWidth() / 120f, height / 184f);
        left = frame.screenLeft() + (frame.screenWidth() - (int)(120 * scale)) / 2;
        top = frame.contentTop() + (height - (int)(184 * scale)) / 2;
        mx = (int)((mouseX - left) / scale);
        my = (int)((mouseY - top) / scale);
        ctx.fill(frame.screenLeft(), frame.contentTop(), frame.screenRight(), frame.screenBottom(), INK);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(left, top, 0);
        ctx.getMatrices().scale(scale, scale, 1);
        if (view == null || view.phase().equals("home")) setup(ctx);
        else switch (view.phase()) {
            case "waiting", "preview" -> invite(ctx);
            default -> board(ctx);
        }
        ctx.getMatrices().pop();
    }

    private void setup(DrawContext ctx) {
        button(ctx, 4, 1, 54, "Players", !bots, () -> {
            bots = false;
            if (view == null) send("open");
        });
        button(ctx, 62, 1, 54, "vs Bot", bots, () -> bots = true);
        label(ctx, 60, 19, 116, "Time  /  Increment", PAPER);
        button(ctx, 4, 31, 54, MINUTES[minutes] + " min", false, () -> minutes = (minutes + 1) % MINUTES.length);
        button(ctx, 62, 31, 54, "+" + SECONDS[seconds] + " sec", false, () -> seconds = (seconds + 1) % SECONDS.length);
        for (int i = 0; i < 3; i++) {
            int index = i;
            button(ctx, 4 + i * 38, 48, 36, List.of("Any","White","Black").get(i), color == i, () -> color = index);
        }
        if (bots) {
            botPicker(ctx);
            return;
        }
        if (view == null) {
            label(ctx, 60, 85, 116, ClientPlayNetworking.canSend(ChessServer.Request.ID)
                    ? "Connecting..." : "Players unavailable", PAPER);
            button(ctx, 14, 106, 92, "Play offline", true, () -> bots = true);
            return;
        }
        label(ctx, 60, 68, 116, "Invite by name", PAPER);
        button(ctx, 4, 80, 112, name.isEmpty() ? "Optional player" : name, !editCode, () -> editCode = false);
        button(ctx, 4, 97, 112, name.isEmpty() ? "Create code" : "Send invite", true, () ->
                send("create " + MINUTES[minutes] + " " + SECONDS[seconds] + " " + "RWB".charAt(color)
                        + (name.isEmpty() ? "" : " " + name)));
        label(ctx, 60, 118, 116, "Have a code?", PAPER);
        button(ctx, 4, 131, 112, code.isEmpty() ? "Enter code" : code, editCode, () -> editCode = true);
        button(ctx, 4, 148, 112, "View invite", false, () -> send("open " + code));
        label(ctx, 60, 169, 116, view.status(), 0xFFFFB888);
    }

    private void botPicker(DrawContext ctx) {
        for (ChessBot bot : BOTS) {
            int y = 65 + bot.ordinal() * 21;
            BotPortrait portrait = BotPortrait.of(bot);
            boolean hover = mx >= 4 && mx < 116 && my >= y && my < y + 19;
            hits.add(new Hit(4, y, 112, 19, () -> opponent = bot));
            ctx.fill(4, y, 116, y + 19, hover ? 0xFF3B595F : bot == opponent ? TILE : 0xFF192E37);
            if (bot == opponent) ctx.fill(4, y, 6, y + 19, portrait.color);
            portrait.draw(ctx, 9, y + 2, 1.25f);
            ctx.drawText(textRenderer, bot.name, 28, y + 6, portrait.color, false);
            label(ctx, 89, y + 6, 49, bot.difficulty, PAPER);
        }
        label(ctx, 60, 152, 116, opponent.motto, BotPortrait.of(opponent).color);
        button(ctx, 4, 166, 112, "Play " + opponent.name, true, () -> {
            local = new OfflineChess(opponent, "RWB".charAt(color), MINUTES[minutes], SECONDS[seconds],
                    Util.getMeasuringTimeMs());
            receive(local.view());
        });
    }

    private void invite(DrawContext ctx) {
        boolean waiting = view.phase().equals("waiting");
        label(ctx, 60, 13, 116, waiting ? "Waiting for player" : "Chess invitation", MINT);
        label(ctx, 60, 35, 116, "White", PAPER);
        label(ctx, 60, 47, 116, view.white(), MINT);
        label(ctx, 60, 62, 116, "Black", PAPER);
        label(ctx, 60, 74, 116, view.black(), MINT);
        label(ctx, 60, 91, 116, view.status(), PAPER);
        label(ctx, 60, 105, 116, view.code(), MINT);
        button(ctx, 4, 120, 112, waiting ? "Copy code" : "Join game", true, () -> {
            if (waiting) client.keyboard.setClipboard(view.code());
            else send("join " + view.code());
        });
        button(ctx, 4, 137, 112, waiting ? "Cancel" : "Back", false, () -> {
            code = "";
            send(waiting ? "cancel " + view.code() : "open");
        });
        label(ctx, 60, 162, 116, "Valid for 5 minutes", PAPER);
    }

    private void clock(DrawContext ctx, int y, boolean white) {
        boolean running = view.turnWhite() == white && view.phase().equals("play");
        long elapsed = running ? Util.getMeasuringTimeMs() - received : 0;
        long sec = Math.max(0, (white ? view.w() : view.b()) - elapsed + 999) / 1000;
        if (local != null && white != view.asWhite()) {
            BotPortrait portrait = BotPortrait.of(opponent);
            portrait.draw(ctx, 4, y - 2, 1);
            label(ctx, 45, y, 54, opponent.name, portrait.color);
        } else label(ctx, 39, y, 72, white ? view.white() : view.black(), PAPER);
        label(ctx, 96, y, 44, sec / 60 + ":" + (sec % 60 < 10 ? "0" : "") + sec % 60, running ? MINT : PAPER);
    }

    private void board(DrawContext ctx) {
        clock(ctx, 3, !view.asWhite());
        clock(ctx, 131, view.asWhite());
        String[] last = view.last().replaceAll("[QRBN]", "").split("-");
        for (int i = 0; i < 64; i++) {
            int square = view.asWhite() ? i ^ 56 : i ^ 7;
            int x = 4 + i % 8 * 14, y = 15 + i / 8 * 14;
            boolean moved = last.length == 2 && (last[0].equals("" + square) || last[1].equals("" + square));
            int bg = square == selected ? 0xFFFFBB54 : moved ? 0xFFC7D979 :
                    ((i + i / 8) & 1) == 0 ? 0xFFDEE7CE : 0xFF62978A;
            ctx.fill(x, y, x + 14, y + 14, bg);
            char piece = view.board().charAt(square);
            if (piece != '.') piece(ctx, x + 2, y + 2, piece);
            if (selected >= 0 && view.moves().contains(selected + "-" + square)
                    || selected >= 0 && view.moves().contains(selected + "-" + square + "Q"))
                ctx.fill(x + 5, y + 5, x + 9, y + 9, 0xFFEA6232);
            hits.add(new Hit(x, y, 14, 14, () -> select(square)));
        }
        String message = view.status();
        if (local != null && message.equals("Waiting")) message = opponent.thinking(view.ply());
        label(ctx, 60, 144, 116, message, MINT);
        if (view.phase().equals("end")) {
            button(ctx, 4, 161, 112, "Back to lobby", true, () -> {
                code = "";
                send("done " + view.code());
            });
        } else if (!promotion.isEmpty()) {
            for (int i = 0; i < 4; i++) {
                String p = "QRBN".substring(i, i + 1);
                button(ctx, 4 + i * 28, 161, 26, p, true, () -> move(promotion + p));
            }
        } else if (!intended.isEmpty()) {
            button(ctx, 4, 161, 54, "Claim", true, () ->
                    send("claim " + view.code() + " " + view.ply() + " " + intended));
            button(ctx, 62, 161, 54, "Move", false, () -> move(intended));
        } else if (resign) {
            button(ctx, 4, 161, 54, "Confirm", true, () -> send("resign " + view.code()));
            button(ctx, 62, 161, 54, "Back", false, () -> resign = false);
        } else {
            boolean claim = view.claim() && view.turnWhite() == view.asWhite();
            String text = claim ? "Claim" : switch (view.offer()) {
                case "sent" -> "Offered";
                case "accept" -> "Accept";
                default -> "Draw";
            };
            button(ctx, 4, 161, 54, text, claim || text.equals("Accept"),
                    () -> send((claim ? "claim " : "draw ") + view.code()));
            button(ctx, 62, 161, 54, "Resign", false, () -> resign = true);
        }
    }

    private void piece(DrawContext ctx, int x, int y, char piece) {
        int[] rows = PIECES["PRNBQK".indexOf(Character.toUpperCase(piece))];
        boolean white = Character.isUpperCase(piece);
        for (int edge = 1; edge >= 0; edge--) {
            for (int r = 0; r < rows.length; r++) {
                for (int c = 0; c < 9; c++) {
                    if ((rows[r] & 1 << c) == 0) continue;
                    int start = c;
                    while ((rows[r] & 1 << (c + 1)) != 0) c++;
                    ctx.fill(x + start - edge, y + r - edge, x + c + 1 + edge, y + r + 1 + edge,
                            white == (edge == 0) ? PAPER : INK);
                }
            }
        }
    }

    private void select(int square) {
        if (!view.phase().equals("play") || view.turnWhite() != view.asWhite()) return;
        resign = false;
        promotion = "";
        intended = "";
        String candidate = selected + "-" + square;
        if (view.intended().contains(candidate)) intended = candidate;
        else if (view.moves().contains(candidate)) move(candidate);
        else if (view.moves().contains(candidate + "Q")) promotion = candidate;
        else {
            char p = view.board().charAt(square);
            selected = square != selected && p != '.' && Character.isUpperCase(p) == view.asWhite() ? square : -1;
        }
    }

    private void move(String move) {
        intended = "";
        send("move " + view.code() + " " + view.ply() + " " + move);
        promotion = "";
        selected = -1;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        double u = (x - left) / scale, v = (y - top) / scale;
        if (button == 0) for (Hit hit : hits) {
            if (u >= hit.x && v >= hit.y && u < hit.x + hit.width && v < hit.y + hit.height) {
                hit.action.run();
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (bots || view == null || !view.phase().equals("home")) return false;
        if (Character.toString(c).matches("[A-Za-z0-9_]")) {
            if (editCode && code.length() < 8) code += Character.toUpperCase(c);
            if (!editCode && name.length() < 16) name += c;
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (!bots && view != null && view.phase().equals("home")) {
            if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (editCode && !code.isEmpty()) code = code.substring(0, code.length() - 1);
                if (!editCode && !name.isEmpty()) name = name.substring(0, name.length() - 1);
                return true;
            }
            if (isPaste(key)) {
                String text = client.keyboard.getClipboard().trim();
                if (editCode && text.matches("[a-zA-Z0-9]{8}")) code = text.toUpperCase(Locale.ROOT);
                if (!editCode && text.matches("[a-zA-Z0-9_]{1,16}")) name = text;
                return true;
            }
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
