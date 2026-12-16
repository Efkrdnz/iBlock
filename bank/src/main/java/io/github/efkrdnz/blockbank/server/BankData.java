package io.github.efkrdnz.blockbank.server;

import io.github.efkrdnz.blockbank.BlockBank;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

/**
 * Every bank account of a world: balances in emeralds and recent transactions. Saved in the
 * world folder as {@code data/blockbank.dat}. Change balances only through
 * {@link BankServer#change}, which also tells the player's phone.
 */
public final class BankData extends PersistentState {
    /** Transactions kept per account; older ones are dropped. */
    public static final int MAX_HISTORY = 100;

    private static final Type<BankData> TYPE = new Type<>(BankData::new, BankData::read,
            // Vanilla requires a data-fix type to load the file; this one has no fixes that touch our keys.
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    public final Map<UUID, Account> accounts = new HashMap<>();
    /** The last known name of every player who has joined. */
    public final Map<UUID, String> names = new HashMap<>();

    public static BankData get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, BlockBank.MOD_ID);
    }

    public long balance(UUID player) {
        Account account = accounts.get(player);
        return account == null ? 0 : account.balance;
    }

    public Account account(UUID player) {
        return accounts.computeIfAbsent(player, k -> new Account());
    }

    public static final class Account {
        public long balance;
        /** Oldest first. */
        public final List<Transaction> history = new ArrayList<>();

        void add(Transaction tx) {
            history.add(tx);
            if (history.size() > MAX_HISTORY) {
                history.subList(0, history.size() - MAX_HISTORY).clear();
            }
        }
    }

    /**
     * One line of a statement.
     *
     * @param kind  deposit, withdraw, sent, received, villager or admin
     * @param party who the money went to or came from (a player or villager name), may be empty
     */
    public record Transaction(long time, long amount, String kind, String party, String note, long balanceAfter) {
        NbtCompound write() {
            NbtCompound nbt = new NbtCompound();
            nbt.putLong("time", time);
            nbt.putLong("amount", amount);
            nbt.putString("kind", kind);
            nbt.putString("party", party);
            nbt.putString("note", note);
            nbt.putLong("after", balanceAfter);
            return nbt;
        }

        static Transaction read(NbtCompound nbt) {
            return new Transaction(nbt.getLong("time"), nbt.getLong("amount"), nbt.getString("kind"),
                    nbt.getString("party"), nbt.getString("note"), nbt.getLong("after"));
        }
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        NbtList list = new NbtList();
        accounts.forEach((id, account) -> {
            NbtCompound entry = new NbtCompound();
            entry.putUuid("id", id);
            entry.putLong("balance", account.balance);
            NbtList history = new NbtList();
            for (Transaction tx : account.history) {
                history.add(tx.write());
            }
            entry.put("history", history);
            list.add(entry);
        });
        nbt.put("accounts", list);
        NbtList nameList = new NbtList();
        names.forEach((id, name) -> {
            NbtCompound entry = new NbtCompound();
            entry.putUuid("id", id);
            entry.putString("name", name);
            nameList.add(entry);
        });
        nbt.put("names", nameList);
        return nbt;
    }

    private static BankData read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        BankData data = new BankData();
        for (NbtElement element : nbt.getList("accounts", NbtElement.COMPOUND_TYPE)) {
            NbtCompound entry = (NbtCompound) element;
            Account account = new Account();
            account.balance = Math.max(0, entry.getLong("balance"));
            for (NbtElement tx : entry.getList("history", NbtElement.COMPOUND_TYPE)) {
                account.history.add(Transaction.read((NbtCompound) tx));
            }
            data.accounts.put(entry.getUuid("id"), account);
        }
        for (NbtElement element : nbt.getList("names", NbtElement.COMPOUND_TYPE)) {
            NbtCompound entry = (NbtCompound) element;
            data.names.put(entry.getUuid("id"), entry.getString("name"));
        }
        return data;
    }
}
