package com.bankarchaeologist;

final class ScreenshotPreview
{
    private ScreenshotPreview() {}

    static BankHistory.Entry aged(BankHistory.Entry original, long since)
    {
        BankHistory.Entry result = original.copy();
        result.firstSeen = since;
        result.bankSince = since;
        result.lastChanged = since;
        // Shift the displayed timeline without changing real transfer counts or saved dates.
        long shift = original.firstSeen - since;
        result.lastDeposited = original.lastDeposited == 0 ? 0 : Math.max(since, original.lastDeposited - shift);
        result.lastWithdrawn = original.lastWithdrawn == 0 ? 0 : Math.max(since, original.lastWithdrawn - shift);
        result.samples.clear();
        for (BankHistory.Sample sample : original.samples)
        { result.samples.add(new BankHistory.Sample(Math.max(since, sample.time - shift), sample.quantity)); }
        return result;
    }
}
