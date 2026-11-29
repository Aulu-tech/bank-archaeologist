package com.bankarchaeologist;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import net.runelite.client.util.Filepath;

/** Local, account-separated history. Failed reads never become an empty replacement file. */
final class HistoryStore
{
    @FunctionalInterface
    interface Directory
    {
        Filepath get() throws IOException;
    }

    private final Directory directory;
    private final Gson gson;

    // Resolve on the storage worker: RuneLite may migrate the legacy directory here.
    HistoryStore(Directory directory, Gson gson) { this.directory = directory; this.gson = gson; }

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
        String name = filename(key);
        Filepath file = directory.get().joinSegment(name);
        if (!file.exists()) { return new BankHistory(); }
        if (file.size() > 64 * 1024 * 1024) { throw new IOException("History file is too large"); }
        try (Reader reader = file.openBufferedReader())
        {
            JsonObject document = gson.fromJson(reader, JsonObject.class);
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
        String name = filename(key);
        Filepath root = directory.get();
        root.createDirectories();
        Filepath file = root.joinSegment(name);
        Filepath temporary = root.joinSegment(name + ".tmp");
        temporary.write(json);
        if (file.exists())
        {
            file.copyTo(root.joinSegment(name + ".bak"), StandardCopyOption.REPLACE_EXISTING);
        }
        try { temporary.moveTo(file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e)
        {
            temporary.moveTo(file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String filename(String key)
    {
        if (key == null || !key.matches("[a-f0-9]{64}")) { throw new IllegalArgumentException("Invalid history key"); }
        return key + ".json";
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
