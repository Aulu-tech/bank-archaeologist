package com.bankarchaeologist;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;

/** Local, account-separated history. Failed reads never become an empty replacement file. */
final class HistoryStore
{
    private final Path directory;
    private final Gson gson;

    HistoryStore(Path directory, Gson gson) { this.directory = directory; this.gson = gson; }

    static String key(String profile)
    {
        try
        {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(profile.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) { hex.append(String.format("%02x", b & 255)); }
            return hex.toString();
        }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    BankHistory load(String key) throws IOException
    {
        Path file = file(key);
        if (!Files.exists(file)) { return new BankHistory(); }
        if (Files.size(file) > 64 * 1024 * 1024) { throw new IOException("History file is too large"); }
        try
        {
            JsonObject document = gson.fromJson(Files.readString(file), JsonObject.class);
            if (document == null || !document.has("version") || !document.has("items"))
            { throw new IllegalArgumentException("Incomplete history"); }
            BankHistory history = gson.fromJson(document, BankHistory.class);
            validate(history);
            return history;
        }
        catch (RuntimeException e) { throw new IOException("History could not be read", e); }
    }

    void save(String key, String json) throws IOException
    {
        Path file = file(key);
        Files.createDirectories(directory);
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, json, StandardCharsets.UTF_8);
        if (Files.exists(file))
        {
            Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
        }
        try { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e)
        {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private Path file(String key)
    {
        if (key == null || !key.matches("[a-f0-9]{64}")) { throw new IllegalArgumentException("Invalid history key"); }
        return directory.resolve(key + ".json");
    }

    private static void validate(BankHistory history)
    {
        if (history == null || history.version != 1 || history.items == null || history.items.size() > 10000
            || history.lastObserved < 0) { throw new IllegalArgumentException("Invalid history"); }
        for (Map.Entry<Integer, BankHistory.Entry> record : history.items.entrySet())
        {
            BankHistory.Entry entry = record.getValue();
            if (entry == null || record.getKey() == null || entry.id != record.getKey() || entry.id < 0
                || entry.quantity < 0 || entry.quantity > Integer.MAX_VALUE || entry.firstSeen < 0
                || entry.bankSince < 0 || entry.lastChanged < 0 || entry.lastDeposited < 0 || entry.lastWithdrawn < 0
                || entry.withdrawals < 0 || entry.deposits < 0 || entry.withdrawnUnits < 0 || entry.depositedUnits < 0
                || entry.samples == null || entry.samples.size() > BankHistory.MAX_SAMPLES)
            { throw new IllegalArgumentException("Invalid item history"); }
            long last = 0;
            for (BankHistory.Sample sample : entry.samples)
            {
                if (sample == null || sample.time < last || sample.quantity < 0 || sample.quantity > Integer.MAX_VALUE)
                { throw new IllegalArgumentException("Invalid quantity history"); }
                last = sample.time;
            }
        }
    }
}
