package io.github.efkrdnz.blockphone.net;

import io.github.efkrdnz.blockphone.BlockPhone;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.WritableBookContentComponent;
import net.minecraft.component.type.WrittenBookContentComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.RawFilteredPair;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Notes as written books: the phone splits a note into book pages (it knows the font) and
 * the server makes the book. In survival it costs one book from the inventory.
 */
public final class NotePayloads {
    private static final long COOLDOWN_MS = 1000;
    private static final Map<UUID, Long> LAST_EXPORT = new HashMap<>();

    private NotePayloads() {
    }

    /** Client to server: make a written book with this title and these pages. */
    public record ExportBook(String title, List<String> pages) implements CustomPayload {
        public static final Id<ExportBook> ID = new Id<>(BlockPhone.id("export_note"));
        public static final PacketCodec<RegistryByteBuf, ExportBook> CODEC = PacketCodec.tuple(
                PacketCodecs.string(64), ExportBook::title,
                PacketCodecs.string(WritableBookContentComponent.MAX_PAGE_LENGTH)
                        .collect(PacketCodecs.toList(WritableBookContentComponent.MAX_PAGE_COUNT)), ExportBook::pages,
                ExportBook::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(ExportBook.ID, ExportBook.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ExportBook.ID, (payload, context) -> export(context.player(), payload));
    }

    private static void export(ServerPlayerEntity player, ExportBook payload) {
        long now = System.currentTimeMillis();
        Long last = LAST_EXPORT.get(player.getUuid());
        if (last != null && now - last < COOLDOWN_MS) {
            return;
        }
        LAST_EXPORT.put(player.getUuid(), now);

        List<RawFilteredPair<Text>> pages = new ArrayList<>();
        for (String page : payload.pages()) {
            if (pages.size() >= WritableBookContentComponent.MAX_PAGE_COUNT) {
                break;
            }
            pages.add(RawFilteredPair.of(Text.literal(strip(page))));
        }
        if (pages.isEmpty()) {
            return;
        }
        String title = strip(payload.title()).strip();
        if (title.length() > WrittenBookContentComponent.MAX_TITLE_LENGTH) {
            title = title.substring(0, WrittenBookContentComponent.MAX_TITLE_LENGTH).strip();
        }
        if (title.isEmpty()) {
            title = "Note";
        }

        if (!player.isCreative()) {
            int slot = player.getInventory().getSlotWithStack(new ItemStack(Items.BOOK));
            if (slot < 0) {
                player.sendMessage(Text.translatable("notes.blockphone.book.need_book").formatted(Formatting.RED), true);
                return;
            }
            player.getInventory().getStack(slot).decrement(1);
        }
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponentTypes.WRITTEN_BOOK_CONTENT, new WrittenBookContentComponent(
                RawFilteredPair.of(title), player.getName().getString(), 0, pages, true));
        player.getInventory().offerOrDrop(book);
        player.getWorld().playSound(null, player.getBlockPos(), SoundEvents.ITEM_BOOK_PAGE_TURN, SoundCategory.PLAYERS, 1.0F, 1.0F);
        player.sendMessage(Text.translatable("notes.blockphone.book.done", title), true);
    }

    /** Removes formatting codes (the section sign and the character after it). */
    private static String strip(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '§') {
                i++;
            } else if (c >= ' ' || c == '\n') {
                out.append(c);
            }
        }
        return out.toString();
    }
}
