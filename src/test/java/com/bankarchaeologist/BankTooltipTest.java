package com.bankarchaeologist;

import java.util.Map;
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
        String tooltip = BankTooltip.text(display, "Coins", now, 90, true);
        assertTrue(tooltip.contains("Untouched for 730 days"));
        assertTrue(tooltip.contains("Screenshot preview"));
        assertTrue(tooltip.contains("Not recorded"));
    }

    @Test public void normalHoverDoesNotIncludeScreenshotLabelOrDustClaim()
    {
        long now = 1_800_000_000_000L;
        BankHistory.Entry entry = new BankHistory.Entry(100, now);
        entry.bankSince = now;
        String tooltip = BankTooltip.text(entry, "Rune platebody", now, 90, false);
        assertTrue(tooltip.contains("Rune platebody"));
        assertTrue(tooltip.contains("Today"));
        assertFalse(tooltip.contains("Untouched"));
        assertFalse(tooltip.contains("Screenshot preview"));
    }
}
