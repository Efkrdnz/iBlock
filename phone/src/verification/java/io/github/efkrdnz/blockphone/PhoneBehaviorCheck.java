package io.github.efkrdnz.blockphone;

import io.github.efkrdnz.blockphone.client.api.PhoneTarget;
import io.github.efkrdnz.blockphone.client.api.PhoneVariants;
import io.github.efkrdnz.blockphone.net.PhotoTransfer;
import java.nio.ByteBuffer;
import java.util.UUID;
import net.minecraft.util.Identifier;

/** Deterministic tests for presentation routing and consent. Run with :phone:checkPhoneBehavior. */
public final class PhoneBehaviorCheck {
    private static int checks;

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
    }

    private static void invalid(Runnable r) {
        try {
            r.run();
            throw new AssertionError("Accepted invalid argument");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    public static void main(String[] args) {
        var gson = new com.google.gson.Gson();
        var fresh = new io.github.efkrdnz.blockphone.client.settings.PhoneSettings.Data();
        check(fresh.operatingSystem.equals("blockphone:sky"), "new profile starts in Sky OS");
        var old = gson.fromJson("{\"doNotDisturb\":true}",
                io.github.efkrdnz.blockphone.client.settings.PhoneSettings.Data.class);
        check(old.operatingSystem.equals("blockphone:sky") && old.doNotDisturb, "missing OS defaults to Sky");
        var legacy = gson.fromJson("{\"operatingSystem\":\"blockphone:iblock\"}",
                io.github.efkrdnz.blockphone.client.settings.PhoneSettings.Data.class);
        check(legacy.operatingSystem.equals("blockphone:iblock"), "saved Legacy choice is preserved");
        var sky = gson.fromJson(gson.toJson(fresh), io.github.efkrdnz.blockphone.client.settings.PhoneSettings.Data.class);
        check(sky.operatingSystem.equals("blockphone:sky"), "saved Sky choice is preserved");
        Identifier os = Identifier.of("test", "os"), model = Identifier.of("test", "model");
        Identifier other = Identifier.of("other", "os");
        var byOs = PhoneTarget.forOs(os);
        var byModel = PhoneTarget.forModel(model);
        var pair = PhoneTarget.both(os, model);
        var variants = new PhoneVariants<String>();
        check(variants.resolve(os, model, null) == null, "optional fallback");
        variants.add(byModel, "model").add(byOs, "os");
        check(variants.resolve(os, model, "default").equals("os"), "OS over model");
        check(variants.resolve(other, model, "default").equals("model"), "model");
        check(variants.resolve(other, other, "default").equals("default"), "original");
        variants.add(pair, "pair");
        check(variants.resolve(os, model, "default").equals("pair"), "combined");
        var reversed = new PhoneVariants<String>().add(pair, "pair").add(byOs, "os").add(byModel, "model");
        check(reversed.resolve(os, model, "default").equals("pair"), "registration order");
        invalid(() -> variants.add(pair, "duplicate"));
        invalid(() -> new PhoneTarget(null, null));

        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), intruder = UUID.randomUUID();
        invalid(() -> new PhotoTransfer(a, a, 40, 0));
        invalid(() -> new PhotoTransfer(a, b, 0, 0));
        invalid(() -> new PhotoTransfer(a, b, PhotoTransfer.LIMIT + 1, 0));
        check(PhotoTransfer.closeEnough(true, 256), "boundary");
        check(!PhotoTransfer.closeEnough(false, 1), "different world");
        check(!PhotoTransfer.closeEnough(true, 257), "far");
        PhotoTransfer transfer = new PhotoTransfer(a, b, PhotoTransfer.CHUNK + 12, 0);
        byte[] chunk = new byte[PhotoTransfer.CHUNK];
        ByteBuffer.wrap(chunk).putLong(0x89504E470D0A1A0AL).putInt(13).putInt(0x49484452).putInt(512).putInt(512);
        check(!transfer.append(a, 0, chunk, 10), "no data before consent");
        check(!transfer.accept(a, 10) && !transfer.accept(intruder, 10), "only recipient");
        check(transfer.accept(b, 11) && !transfer.accept(b, 12), "single acceptance");
        check(!transfer.append(intruder, 0, chunk, 13), "only sender");
        check(!transfer.append(a, 1, chunk, 13), "offset");
        check(!transfer.append(a, 0, new byte[chunk.length], 13), "bad header");
        check(transfer.append(a, 0, chunk, 14), "first chunk");
        check(!transfer.append(a, 0, chunk, 14), "replay");
        check(!transfer.commit(b, 15), "no commit during transfer");
        check(!transfer.canConfirm(b, 15), "premature result");
        check(!transfer.append(a, chunk.length, new byte[14], 15), "oversized final chunk");
        check(transfer.append(a, chunk.length, new byte[12], 16), "complete");
        check(transfer.canConfirm(b, 16) && !transfer.canConfirm(a, 16), "receipt");
        check(!transfer.committed() && !transfer.commit(a, 16), "sender cannot commit");
        check(transfer.commit(b, 17) && !transfer.commit(b, 18), "single commit after consent");
        check(!transfer.canConfirm(b, 45_011), "expired data");
        check(!new PhotoTransfer(a, b, 50, 0).accept(b, 30_000), "expired invitation");
        ByteBuffer.wrap(chunk).putInt(16, Integer.MAX_VALUE);
        check(!PhotoTransfer.validHeader(chunk), "dimensions");
        java.util.Locale original = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"));
            var color = io.github.efkrdnz.blockphone.client.wallpaper.Wallpaper.gradient(0xAA0914, 0xAA7532);
            var image = io.github.efkrdnz.blockphone.client.wallpaper.Wallpaper.image(other);
            var pale = io.github.efkrdnz.blockphone.client.wallpaper.Wallpaper.gradient(0xFFF8D1, 0x1A1D25);
            check(pale.foreground(0.04F) == 0xFF091329, "dark status icons on light wallpaper");
            check(pale.foreground(0.85F) == 0xFFFFFFFF, "light labels on dark portion");
            check(image.foreground(0.04F) == 0xFFFFFFFF, "white indicators over shaded pictures");
            check(io.github.efkrdnz.blockphone.client.wallpaper.Wallpaper.DEFAULT.foreground(0.04F) == 0xFFFFFFFF,
                    "white indicators over Sky wallpaper");
            for (var w : java.util.List.of(color, image)) {
                check(io.github.efkrdnz.blockphone.client.wallpaper.Wallpaper.parse(w.toString()).equals(w), "tr-TR");
                check(io.github.efkrdnz.blockphone.client.wallpaper.Wallpaper.parse(w.toString().replace('i', 'ı')).equals(w), "old locale");
            }
        } finally {
            java.util.Locale.setDefault(original);
        }
        System.out.println("Phone behavior checks passed: " + checks);
    }
}
