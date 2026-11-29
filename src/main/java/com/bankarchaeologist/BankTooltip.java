package com.bankarchaeologist;

import net.runelite.client.util.Text;

final class BankTooltip
{
    private BankTooltip() {}

    static String text(BankHistory.Entry item, String name, long now, int dustDays, boolean preview)
    {
        StringBuilder text = new StringBuilder("<col=f3accc>").append(Text.removeTags(name)).append("</col>");
        line(text, "First tracked", elapsed(item.firstSeen, now));
        line(text, "In bank", elapsed(item.bankSince, now));
        line(text, "Last withdrawn", elapsed(item.lastWithdrawn, now));
        line(text, "Last deposited", elapsed(item.lastDeposited, now));
        line(text, "Withdrawals", BankArchaeologistPanel.number(item.withdrawals));
        if (item.idleDays(now) >= dustDays)
        { text.append("</br><col=f3accc>Untouched for ").append(item.idleDays(now)).append(" days</col>"); }
        if (preview) { text.append("</br><col=aaa4af>Screenshot preview</col>"); }
        return text.toString();
    }

    private static void line(StringBuilder text, String label, String value)
    { text.append("</br><col=aaa4af>").append(label).append(": </col><col=ebe7ec>").append(value).append("</col>"); }

    private static String elapsed(long then, long now)
    {
        if (then == 0) { return "Not recorded"; }
        long days = BankArchaeologistPanel.days(now, then);
        return (days == 0 ? "Today" : days == 1 ? "1 day" : days + " days")
            + " (" + BankArchaeologistPanel.date(then) + ")";
    }
}
