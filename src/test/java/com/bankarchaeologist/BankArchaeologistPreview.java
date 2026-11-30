package com.bankarchaeologist;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Color;
import java.awt.Font;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import net.runelite.client.ui.overlay.components.TooltipComponent;

/** Renders the real sidebar with clearly labelled sample records, without a game account. */
public final class BankArchaeologistPreview
{
    public static void main(String[] args) throws Exception
    {
        UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        Path output = Path.of("build", "previews");
        Files.createDirectories(output);
        SwingUtilities.invokeAndWait(() -> {
            try
            {
                BankArchaeologistPanel panel = new BankArchaeologistPanel(null);
                panel.update(new HistoryView(List.of(), "Open your bank to start tracking.", 0,
                    System.currentTimeMillis(), 90));
                render(panel, output.resolve("empty.png"));
                long now = System.currentTimeMillis();
                List<HistoryView.Item> items = new ArrayList<>();
                String[] names = {"Dragon scimitar", "Rune platebody", "Nature rune", "Shark", "Amulet of glory", "Dragon bones"};
                long[] quantities = {1, 2, 12500, 184, 6, 520};
                long[] prices = {60000, 38000, 95, 900, 12000, 2100};
                for (int i = 0; i < names.length; i++)
                {
                    BankHistory history = new BankHistory();
                    history.observe(Map.of(i, quantities[i]), now - (440 - i * 50) * BankHistory.DAY);
                    if (i == 2)
                    {
                        for (int day = 200; day >= 0; day -= 10)
                        {
                            long q = 4000 + (200 - day) * 40L + (day % 30) * 25;
                            history.observe(Map.of(i, q), now - day * BankHistory.DAY);
                        }
                        history.transfer(i, 2500, true, now);
                        history.transfer(i, 100, false, now - BankHistory.DAY);
                    }
                    items.add(new HistoryView.Item(history.items.get(i), names[i], prices[i]));
                }
                panel.update(new HistoryView(items, "Preview - example data", now, now, 90));
                render(panel, output.resolve("collection.png"));
                panel.selectItem(2);
                render(panel, output.resolve("item-history.png"));
                renderTooltip(output.resolve("hover.png"), now);
            }
            catch (Exception e) { throw new IllegalStateException(e); }
        });
    }

    private static void render(BankArchaeologistPanel panel, Path file) throws Exception
    {
        int width = 242;
        invalidate(panel);
        int height = panel.getPreferredSize().height;
        panel.setSize(new Dimension(width, height));
        layout(panel);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        panel.printAll(g);
        g.dispose();
        ImageIO.write(image, "png", file.toFile());
    }

    private static void layout(Container container)
    {
        container.doLayout();
        for (Component child : container.getComponents())
        { if (child instanceof Container) { layout((Container) child); } }
    }

    private static void renderTooltip(Path file, long now) throws Exception
    {
        BankHistory history = new BankHistory();
        history.observe(Map.of(995, 1000L), now);
        BankHistory.Entry old = ScreenshotPreview.aged(history.items.get(995), now - 730 * BankHistory.DAY);
        BufferedImage canvas = new BufferedImage(900, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = canvas.createGraphics();
        graphics.setColor(BankArchaeologistPanel.BACKGROUND);
        graphics.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
        graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        TooltipComponent tooltip = new TooltipComponent();
        tooltip.setText(BankTooltip.text(old, "Coins", now, new BankArchaeologistConfig() {}, true));
        tooltip.setPosition(new Point(12, 12));
        Dimension size = tooltip.render(graphics);
        graphics.dispose();
        ImageIO.write(canvas.getSubimage(0, 0, Math.min(900, size.width + 24), Math.min(400, size.height + 24)), "png", file.toFile());
    }

    private static void invalidate(Container container)
    {
        for (Component child : container.getComponents())
        { if (child instanceof Container) { invalidate((Container) child); } }
        container.invalidate();
    }
}
