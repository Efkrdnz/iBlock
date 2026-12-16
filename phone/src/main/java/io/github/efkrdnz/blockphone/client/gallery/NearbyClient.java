package io.github.efkrdnz.blockphone.client.gallery;

import io.github.efkrdnz.blockphone.BlockPhone;
import io.github.efkrdnz.blockphone.client.api.PhoneNotifications;
import io.github.efkrdnz.blockphone.client.handheld.HandheldPhone;
import io.github.efkrdnz.blockphone.client.photo.PhotoStorage;
import io.github.efkrdnz.blockphone.net.NearbyPhotos.Packet;
import io.github.efkrdnz.blockphone.net.PhotoTransfer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import static io.github.efkrdnz.blockphone.net.NearbyPhotos.*;

/** At most one local invitation. Data is sent only on ACCEPT and saved only on a local confirmation. */
public final class NearbyClient {
    private static NearbyClient active;
    private final String token;
    private final int size;
    private final Path source;
    private final String peer;
    private boolean accepted;
    private long limit;
    private byte[] data;
    private int offset;
    private boolean prompted;
    private boolean saving;
    private boolean committed;
    private Path staged;
    private final ShareSheet sender;

    private NearbyClient(String token, int size, String peer, Path source, ShareSheet sender) {
        this.token = token;
        this.size = size;
        this.peer = peer;
        this.source = source;
        this.sender = sender;
        this.limit = Util.getMeasuringTimeMs() + 32_000;
    }

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(Packet.ID, (p, ctx) -> receive(p));
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (active != null) active.tick(c);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            if (active != null && active.staged != null) discard(active.staged);
            active = null;
        });
    }

    static Text label(String suffix, Object... args) {
        return Text.translatable("share.blockphone." + suffix, args);
    }

    static boolean online() {
        return MinecraftClient.getInstance().getNetworkHandler() != null && ClientPlayNetworking.canSend(Packet.ID);
    }

    static void list(String query) {
        if (online()) ClientPlayNetworking.send(new Packet(LIST, query));
    }

    static void offer(ShareSheet sheet, Path file, String id, String name) {
        if (!online() || active != null) {
            sheet.result(label(active == null ? "unavailable" : "busy"));
            return;
        }
        try {
            long length = Files.size(file);
            if (length < 33 || length > PhotoTransfer.LIMIT) {
                sheet.result(label("size"));
                return;
            }
            String token = UUID.randomUUID().toString();
            active = new NearbyClient(token, (int) length, name, file, sheet);
            ClientPlayNetworking.send(new Packet(OFFER, token, id, (int) length, new byte[0]));
        } catch (IOException error) {
            sheet.result(label("failed"));
        }
    }

    static void cancel(ShareSheet sheet) {
        if (active != null && active.sender == sheet && !active.committed && online()) {
            // A cancellation racing a receiver's READY is settled in server order.
            ClientPlayNetworking.send(new Packet(CANCEL, active.token));
        }
    }

    static boolean pending(String token) {
        return active != null && active.token.equals(token) && active.source == null && !active.accepted;
    }

    static void decide(String token, boolean accept) {
        if (!pending(token) || !online()) return;
        if (!accept) {
            active.end(REJECT);
            return;
        }
        active.accepted = true;
        active.limit = Util.getMeasuringTimeMs() + 47_000;
        active.data = new byte[active.size];
        ClientPlayNetworking.send(new Packet(ACCEPT, token));
    }

    private static void receive(Packet p) {
        MinecraftClient c = MinecraftClient.getInstance();
        if (p.op() == LIST) {
            if (c.currentScreen instanceof ShareSheet sheet) sheet.players(p.token(), p.info());
            else if (HandheldPhone.view() != null && c.currentScreen == null) ShareSheet.deliverList(p.token(), p.info());
            return;
        }
        if (p.op() == OFFER) {
            if (active != null || p.value() < 33 || p.value() > PhotoTransfer.LIMIT || p.info().length() > 32
                    || !PhoneNotifications.enabled(BlockPhone.id("gallery"))) {
                ClientPlayNetworking.send(new Packet(REJECT, p.token()));
                return;
            }
            active = new NearbyClient(p.token(), p.value(), p.info(), null, null);
            PhoneNotifications.post(BlockPhone.id("gallery"), label("nearby"), label("incoming", p.info()));
            return;
        }
        NearbyClient share = active;
        if (share == null || !share.token.equals(p.token())) return;
        if (p.op() == ACCEPT && share.source != null && !share.accepted) {
            share.accepted = true;
            share.limit = Util.getMeasuringTimeMs() + 47_000;
            share.sender.progress(label("sending", share.peer));
            CompletableFuture.supplyAsync(share::read, Util.getIoWorkerExecutor()).whenCompleteAsync((bytes, error) -> {
                if (active != share) return;
                if (error != null) share.end(FAILED);
                else share.data = bytes;
            }, c);
        } else if (p.op() == DATA && share.source == null && share.accepted && !share.saving) {
            share.part(p);
        } else if (p.op() == COMMIT && !share.committed && share.accepted) {
            share.committed = true;
            if (share.sender != null) share.sender.finishing();
            else share.store(c);
        } else if (p.op() >= SAVED && p.op() <= BUSY || p.op() == REJECT) {
            share.finish(p.op());
        }
    }

    private byte[] read() {
        try (var input = Files.newInputStream(source)) {
            byte[] bytes = input.readNBytes(size + 1);
            if (bytes.length != size || !PhotoTransfer.validHeader(bytes)) throw new IOException("Invalid PNG");
            return bytes;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void tick(MinecraftClient c) {
        if (!online() || Util.getMeasuringTimeMs() >= limit) {
            end(TIMEOUT);
            return;
        }
        if (source == null && !prompted && (c.currentScreen == null || c.currentScreen instanceof GalleryScreen)
                && c.getOverlay() == null && c.isWindowFocused() && HandheldPhone.isHolding(c.player)) {
            prompted = true;
            c.setScreen(new ReceivePhotoScreen(c.currentScreen, token, peer, size));
        }
        if (source != null && accepted && data != null) {
            for (int i = 0; i < 4 && offset < size; i++) {
                int next = Math.min(offset + PhotoTransfer.CHUNK, size);
                ClientPlayNetworking.send(new Packet(DATA, token, "", offset, Arrays.copyOfRange(data, offset, next)));
                offset = next;
            }
        }
    }

    private void part(Packet p) {
        if (offset != p.value() || p.bytes().length != Math.min(PhotoTransfer.CHUNK, size - offset)
                || (offset == 0 && !PhotoTransfer.validHeader(p.bytes()))) {
            end(FAILED);
            return;
        }
        System.arraycopy(p.bytes(), 0, data, offset, p.bytes().length);
        offset += p.bytes().length;
        if (offset == size) {
            saving = true;
            Path dir = PhotoStorage.photosDir();
            CompletableFuture.supplyAsync(() -> decode(dir, data), Util.getIoWorkerExecutor())
                    .whenCompleteAsync((temp, error) -> {
                        if (active != this || !online() || error != null) {
                            if (temp != null) discard(temp);
                            if (active == this) end(FAILED);
                            return;
                        }
                        staged = temp;
                        ClientPlayNetworking.send(new Packet(READY, token));
                    }, MinecraftClient.getInstance());
        }
    }

    private void store(MinecraftClient client) {
        if (staged == null || !online()) {
            end(FAILED);
            return;
        }
        try {
            Files.move(staged, PhotoStorage.photosDir().resolve("Nearby-" + UUID.randomUUID() + ".png"));
            staged = null;
            ClientPlayNetworking.send(new Packet(SAVED, token));
            if (client.currentScreen instanceof GalleryScreen gallery) gallery.reload();
        } catch (IOException e) {
            end(FAILED);
        }
    }

    /** Decode and re-encode locally. No sender file name, metadata or location is retained. */
    static Path decode(Path dir, byte[] png) {
        if (png.length > PhotoTransfer.LIMIT || !PhotoTransfer.validHeader(png)) throw new IllegalArgumentException("PNG");
        Path temp = null;
        try (NativeImage photo = NativeImage.read(new ByteArrayInputStream(png))) {
            Files.createDirectories(dir);
            temp = Files.createTempFile(dir, "nearby-", ".part");
            photo.writeTo(temp);
            return temp;
        } catch (IOException | RuntimeException error) {
            if (temp != null) discard(temp);
            throw new IllegalArgumentException("Unreadable photo", error);
        }
    }

    private static void discard(Path temp) {
        try {
            Files.deleteIfExists(temp);
        } catch (IOException e) {
            BlockPhone.LOGGER.warn("Could not clean up incoming photo", e);
        }
    }

    private void end(int op) {
        if (online()) ClientPlayNetworking.send(new Packet(op, token));
        finish(op);
    }

    private void finish(int op) {
        if (staged != null) discard(staged);
        active = null;
        Text message = label(switch (op) {
            case SAVED -> source == null ? "saved" : "delivered";
            case CANCEL -> "cancelled";
            case REJECT -> "declined";
            case TIMEOUT -> "timeout";
            case UNAVAILABLE -> "unavailable";
            case BUSY -> "busy";
            default -> "failed";
        }, peer);
        if (sender != null) sender.result(message);
        PhoneNotifications.post(BlockPhone.id("gallery"), label("nearby"), message);
    }
}
