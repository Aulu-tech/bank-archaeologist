package com.bankarchaeologist;

import com.google.gson.Gson;
import net.runelite.client.util.Filepath;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class HistoryStoreTest
{
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final Gson gson = new Gson();
    private static final String KEY = HistoryStore.key("example-profile");

    private BankHistory sample()
    {
        BankHistory history = new BankHistory();
        history.observe(Map.of(100, 20L), 1_700_000_000_000L);
        history.transfer(100, 5, true, 1_700_000_000_100L);
        history.birthdays(1_700_000_000_000L + 30 * BankHistory.DAY);
        return history;
    }

    @Test public void roundTripPreservesDatesQuantitiesCountersAndBirthdays() throws Exception
    {
        HistoryStore store = new HistoryStore(() -> Filepath.Unchecked.getRooted(folder.getRoot().toPath()), gson);
        BankHistory original = sample();
        store.save(KEY, gson.toJson(original));
        assertEquals(gson.toJson(original), gson.toJson(store.load(KEY)));
    }

    @Test public void accountsAreSeparateAndFilenamesContainNoAccountName() throws Exception
    {
        HistoryStore store = new HistoryStore(() -> Filepath.Unchecked.getRooted(folder.getRoot().toPath()), gson);
        store.save(KEY, gson.toJson(sample()));
        assertTrue(store.load(HistoryStore.key("different-profile")).items.isEmpty());
        assertTrue(KEY.matches("[a-f0-9]{64}"));
        assertEquals(KEY, HistoryStore.key("example-profile"));
        assertFalse(KEY.contains("example"));
    }

    @Test public void savesRetainPreviousRevisionAsBackup() throws Exception
    {
        Path root = folder.getRoot().toPath();
        HistoryStore store = new HistoryStore(() -> Filepath.Unchecked.getRooted(root), gson);
        String original = gson.toJson(sample());
        store.save(KEY, original);
        store.save(KEY, gson.toJson(new BankHistory()));
        assertEquals(original, Files.readString(root.resolve(KEY + ".json.bak")));
        assertTrue(store.load(KEY).items.isEmpty());
        assertFalse(Files.exists(root.resolve(KEY + ".json.tmp")));
    }

    @Test public void corruptedHistoryIsNotSilentlyReplaced() throws Exception
    {
        Path file = folder.getRoot().toPath().resolve(KEY + ".json");
        Files.writeString(file, "{broken");
        try { new HistoryStore(() -> Filepath.Unchecked.getRooted(folder.getRoot().toPath()), gson).load(KEY); fail("Must reject corruption"); }
        catch (IOException expected) { assertEquals("{broken", Files.readString(file)); }
    }

    @Test public void futureVersionsAndInvalidItemsAreRejected() throws Exception
    {
        Path file = folder.getRoot().toPath().resolve(KEY + ".json");
        HistoryStore store = new HistoryStore(() -> Filepath.Unchecked.getRooted(folder.getRoot().toPath()), gson);
        for (String json : new String[]{"null", "{}", "{\"version\":2,\"items\":{}}",
            "{\"version\":1,\"items\":{\"100\":null}}",
            "{\"version\":1,\"items\":{\"100\":{\"id\":100,\"quantity\":-1}}}"})
        {
            Files.writeString(file, json);
            try { store.load(KEY); fail("Must reject invalid history: " + json); }
            catch (IOException expected) { assertEquals(json, Files.readString(file)); }
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void storageRejectsPathTraversal() throws Exception
    { new HistoryStore(() -> Filepath.Unchecked.getRooted(folder.getRoot().toPath()), gson).load("../another-file"); }

    @Test public void directoryResolutionIsDeferredUntilStorageWork() throws Exception
    {
        AtomicInteger calls = new AtomicInteger();
        HistoryStore store = new HistoryStore(() -> {
            calls.incrementAndGet();
            return Filepath.Unchecked.getRooted(folder.getRoot().toPath());
        }, gson);
        assertEquals(0, calls.get());
        assertTrue(store.load(KEY).items.isEmpty());
        assertEquals(1, calls.get());
    }

    @Test public void directoryFailureDoesNotBecomeEmptyHistory() throws Exception
    {
        IOException failure = new IOException("Migration failed");
        HistoryStore store = new HistoryStore(() -> { throw failure; }, gson);
        try { store.load(KEY); fail("Must report directory failure"); }
        catch (IOException expected) { assertSame(failure, expected); }
        try { store.save(KEY, gson.toJson(sample())); fail("Must report directory failure"); }
        catch (IOException expected) { assertSame(failure, expected); }
    }

    @Test public void atomicMoveFallbackUsesFilepath() throws Exception
    {
        Filepath root = mock(Filepath.class);
        Filepath file = mock(Filepath.class);
        Filepath temporary = mock(Filepath.class);
        when(root.joinSegment(KEY + ".json")).thenReturn(file);
        when(root.joinSegment(KEY + ".json.tmp")).thenReturn(temporary);
        doThrow(new AtomicMoveNotSupportedException("temporary", "history", "unsupported"))
            .when(temporary).moveTo(file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        String json = gson.toJson(sample());
        new HistoryStore(() -> root, gson).save(KEY, json);
        verify(temporary).write(json);
        verify(temporary).moveTo(file, StandardCopyOption.REPLACE_EXISTING);
    }

    @Test public void failedBackupDoesNotReplaceCurrentHistory() throws Exception
    {
        Filepath root = mock(Filepath.class);
        Filepath file = mock(Filepath.class);
        Filepath temporary = mock(Filepath.class);
        Filepath backup = mock(Filepath.class);
        when(root.joinSegment(KEY + ".json")).thenReturn(file);
        when(root.joinSegment(KEY + ".json.tmp")).thenReturn(temporary);
        when(root.joinSegment(KEY + ".json.bak")).thenReturn(backup);
        when(file.exists()).thenReturn(true);
        doThrow(new IOException("Backup failed")).when(file).copyTo(backup, StandardCopyOption.REPLACE_EXISTING);
        String json = gson.toJson(sample());
        try { new HistoryStore(() -> root, gson).save(KEY, json); fail("Must report backup failure"); }
        catch (IOException expected) { assertEquals("Backup failed", expected.getMessage()); }
        verify(temporary).write(json);
        verifyNoMoreInteractions(temporary);
    }
}
