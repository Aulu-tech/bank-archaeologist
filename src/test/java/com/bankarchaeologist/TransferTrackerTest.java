package com.bankarchaeologist;

import java.awt.Point;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class TransferTrackerTest
{
    private final TransferTracker tracker = new TransferTracker();
    private final Point bankPoint = new Point(100, 150);
    private final Point inventoryPoint = new Point(600, 300);
    private final Point equipmentPoint = new Point(600, 220);

    private TransferTracker.State state(long bank, long inventory, long equipment)
    {
        return new TransferTracker.State(stack(bank, 100, bankPoint), stack(inventory, 100, inventoryPoint),
            stack(equipment, 100, equipmentPoint));
    }

    private Map<Integer, TransferTracker.Stack> stack(long count, int sprite, Point point)
    {
        return count == 0 ? Map.of() : Map.of(100, new TransferTracker.Stack(count, sprite, point));
    }

    @Test public void openingBankDoesNotAnimateExistingContents()
    {
        assertTrue(tracker.update(state(50, 28, 1), 0).isEmpty());
        assertTrue(tracker.update(state(50, 28, 1), 1).isEmpty());
    }

    @Test public void depositHasInventoryOriginAndExactQuantity()
    {
        tracker.update(state(50, 28, 0), 0);
        List<TransferTracker.Transfer> result = tracker.update(state(78, 0, 0), 1);
        assertEquals(1, result.size());
        assertEquals(28, result.get(0).quantity);
        assertEquals(inventoryPoint, result.get(0).from);
        assertEquals(bankPoint, result.get(0).to);
        assertFalse(result.get(0).worn);
        assertTrue(tracker.update(state(78, 0, 0), 2).isEmpty());
    }

    @Test public void withdrawalHasBankOrigin()
    {
        tracker.update(state(50, 0, 0), 0);
        TransferTracker.Transfer transfer = tracker.update(state(40, 10, 0), 1).get(0);
        assertEquals(10, transfer.quantity);
        assertEquals(bankPoint, transfer.from);
        assertEquals(inventoryPoint, transfer.to);
    }

    @Test public void acceptsInventoryUpdateBeforeBankUpdate()
    {
        tracker.update(state(0, 5, 0), 0);
        assertTrue(tracker.update(state(0, 0, 0), 1).isEmpty());
        assertEquals(5, tracker.update(state(5, 0, 0), 50_000_000).get(0).quantity);
    }

    @Test public void acceptsBankUpdateBeforeInventoryUpdate()
    {
        tracker.update(state(0, 5, 0), 0);
        assertTrue(tracker.update(state(5, 5, 0), 1).isEmpty());
        assertEquals(5, tracker.update(state(5, 0, 0), 50_000_000).get(0).quantity);
    }

    @Test public void unrelatedOneSidedChangesExpire()
    {
        tracker.update(state(0, 5, 0), 0);
        tracker.update(state(0, 0, 0), 1);
        assertTrue(tracker.update(state(5, 0, 0), 1_300_000_000).isEmpty());
    }

    @Test public void equippingAndUnequippingDoNotCountAsBankTransfers()
    {
        tracker.update(state(20, 1, 0), 0);
        assertTrue(tracker.update(state(20, 0, 1), 1).isEmpty());
        assertTrue(tracker.update(state(20, 1, 0), 2).isEmpty());
    }

    @Test public void depositingWornItemsUsesLiftAndEquipmentOrigin()
    {
        tracker.update(state(0, 0, 1), 0);
        TransferTracker.Transfer transfer = tracker.update(state(1, 0, 0), 1).get(0);
        assertTrue(transfer.worn);
        assertEquals(equipmentPoint, transfer.from);
    }

    @Test public void notedWithdrawalPreservesNotedSprite()
    {
        tracker.update(state(50, 0, 0), 0);
        TransferTracker.State noted = new TransferTracker.State(stack(40, 100, bankPoint),
            stack(10, 101, inventoryPoint), Map.of());
        assertEquals(101, tracker.update(noted, 1).get(0).spriteId);
    }

    @Test public void partialUpdatesConsumeOnlyMatchedAmount()
    {
        tracker.update(state(0, 28, 0), 0);
        assertEquals(10, tracker.update(state(10, 0, 0), 1).get(0).quantity);
        assertEquals(18, tracker.update(state(28, 0, 0), 2).get(0).quantity);
        assertTrue(tracker.update(state(28, 0, 0), 3).isEmpty());
    }

    @Test public void reopeningClearsUnmatchedTransfers()
    {
        tracker.update(state(0, 5, 0), 0);
        tracker.update(state(0, 0, 0), 1);
        tracker.reset();
        assertTrue(tracker.update(state(5, 0, 0), 2).isEmpty());
        assertTrue(tracker.update(state(5, 0, 0), 3).isEmpty());
    }

    @Test public void quantitiesBeyondIntegerRangeDoNotOverflow()
    {
        long amount = 2L * Integer.MAX_VALUE;
        tracker.update(state(0, amount, 0), 0);
        assertEquals(amount, tracker.update(state(amount, 0, 0), 1).get(0).quantity);
    }

    @Test public void oppositeActionsCanFollowImmediately()
    {
        tracker.update(state(10, 5, 0), 0);
        assertEquals(inventoryPoint, tracker.update(state(15, 0, 0), 1).get(0).from);
        assertEquals(bankPoint, tracker.update(state(10, 5, 0), 2).get(0).from);
    }

    @Test public void rapidRoundTripSurvivesBankUpdatingBeforeCarriedItems()
    {
        tracker.update(state(10, 5, 0), 0);
        assertTrue(tracker.update(state(15, 5, 0), 1).isEmpty());
        assertTrue(tracker.update(state(10, 5, 0), 2).isEmpty());
        List<TransferTracker.Transfer> deposit = tracker.update(state(10, 0, 0), 3);
        assertEquals(1, deposit.size());
        assertTrue(deposit.get(0).deposit);
        assertEquals(5, deposit.get(0).quantity);
        List<TransferTracker.Transfer> withdrawal = tracker.update(state(10, 5, 0), 4);
        assertEquals(1, withdrawal.size());
        assertFalse(withdrawal.get(0).deposit);
        assertEquals(5, withdrawal.get(0).quantity);
    }

    @Test public void rapidRoundTripSurvivesCarriedItemsUpdatingFirst()
    {
        tracker.update(state(10, 5, 0), 0);
        tracker.update(state(10, 0, 0), 1);
        tracker.update(state(10, 5, 0), 2);
        List<TransferTracker.Transfer> deposit = tracker.update(state(15, 5, 0), 3);
        assertEquals(1, deposit.size());
        assertTrue(deposit.get(0).deposit);
        List<TransferTracker.Transfer> withdrawal = tracker.update(state(10, 5, 0), 4);
        assertEquals(1, withdrawal.size());
        assertFalse(withdrawal.get(0).deposit);
    }

    @Test public void severalTransfersMatchOneCombinedContainerUpdateWithoutLosingQuantity()
    {
        tracker.update(state(0, 10, 0), 0);
        for (int i = 1; i <= 10; i++)
        {
            assertTrue(tracker.update(state(i, 10, 0), i).isEmpty());
        }
        List<TransferTracker.Transfer> transfers = tracker.update(state(10, 0, 0), 11);
        assertEquals(10, transfers.size());
        assertEquals(10, transfers.stream().mapToLong(transfer -> transfer.quantity).sum());
        assertTrue(tracker.update(state(10, 0, 0), 12).isEmpty());
    }
}
