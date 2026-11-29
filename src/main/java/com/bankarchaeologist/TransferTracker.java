package com.bankarchaeologist;

import java.awt.Point;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Iterator;

/** Matches both ends of a transfer, including container updates arriving on different frames. */
final class TransferTracker
{
    private static final long EXPIRY_NANOS = 1_200_000_000L;
    private State previous;
    private final Map<Integer, Deque<Change>> bankChanges = new HashMap<>();
    private final Map<Integer, Deque<Change>> carriedChanges = new HashMap<>();

    static final class Stack
    {
        final long quantity;
        final int spriteId;
        final Point point;

        Stack(long quantity, int spriteId, Point point)
        {
            this.quantity = quantity;
            this.spriteId = spriteId;
            this.point = new Point(point);
        }
    }

    static final class State
    {
        final Map<Integer, Stack> bank;
        final Map<Integer, Stack> inventory;
        final Map<Integer, Stack> equipment;

        State(Map<Integer, Stack> bank, Map<Integer, Stack> inventory, Map<Integer, Stack> equipment)
        {
            this.bank = bank;
            this.inventory = inventory;
            this.equipment = equipment;
        }
    }

    static final class Transfer
    {
        final int spriteId;
        final long quantity;
        final Point from;
        final Point to;
        final boolean worn;
        final boolean deposit;

        Transfer(int spriteId, long quantity, Point from, Point to, boolean worn, boolean deposit)
        {
            this.spriteId = spriteId;
            this.quantity = quantity;
            this.from = new Point(from);
            this.to = new Point(to);
            this.worn = worn;
            this.deposit = deposit;
        }
    }

    private static final class Change
    {
        long amount;
        final Stack visual;
        final boolean worn;
        final long time;

        Change(long amount, Stack visual, boolean worn, long time)
        {
            this.amount = amount;
            this.visual = visual;
            this.worn = worn;
            this.time = time;
        }
    }

    void reset()
    {
        previous = null;
        bankChanges.clear();
        carriedChanges.clear();
    }

    List<Transfer> update(State next, long now)
    {
        expire(bankChanges, now);
        expire(carriedChanges, now);
        if (previous == null)
        {
            previous = next;
            return Collections.emptyList();
        }

        Set<Integer> ids = new HashSet<>();
        for (Map<Integer, Stack> map : List.of(previous.bank, previous.inventory, previous.equipment,
            next.bank, next.inventory, next.equipment))
        {
            ids.addAll(map.keySet());
        }
        List<Transfer> transfers = new ArrayList<>();
        for (int id : ids)
        {
            long bankDelta = count(next.bank, id) - count(previous.bank, id);
            long equipmentDelta = count(next.equipment, id) - count(previous.equipment, id);
            long carriedDelta = count(next.inventory, id) - count(previous.inventory, id) + equipmentDelta;
            if (bankDelta != 0)
            {
                add(bankChanges, id, bankDelta, (bankDelta > 0 ? next.bank : previous.bank).get(id), false, now);
            }
            if (carriedDelta != 0)
            {
                boolean worn = carriedDelta < 0 && equipmentDelta < 0;
                State source = carriedDelta < 0 ? previous : next;
                Stack visual = (worn ? source.equipment : source.inventory).get(id);
                if (visual == null) { visual = source.equipment.get(id); }
                add(carriedChanges, id, carriedDelta, visual, worn, now);
            }

            match(id, transfers);
        }
        previous = next;
        return transfers;
    }

    private static long count(Map<Integer, Stack> map, int id)
    {
        Stack stack = map.get(id);
        return stack == null ? 0 : stack.quantity;
    }

    private void match(int id, List<Transfer> transfers)
    {
        Deque<Change> bankQueue = bankChanges.get(id);
        Deque<Change> carriedQueue = carriedChanges.get(id);
        if (bankQueue == null || carriedQueue == null) { return; }
        Iterator<Change> banks = bankQueue.iterator();
        while (banks.hasNext())
        {
            Change bank = banks.next();
            Iterator<Change> carriedItems = carriedQueue.iterator();
            while (bank.amount != 0 && carriedItems.hasNext())
            {
                Change carried = carriedItems.next();
                if (Long.signum(bank.amount) == Long.signum(carried.amount)) { continue; }
                long amount = Math.min(Math.abs(bank.amount), Math.abs(carried.amount));
                boolean deposit = bank.amount > 0;
                Stack origin = deposit ? carried.visual : bank.visual;
                Stack target = deposit ? bank.visual : carried.visual;
                // The inventory form preserves noted items on both deposit and withdrawal.
                transfers.add(new Transfer(carried.visual.spriteId, amount, origin.point, target.point,
                    deposit && carried.worn, deposit));
                bank.amount -= deposit ? amount : -amount;
                carried.amount += deposit ? amount : -amount;
                if (carried.amount == 0) { carriedItems.remove(); }
            }
            if (bank.amount == 0) { banks.remove(); }
        }
        if (bankQueue.isEmpty()) { bankChanges.remove(id); }
        if (carriedQueue.isEmpty()) { carriedChanges.remove(id); }
    }

    private static void expire(Map<Integer, Deque<Change>> changes, long now)
    {
        changes.values().removeIf(queue -> {
            queue.removeIf(change -> now - change.time >= EXPIRY_NANOS);
            return queue.isEmpty();
        });
    }

    private static void add(Map<Integer, Deque<Change>> map, int id, long delta, Stack visual, boolean worn, long now)
    {
        // Opposite changes may be a real round trip whose other container has not caught up yet.
        Deque<Change> queue = map.computeIfAbsent(id, key -> new ArrayDeque<>());
        if (queue.size() >= 128) { queue.removeFirst(); }
        queue.addLast(new Change(delta, visual, worn, now));
    }
}
