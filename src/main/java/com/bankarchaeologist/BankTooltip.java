package com.bankarchaeologist;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import net.runelite.client.util.Text;

final class BankTooltip
{
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("dd MMM, HH:mm")
        .withZone(ZoneId.systemDefault());

    private BankTooltip() {}

    static String text(BankHistory.Entry item, String name, long now, BankArchaeologistConfig config, boolean preview)
    {
        StringBuilder text = new StringBuilder();
        if (config.tooltipItemName())
        { text.append("<col=f3accc>").append(Text.removeTags(name)).append("</col>"); }
        boolean years = config.tooltipYears();
        if (config.tooltipFirstTracked()) { line(text, "First tracked", elapsed(item.firstSeen, now, years)); }
        line(text, "In bank", elapsed(item.bankSince, now, years));
        line(text, "Last withdrawn", elapsed(item.lastWithdrawn, now, years));
        line(text, "Last deposited", elapsed(item.lastDeposited, now, years));
        line(text, "Withdrawals", BankArchaeologistPanel.number(item.withdrawals));
        if (item.idleDays(now) >= config.dustDays())
        { text.append("</br><col=f3accc>Untouched for ").append(item.idleDays(now)).append(" days</col>"); }
        if (preview) { text.append("</br><col=aaa4af>Screenshot preview</col>"); }
        return text.toString();
    }

    private static void line(StringBuilder text, String label, String value)
    {
        if (text.length() > 0) { text.append("</br>"); }
        text.append("<col=aaa4af>").append(label).append(": </col><col=ebe7ec>").append(value).append("</col>");
    }

    private static String elapsed(long then, long now, boolean years)
    {
        if (then == 0) { return "Not recorded"; }
        long days = BankArchaeologistPanel.days(now, then);
        return (days == 0 ? "Today" : days == 1 ? "1 day" : days + " days")
            + " (" + (years ? BankArchaeologistPanel.date(then) : SHORT_DATE.format(Instant.ofEpochMilli(then))) + ")";
    }
}
