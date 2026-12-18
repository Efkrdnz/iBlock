package io.github.efkrdnz.blockphone.chess;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One lobby per running server. All calls, including the monotonic millisecond clock, are server-side. */
public final class ChessLobby {
    public record View(String phase, String code, String white, String black, boolean asWhite,
                       String board, boolean turnWhite, long w, long b, int ply, List<String> moves,
                       String status, String offer, String last, boolean claim, List<String> intended) {}

    record Player(UUID id, String name) {}
    interface Transport {
        Player find(String name);
        void send(UUID id, View view);
        void invite(Player target, String host, String code);
    }

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Game> games = new HashMap<>();
    private final Map<UUID, Game> seats = new HashMap<>();
    private final Map<UUID, Long> invites = new HashMap<>();
    private final Transport net;

    ChessLobby(Transport net) { this.net = net; }

    // Used only on a private client lobby. No invitation, server packets or public game code.
    void startLocal(Player human, Player bot, boolean white, int minutes, int seconds, long now) {
        Game game = new Game("local", human, bot, white, minutes, seconds, now);
        game.guest = bot;
        games.put(game.code, game);
        seats.put(human.id, game);
        seats.put(bot.id, game);
        game.broadcast();
    }

    Position snapshot(Player player) {
        return seats.get(player.id).pos;
    }

    private void home(UUID id, String message) {
        net.send(id, new View("home", "", "", "", true, "", true, 0, 0, 0, List.of(), message, "", "", false, List.of()));
    }

    void request(Player player, String command, long now) {
        UUID id = player.id;
        String[] args = command.split(" ");
        Game game = seats.get(id);
        if (game != null) {
            game.advance(now);
            game.action(id, args, now);
            return;
        }
        if (args.length == 1 && command.equals("open")) {
            home(id, "");
        } else if ((args.length == 4 || args.length == 5) && args[0].equals("create")
                && args[1].matches("[1-9]|[1-5][0-9]|60") && args[2].matches("[0-9]|[1-5][0-9]|60")
                && args[3].matches("[WBR]")) {
            Player target = args.length == 5 ? net.find(args[4]) : null;
            if (args.length == 5 && (target == null || id.equals(target.id) || seats.containsKey(target.id))) {
                home(id, "Unavailable");
                return;
            }
            if (now < invites.getOrDefault(id, Long.MIN_VALUE)) {
                home(id, "Try again soon");
                return;
            }
            if (target != null) invites.put(id, now + 10000);
            boolean white = args[3].equals("R") ? random.nextBoolean() : args[3].equals("W");
            String code;
            do {
                StringBuilder out = new StringBuilder();
                String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
                for (int i = 0; i < 8; i++) out.append(chars.charAt(random.nextInt(chars.length())));
                code = out.toString();
            } while (games.containsKey(code));
            Game created = new Game(code, player, target, white, Integer.parseInt(args[1]),
                    Integer.parseInt(args[2]), now);
            games.put(code, created);
            seats.put(id, created);
            created.broadcast();
            if (target != null) net.invite(target, player.name, code);
        } else if (args.length == 2 && (args[0].equals("open") || args[0].equals("join"))) {
            Game match = games.get(args[1]);
            if (match == null || match.guest != null || !match.result.isEmpty() || now >= match.created + 300000
                    || match.target != null && !id.equals(match.target.id) || match.host.id.equals(id)) {
                home(id, "Invalid invite");
            } else if (args[0].equals("open")) {
                match.send(id, "preview");
            } else {
                match.guest = player;
                seats.put(id, match);
                match.updated = now;
                match.broadcast();
            }
        } else home(id, "Invalid request");
    }

    void connection(UUID id, boolean online, long now) {
        Game game = seats.get(id);
        if (game == null) return;
        game.advance(now);
        if (!game.result.isEmpty()) return;
        if (game.guest == null && !online) {
            game.finish("Cancelled", now);
            return;
        }
        if (online) game.away.remove(id);
        else game.away.put(id, now + 60000);
        game.broadcast();
    }

    void tick(long now) {
        invites.values().removeIf(expiry -> expiry <= now);
        games.values().removeIf(game -> {
            game.advance(now);
            if (game.result.isEmpty()) return false;
            if (game.updated + 120000 <= now) {
                seats.remove(game.host.id, game);
                if (game.guest != null) seats.remove(game.guest.id, game);
            }
            return !seats.containsValue(game);
        });
    }

    private final class Game {
        final Player host, target;
        final boolean hostWhite;
        final String code;
        final long increment, created;
        final Map<String, Integer> history = new HashMap<>();
        final Map<UUID, Long> away = new HashMap<>();
        Player guest;
        Position pos = Position.START;
        List<Position.Move> moves = pos.legal();
        String result = "", last = "";
        int ply;
        long w, b, updated, synced;
        UUID offer;
        boolean claim;
        List<String> intended = List.of();

        private boolean allowsClaim(Position.Move move) {
            Position next = pos.play(move);
            if (next.quiet == 0) return false;
            // A reversible move cannot create an en passant target.
            return next.quiet >= 100 || history.getOrDefault(next.key(List.of()), 0) >= 2;
        }

        Game(String code, Player host, Player target, boolean white, int minutes, int seconds, long now) {
            this.code = code;
            this.host = host;
            this.target = target;
            hostWhite = white;
            w = b = minutes * 60000L;
            increment = seconds * 1000L;
            created = updated = synced = now;
            history.put(pos.key(moves), 1);
        }

        boolean white(UUID id) { return id.equals(host.id) == hostWhite; }

        void send(UUID id, String phase) {
            String other = guest != null ? guest.name : target != null ? target.name : "Open";
            String status = result;
            if (status.isEmpty()) {
                if (guest == null) status = w / 60000 + " min + " + increment / 1000 + "s";
                else if (!away.isEmpty()) status = "Disconnected";
                else if (pos.check(pos.white)) status = "Check!";
                else status = white(id) == pos.white ? "Your move" : "Waiting";
            }
            net.send(id, new View(phase, code, hostWhite ? host.name : other, hostWhite ? other : host.name,
                    white(id), pos.board, pos.white, w, b, ply, moves.stream().map(Position.Move::code).toList(),
                    status, offer == null ? "" : offer.equals(id) ? "sent" : "accept", last, claim, intended));
        }

        void broadcast() {
            String phase = !result.isEmpty() ? "end" : guest == null ? "waiting" : "play";
            send(host.id, phase);
            if (guest != null) send(guest.id, phase);
            synced = updated;
        }

        void finish(String reason, long now) {
            result = reason;
            updated = now;
            broadcast();
        }

        void lose(boolean loserWhite, String reason, long now) {
            finish(!pos.canMate(!loserWhite) ? "Draw: material" :
                    (loserWhite ? "Black" : "White") + ": " + reason, now);
        }

        void advance(long now) {
            if (!result.isEmpty()) return;
            if (guest == null) {
                if (now >= created + 300000) finish("Expired", now);
                return;
            }
            long flag = updated + (pos.white ? w : b);
            for (var entry : away.entrySet()) {
                if (entry.getValue() <= now && entry.getValue() < flag) {
                    if (away.size() > 1) finish("Abandoned", now);
                    else lose(white(entry.getKey()), "left", now);
                    return;
                }
            }
            if (pos.white) w = Math.max(0, w - (now - updated));
            else b = Math.max(0, b - (now - updated));
            updated = now;
            if (now >= flag) lose(pos.white, "time", now);
            else if (now - synced >= 2000) broadcast();
        }

        void action(UUID id, String[] args, long now) {
            if (args.length < 2 || !code.equals(args[1])) {
                send(id, !result.isEmpty() ? "end" : guest == null ? "waiting" : "play");
                return;
            }
            if (!result.isEmpty()) {
                if (args[0].equals("done")) {
                    seats.remove(id);
                    home(id, "");
                } else send(id, "end");
                return;
            }
            if (guest == null) {
                if (args[0].equals("cancel")) {
                    finish("Cancelled", now);
                    seats.remove(id);
                    home(id, "");
                } else send(id, "waiting");
                return;
            }
            switch (args[0]) {
                case "resign" -> lose(white(id), "resign", now);
                case "draw" -> {
                    if (offer == null) {
                        offer = id;
                        broadcast();
                    } else if (!offer.equals(id)) finish("Draw agreed", now);
                }
                case "claim" -> {
                    if (pos.white == white(id) && (claim || args.length == 4
                            && args[2].equals(String.valueOf(ply)) && intended.contains(args[3])))
                        finish("Draw claimed", now);
                }
                case "move" -> {
                    if (args.length != 4 || pos.white != white(id) || !args[2].equals(String.valueOf(ply))) return;
                    for (Position.Move move : moves) {
                        if (move.code().equals(args[3])) {
                            if (offer != null && !offer.equals(id)) offer = null;
                            if (pos.white) w += increment;
                            else b += increment;
                            last = move.code();
                            ply++;
                            pos = pos.play(move);
                            moves = pos.legal();
                            if (pos.quiet == 0) history.clear();
                            int count = history.merge(pos.key(moves), 1, Integer::sum);
                            claim = count >= 3 || pos.quiet >= 100;
                            intended = moves.stream().filter(this::allowsClaim).map(Position.Move::code).toList();
                            if (moves.isEmpty()) finish(!pos.check(pos.white) ? "Stalemate" :
                                    pos.white ? "Black: mate" : "White: mate", now);
                            else if (pos.dead()) finish("Draw: dead position", now);
                            else if (pos.quiet >= 150) finish("Draw: 75 moves", now);
                            else if (count >= 5) finish("Draw: 5 repeats", now);
                            else broadcast();
                            return;
                        }
                    }
                }
                default -> send(id, "play");
            }
        }
    }
}
