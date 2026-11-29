package com.bankarchaeologist;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Recorded observations, rather than claims about ownership while the client was away. */
final class BankHistory
{
    static final long DAY = 86_400_000L;
    static final int MAX_SAMPLES = 400;
    int version = 1;
    long lastObserved;
    Map<Integer, Entry> items = new HashMap<>();

    static final class Sample
    {
        final long time;
        final long quantity;
        Sample(long time, long quantity) { this.time = time; this.quantity = quantity; }
    }

    static final class Entry
    {
        int id;
        long firstSeen;
        long bankSince;
        long lastChanged;
        long lastDeposited;
        long lastWithdrawn;
        long withdrawals;
        long deposits;
        long withdrawnUnits;
        long depositedUnits;
        long quantity;
        int birthday;
        List<Sample> samples = new ArrayList<>();

        Entry(int id, long now) { this.id = id; firstSeen = now; lastChanged = now; }

        long idleDays(long now) { return Math.max(0, now - lastChanged) / DAY; }
        long ageDays(long now) { return Math.max(0, now - firstSeen) / DAY; }
        long stayDays(long now) { return bankSince == 0 ? 0 : Math.max(0, now - bankSince) / DAY; }

        Entry copy()
        {
            Entry result = new Entry(id, firstSeen);
            result.bankSince = bankSince;
            result.lastChanged = lastChanged;
            result.lastDeposited = lastDeposited;
            result.lastWithdrawn = lastWithdrawn;
            result.withdrawals = withdrawals;
            result.deposits = deposits;
            result.withdrawnUnits = withdrawnUnits;
            result.depositedUnits = depositedUnits;
            result.quantity = quantity;
            result.birthday = birthday;
            result.samples = new ArrayList<>(samples);
            return result;
        }

        private void sample(long now)
        {
            // Keep recent transfers, then one closing observation per UTC day.
            samples.add(new Sample(now, quantity));
            int recentStart = samples.size() - 64;
            for (int i = recentStart - 1; i > 0; i--)
            {
                if (samples.get(i).time / DAY == samples.get(i - 1).time / DAY)
                {
                    samples.remove(i - 1);
                }
            }
            while (samples.size() > MAX_SAMPLES) { samples.remove(0); }
        }
    }

    BankHistory snapshot()
    {
        BankHistory result = new BankHistory();
        result.lastObserved = lastObserved;
        for (Entry entry : items.values()) { result.items.put(entry.id, entry.copy()); }
        return result;
    }

    boolean observe(Map<Integer, Long> bank, long now)
    {
        boolean changed = false;
        for (Map.Entry<Integer, Long> stack : bank.entrySet())
        {
            if (stack.getValue() <= 0) { continue; }
            if (!items.containsKey(stack.getKey()))
            {
                items.put(stack.getKey(), new Entry(stack.getKey(), now));
            }
            Entry entry = items.get(stack.getKey());
            if (entry.firstSeen == 0)
            {
                entry.firstSeen = now;
                if (entry.lastChanged == 0) { entry.lastChanged = now; }
                if (entry.bankSince == 0) { entry.bankSince = now; entry.birthday = 0; }
                changed = true;
            }
        }
        for (Entry entry : items.values())
        {
            long quantity = bank.getOrDefault(entry.id, 0L);
            if (quantity == entry.quantity) { continue; }
            if (entry.quantity == 0 && quantity > 0)
            {
                entry.bankSince = now;
                entry.birthday = 0;
            }
            if (quantity == 0) { entry.bankSince = 0; entry.birthday = 0; }
            entry.quantity = quantity;
            entry.lastChanged = Math.max(now, entry.lastChanged);
            entry.sample(Math.max(now, entry.samples.isEmpty() ? 0 : entry.samples.get(entry.samples.size() - 1).time));
            changed = true;
        }
        lastObserved = Math.max(now, lastObserved);
        return changed;
    }

    void transfer(int id, long quantity, boolean deposit, long now)
    {
        if (quantity <= 0 || !items.containsKey(id)) { return; }
        Entry entry = items.get(id);
        if (deposit)
        {
            entry.deposits++;
            entry.depositedUnits += quantity;
            entry.lastDeposited = Math.max(now, entry.lastDeposited);
        }
        else
        {
            entry.withdrawals++;
            entry.withdrawnUnits += quantity;
            entry.lastWithdrawn = Math.max(now, entry.lastWithdrawn);
        }
        entry.lastChanged = Math.max(now, entry.lastChanged);
    }

    List<Entry> birthdays(long now)
    {
        List<Entry> result = new ArrayList<>();
        for (Entry entry : items.values())
        {
            if (entry.quantity <= 0) { continue; }
            long days = entry.stayDays(now);
            int milestone = days >= 365 ? (int) (days / 365 * 365)
                : days >= 180 ? 180 : days >= 90 ? 90 : days >= 30 ? 30 : 0;
            if (milestone > entry.birthday)
            {
                entry.birthday = milestone;
                result.add(entry);
            }
        }
        return result;
    }
}
