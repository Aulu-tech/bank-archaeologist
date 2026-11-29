package com.bankarchaeologist;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Detached values handed from the client thread to Swing. */
final class HistoryView
{
    final List<Item> items;
    final String status;
    final long observed;
    final long now;
    final int dustDays;
    final Integer previewItem;
    final boolean screenshotTools;

    HistoryView(List<Item> items, String status, long observed, long now, int dustDays)
    { this(items, status, observed, now, dustDays, null, false); }

    HistoryView(List<Item> items, String status, long observed, long now, int dustDays,
        Integer previewItem, boolean screenshotTools)
    {
        this.items = Collections.unmodifiableList(new ArrayList<>(items));
        this.status = status;
        this.observed = observed;
        this.now = now;
        this.dustDays = dustDays;
        this.previewItem = previewItem;
        this.screenshotTools = screenshotTools;
    }

    static final class Item
    {
        final int id;
        final String name;
        final long quantity, price, firstSeen, bankSince, lastChanged, lastDeposited, lastWithdrawn;
        final long withdrawals, deposits, withdrawnUnits, depositedUnits;
        final List<BankHistory.Sample> samples;

        Item(BankHistory.Entry entry, String name, long price)
        {
            id = entry.id;
            this.name = name;
            this.price = price;
            quantity = entry.quantity;
            firstSeen = entry.firstSeen;
            bankSince = entry.bankSince;
            lastChanged = entry.lastChanged;
            lastDeposited = entry.lastDeposited;
            lastWithdrawn = entry.lastWithdrawn;
            withdrawals = entry.withdrawals;
            deposits = entry.deposits;
            withdrawnUnits = entry.withdrawnUnits;
            depositedUnits = entry.depositedUnits;
            samples = new ArrayList<>();
            for (BankHistory.Sample sample : entry.samples)
            { samples.add(new BankHistory.Sample(sample.time, sample.quantity)); }
        }

        boolean dusty(long now, int days)
        { return quantity > 0 && Math.max(0, now - lastChanged) / BankHistory.DAY >= days; }
    }
}
