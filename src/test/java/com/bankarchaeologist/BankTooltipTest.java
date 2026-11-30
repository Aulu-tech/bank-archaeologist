package com.bankarchaeologist;

import java.util.Map;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.junit.Test;
import static org.junit.Assert.*;

public class BankTooltipTest
{
    @Test public void screenshotDatesAreDetachedFromRealHistoryAndDoNotCauseBirthdays()
    {
        long now = 1_800_000_000_000L;
        BankHistory history = new BankHistory();
        history.observe(Map.of(995, 1000L), now);
        BankHistory.Entry original = history.items.get(995);
        BankHistory.Entry display = ScreenshotPreview.aged(original, now - 730 * BankHistory.DAY);
        assertEquals(now, original.firstSeen);
        assertEquals(now, original.samples.get(0).time);
        assertEquals(730, display.ageDays(now));
        assertEquals(730, display.idleDays(now));
        assertTrue(history.birthdays(now).isEmpty());
        String tooltip = BankTooltip.text(display, "Coins", now, new BankArchaeologistConfig() {}, true);
        assertTrue(tooltip.contains("Untouched for 730 days"));
        assertTrue(tooltip.contains("Screenshot preview"));
        assertTrue(tooltip.contains("Not recorded"));
    }

    @Test public void normalHoverDoesNotIncludeScreenshotLabelOrDustClaim()
    {
        long now = 1_800_000_000_000L;
        BankHistory.Entry entry = new BankHistory.Entry(100, now);
        entry.bankSince = now;
        String tooltip = BankTooltip.text(entry, "Rune platebody", now, new BankArchaeologistConfig() {}, false);
        assertFalse(tooltip.contains("Rune platebody"));
        assertFalse(tooltip.contains("First tracked"));
        assertTrue(tooltip.startsWith("<col=aaa4af>In bank:"));
        assertTrue(tooltip.contains("Today"));
        assertFalse(tooltip.contains("Untouched"));
        assertFalse(tooltip.contains("Screenshot preview"));
    }

    @Test public void tooltipDetailsCanBeEnabledIndependently()
    {
        long then = Instant.parse("2026-11-29T12:34:00Z").toEpochMilli();
        long now = then + 2 * BankHistory.DAY;
        BankHistory.Entry entry = new BankHistory.Entry(100, then);
        entry.bankSince = then;
        entry.lastDeposited = then;
        String shortDate = DateTimeFormatter.ofPattern("dd MMM, HH:mm")
            .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(then));
        for (int flags = 0; flags < 8; flags++)
        {
            boolean years = (flags & 1) != 0;
            boolean firstTracked = (flags & 2) != 0;
            boolean itemName = (flags & 4) != 0;
            BankArchaeologistConfig config = new BankArchaeologistConfig()
            {
                @Override public boolean tooltipYears() { return years; }
                @Override public boolean tooltipFirstTracked() { return firstTracked; }
                @Override public boolean tooltipItemName() { return itemName; }
            };
            String tooltip = BankTooltip.text(entry, "<col=ff0000>Rune platebody</col>", now, config, false);
            assertEquals(years, tooltip.contains("2026"));
            assertTrue(tooltip.contains(years ? BankArchaeologistPanel.date(then) : shortDate));
            assertEquals(firstTracked, tooltip.contains("First tracked"));
            assertEquals(itemName, tooltip.contains("Rune platebody"));
            assertFalse(tooltip.contains("ff0000"));
            assertFalse(tooltip.startsWith("</br>"));
            assertTrue(tooltip.contains("2 days"));
            assertTrue(tooltip.contains("Last withdrawn: </col><col=ebe7ec>Not recorded"));
            assertTrue(tooltip.contains("Last deposited"));
            assertTrue(tooltip.contains("Withdrawals"));
        }
    }
}
