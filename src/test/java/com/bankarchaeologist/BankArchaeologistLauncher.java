package com.bankarchaeologist;

import com.google.gson.Gson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public final class BankArchaeologistLauncher
{
    public static void main(String[] args) throws Exception
    {
        Path request = Path.of("build", "screenshot-request.json");
        if (Files.isRegularFile(request))
        {
            ScreenshotRequest preview = new Gson().fromJson(Files.readString(request), ScreenshotRequest.class);
            if (preview != null && preview.itemId >= 0 && preview.profile != null && preview.profile.matches("[a-f0-9]{64}"))
            {
                System.setProperty("bankarchaeologist.screenshotItem", Integer.toString(preview.itemId));
                System.setProperty("bankarchaeologist.screenshotProfile", preview.profile);
                Files.move(request, request.resolveSibling("screenshot-request.used.json"), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        ExternalPluginManager.loadBuiltin(BankArchaeologistPlugin.class);
        RuneLite.main(args);
    }

    private static final class ScreenshotRequest
    {
        int itemId;
        String profile;
    }
}
