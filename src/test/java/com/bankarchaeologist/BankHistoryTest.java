package com.bankarchaeologist;

import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class BankHistoryTest
{
    private final BankHistory history = new BankHistory();
    private static final long START = 1_700_000_000_000L;
    private static final long DAY = BankHistory.DAY;

    @Test public void baselineStartsTrackingWithoutInventingADeposit()
    {
        history.observe(Map.of(100, 42L), START);
        BankHistory.Entry entry = history.items.get(100);
        assertEquals(START, entry.firstSeen);
        assertEquals(START, entry.bankSince);
        assertEquals(42, entry.quantity);
        assertEquals(0, entry.lastDeposited);
        assertEquals(0, entry.deposits);
        assertEquals(0, entry.withdrawals);
    }

    @Test public void unchangedBankDoesNotResetDustAgeOrDuplicateHistory()
    {
        history.observe(Map.of(100, 42L), START);
        assertFalse(history.observe(Map.of(100, 42L), START + 120 * DAY));
        assertEquals(120, history.items.get(100).idleDays(START + 120 * DAY));
        assertEquals(1, history.items.get(100).samples.size());
    }

    @Test public void openingBankDatesAllNewItemsAndPreservesExistingDates()
    {
        history.observe(Map.of(100, 1L), START);
        history.observe(Map.of(100, 1L, 200, 500L, 300, 1L), START + DAY);
        assertEquals(START, history.items.get(100).firstSeen);
        assertEquals(START + DAY, history.items.get(200).firstSeen);
        assertEquals(START + DAY, history.items.get(300).firstSeen);
        history.observe(Map.of(100, 1L, 200, 500L, 300, 1L), START + 2 * DAY);
        assertEquals(START + DAY, history.items.get(200).firstSeen);
        assertEquals(0, history.items.get(200).deposits);
    }

    @Test public void missingDateIsFilledEvenWhenTheSavedQuantityIsUnchanged()
    {
        BankHistory.Entry undated = new BankHistory.Entry(100, 0);
        undated.quantity = 42;
        history.items.put(100, undated);
        assertTrue(history.observe(Map.of(100, 42L), START));
        assertEquals(START, undated.firstSeen);
        assertEquals(START, undated.bankSince);
        assertEquals(START, undated.lastChanged);
        assertEquals(0, undated.lastDeposited);
        assertFalse(history.observe(Map.of(100, 42L), START + DAY));
        assertEquals(START, undated.firstSeen);
    }

    @Test public void partialWithdrawalPreservesRecordedStay()
    {
        history.observe(Map.of(100, 42L), START);
        history.observe(Map.of(100, 20L), START + DAY);
        history.transfer(100, 22, false, START + DAY);
        BankHistory.Entry entry = history.items.get(100);
        assertEquals(START, entry.bankSince);
        assertEquals(22, entry.withdrawnUnits);
        assertEquals(1, entry.withdrawals);
        assertEquals(START + DAY, entry.lastWithdrawn);
        assertEquals(0, entry.idleDays(START + DAY));
    }

    @Test public void fullWithdrawalAndReturnStartANewStayButKeepFirstSeen()
    {
        history.observe(Map.of(100, 1L), START);
        history.birthdays(START + 365 * DAY);
        history.observe(Map.of(), START + 366 * DAY);
        assertEquals(0, history.items.get(100).bankSince);
        history.observe(Map.of(100, 1L), START + 370 * DAY);
        assertEquals(START, history.items.get(100).firstSeen);
        assertEquals(START + 370 * DAY, history.items.get(100).bankSince);
        assertEquals(0, history.items.get(100).birthday);
    }

    @Test public void quantitiesDiscoveredAfterAGapDoNotFabricateTransferDates()
    {
        history.observe(Map.of(100, 50L), START);
        history.observe(Map.of(100, 10L, 200, 1L), START + 10 * DAY);
        assertEquals(0, history.items.get(100).lastWithdrawn);
        assertEquals(0, history.items.get(200).lastDeposited);
        assertEquals(START + 10 * DAY, history.items.get(100).lastChanged);
    }

    @Test public void birthdaysAreOnePerMilestoneAndCatchUpOnce()
    {
        history.observe(Map.of(100, 1L), START);
        assertTrue(history.birthdays(START + 29 * DAY).isEmpty());
        assertEquals(1, history.birthdays(START + 30 * DAY).size());
        assertTrue(history.birthdays(START + 31 * DAY).isEmpty());
        assertEquals(1, history.birthdays(START + 400 * DAY).size());
        assertEquals(365, history.items.get(100).birthday);
        assertTrue(history.birthdays(START + 401 * DAY).isEmpty());
        assertEquals(1, history.birthdays(START + 730 * DAY).size());
        assertEquals(730, history.items.get(100).birthday);
    }

    @Test public void absentItemsDoNotCelebrateBankBirthdays()
    {
        history.observe(Map.of(100, 1L), START);
        history.observe(Map.of(), START + DAY);
        assertTrue(history.birthdays(START + 400 * DAY).isEmpty());
    }

    @Test public void historyIsBoundedButRetainsDailyAndRecentSamples()
    {
        for (int day = 0; day < 1000; day++)
        {
            for (int change = 0; change < 100; change++)
            { history.observe(Map.of(100, (long) change + 1), START + day * DAY + change * 1000); }
        }
        BankHistory.Entry entry = history.items.get(100);
        assertTrue(entry.samples.size() <= 400);
        assertTrue(entry.samples.size() >= 300);
        assertEquals(100, entry.samples.get(entry.samples.size() - 1).quantity);
        assertTrue(entry.samples.get(0).time < START + 900 * DAY);
        assertEquals(START, entry.firstSeen);
    }

    @Test public void clockMovingBackwardsCannotGiveNegativeAgeOrReverseSamples()
    {
        history.observe(Map.of(100, 1L), START);
        history.observe(Map.of(100, 2L), START - DAY);
        assertEquals(0, history.items.get(100).ageDays(START - DAY));
        assertEquals(START, history.items.get(100).lastChanged);
        assertEquals(START, history.items.get(100).samples.get(1).time);
    }

    @Test public void viewIsDetachedFromLaterChanges()
    {
        history.observe(Map.of(100, 1L), START);
        HistoryView.Item view = new HistoryView.Item(history.items.get(100), "Test item", 100);
        history.observe(Map.of(100, 2L), START + DAY);
        assertEquals(1, view.quantity);
        assertEquals(1, view.samples.size());
    }

    @Test public void pricesUseLongArithmeticAndSaturateInsteadOfWrapping()
    {
        assertEquals(4_000_000_000L, BankArchaeologistPanel.saturatingAdd(0, 2_000_000_000L, 2));
        assertEquals(Long.MAX_VALUE, BankArchaeologistPanel.saturatingAdd(1, Long.MAX_VALUE, 2));
    }

    @Test public void backgroundSaveSnapshotCannotChangeDuringLaterTransfers()
    {
        history.observe(Map.of(100, 50L), START);
        BankHistory saved = history.snapshot();
        history.observe(Map.of(100, 25L), START + DAY);
        history.transfer(100, 25, false, START + DAY);
        assertEquals(50, saved.items.get(100).quantity);
        assertEquals(0, saved.items.get(100).withdrawals);
        assertEquals(1, saved.items.get(100).samples.size());
        assertEquals(START, saved.lastObserved);
    }
}
