package com.bankarchaeologist;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup("bankarchaeologist")
public interface BankArchaeologistConfig extends Config
{
    @ConfigItem(keyName = "hoverHistory", name = "Bank item tooltips",
        description = "Show item history when hovering over items in the bank.", position = 0)
    default boolean hoverHistory() { return true; }

    @ConfigItem(keyName = "dustDays", name = "Dust collector age",
        description = "Days without an observed bank quantity change before an item is a dust collector.", position = 1)
    @Range(min = 1, max = 3650)
    @Units(" days")
    default int dustDays() { return 90; }

    @ConfigItem(keyName = "birthdays", name = "Bank birthdays",
        description = "Notify at 30, 90, 180, 365 days and yearly milestones of a recorded bank stay.", position = 2)
    default boolean birthdays() { return true; }

    @ConfigItem(keyName = "screenshotTools", name = "Screenshot tools",
        description = "Show a button in item details to preview older dates without changing saved history.", position = 3)
    default boolean screenshotTools() { return false; }
}
