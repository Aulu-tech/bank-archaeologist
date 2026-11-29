package com.bankarchaeologist;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.Point;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import javax.swing.JOptionPane;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.PostClientTick;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

@PluginDescriptor(name = "Bank Archaeologist",
    internalName = "bank-archaeologist",
    legacyDataDirectory = "bank-archaeologist",
    description = "Bank item ages, hover tooltips, and deposit and withdrawal history",
    tags = {"bank", "history", "items", "tracking", "statistics"})
public class BankArchaeologistPlugin extends Plugin
{
    @Inject private Client client;
    @Inject private ClientThread clientThread;
    @Inject private ClientToolbar toolbar;
    @Inject private ConfigManager configManager;
    @Inject private BankArchaeologistConfig config;
    @Inject private ItemManager itemManager;
    @Inject private Notifier notifier;
    @Inject private Gson gson;
    @Inject private TooltipManager tooltipManager;

    private final TransferTracker transfers = new TransferTracker();
    private final Map<Integer, Integer> canonicalIds = new HashMap<>();
    private final Map<Integer, Boolean> placeholders = new HashMap<>();
    private BankHistory history;
    private HistoryStore store;
    private ExecutorService storage;
    private BankArchaeologistPanel panel;
    private NavigationButton button;
    private String profile;
    private String storageKey;
    private String error;
    private long generation;
    private boolean active, bankOpen, dirty, needsRefresh, captureNeeded;
    private Integer previewItem;
    private long previewSince;
    private boolean testingTools;
    private Integer requestedPreview;
    private String requestedProfile;
    private long nextSave, nextRefresh, nextBirthday, nextPriceRefresh;

    @Provides
    BankArchaeologistConfig provideConfig(ConfigManager manager)
    { return manager.getConfig(BankArchaeologistConfig.class); }

    @Override
    protected synchronized void startUp() throws Exception
    {
        active = true;
        requestedPreview = Integer.getInteger("bankarchaeologist.screenshotItem");
        requestedProfile = System.getProperty("bankarchaeologist.screenshotProfile");
        testingTools = requestedPreview != null;
        System.clearProperty("bankarchaeologist.screenshotItem");
        System.clearProperty("bankarchaeologist.screenshotProfile");
        store = new HistoryStore(this::getPluginDirectory, gson);
        storage = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "bank-archaeologist-storage");
            thread.setDaemon(true);
            return thread;
        });
        Runnable createPanel = () -> panel = new BankArchaeologistPanel(itemManager,
            this::requestReset, this::requestPreview, this::requestUndoPreview);
        if (SwingUtilities.isEventDispatchThread()) { createPanel.run(); }
        else { SwingUtilities.invokeAndWait(createPanel); }
        button = NavigationButton.builder().tooltip("Bank Archaeologist").priority(6)
            .icon(ImageUtil.resizeImage(ImageUtil.loadImageResource(getClass(), "icon.png"), 16, 16))
            .panel(panel).build();
        toolbar.addNavigation(button);
        clientThread.invokeLater(() -> {
            synchronized (this)
            {
                if (!active) { return; }
                ensureProfile();
                captureNeeded = true;
                update();
                publish(System.currentTimeMillis());
            }
        });
    }

    @Override
    protected synchronized void shutDown()
    {
        flush();
        active = false;
        generation++;
        if (button != null) { toolbar.removeNavigation(button); }
        if (storage != null) { storage.shutdown(); }
        transfers.reset();
        canonicalIds.clear();
        placeholders.clear();
        profile = null;
        storageKey = null;
        history = null;
        bankOpen = false;
        previewItem = null;
        dirty = false;
        error = null;
    }

    @Subscribe
    public synchronized void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
    {
        if (active) { switchProfile(event.getNewProfile()); }
    }

    @Subscribe
    public synchronized void onGameStateChanged(GameStateChanged event)
    {
        if (!active) { return; }
        if (event.getGameState() != GameState.LOGGED_IN)
        {
            flush();
            transfers.reset();
            bankOpen = false;
        }
        if (event.getGameState() == GameState.LOGIN_SCREEN) { switchProfile(null); }
        needsRefresh = true;
    }

    @Subscribe
    public synchronized void onConfigChanged(ConfigChanged event)
    {
        if ("bankarchaeologist".equals(event.getGroup())) { needsRefresh = true; }
    }

    @Subscribe
    public synchronized void onItemContainerChanged(ItemContainerChanged event)
    {
        if (!active || client.getGameState() != GameState.LOGGED_IN) { return; }
        int id = event.getContainerId();
        if (id == InventoryID.BANK || id == InventoryID.INV || id == InventoryID.WORN)
        { captureNeeded = true; update(); }
    }

    @Subscribe
    public synchronized void onPostClientTick(PostClientTick event)
    {
        if (!active) { return; }
        update();
        long now = System.currentTimeMillis();
        if (history != null && now >= nextPriceRefresh)
        { needsRefresh = true; nextPriceRefresh = now + 10_000; }
        if (dirty && now >= nextSave) { flush(); nextSave = now + 2000; }
        if (needsRefresh && now >= nextRefresh)
        { publish(now); nextRefresh = now + 250; needsRefresh = false; }
    }

    private boolean visibleBank()
    {
        Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
        return bank != null && !bank.isHidden();
    }

    private void ensureProfile()
    {
        if (client.getGameState() == GameState.LOGGED_IN)
        { switchProfile(configManager.getRSProfileKey()); }
    }

    private void switchProfile(String next)
    {
        if (Objects.equals(profile, next)) { return; }
        flush();
        profile = next;
        history = null;
        error = null;
        dirty = false;
        bankOpen = false;
        previewItem = null;
        captureNeeded = true;
        nextBirthday = 0;
        transfers.reset();
        canonicalIds.clear();
        placeholders.clear();
        needsRefresh = true;
        long token = ++generation;
        storageKey = next == null ? null : HistoryStore.key(next);
        if (storageKey == null) { return; }
        String key = storageKey;
        HistoryStore currentStore = store;
        storage.execute(() -> {
            BankHistory loaded = null;
            String failure = null;
            try { loaded = currentStore.load(key); }
            catch (IOException e) { failure = "History could not be loaded. Your saved file has been left untouched."; }
            BankHistory result = loaded;
            String message = failure;
            clientThread.invokeLater(() -> {
                synchronized (this)
                {
                    if (!active || generation != token) { return; }
                    history = result;
                    error = message;
                    captureNeeded = true;
                    needsRefresh = true;
                }
            });
        });
    }

    private void update()
    {
        ensureProfile();
        if (client.getGameState() != GameState.LOGGED_IN || !visibleBank())
        {
            if (bankOpen)
            {
                bankOpen = false;
                transfers.reset();
                if (history != null) { dirty = true; }
                flush();
                needsRefresh = true;
            }
            return;
        }
        // The bank can open with an already populated container and no change event.
        if (history == null) { return; }
        long now = System.currentTimeMillis();
        if (bankOpen && !captureNeeded && now < nextBirthday) { return; }
        ItemContainer bank = client.getItemContainer(InventoryID.BANK);
        ItemContainer inventory = client.getItemContainer(InventoryID.INV);
        if (bank == null || inventory == null) { return; }
        captureNeeded = false;
        Map<Integer, TransferTracker.Stack> bankItems = snapshot(bank);
        Map<Integer, Long> counts = new HashMap<>();
        bankItems.forEach((id, stack) -> counts.put(id, stack.quantity));
        boolean changed = history.observe(counts, now);
        if (requestedPreview != null && Objects.equals(requestedProfile, storageKey)
            && history.items.containsKey(requestedPreview))
        {
            setPreview(requestedPreview, now);
            requestedPreview = null;
            requestedProfile = null;
        }
        List<TransferTracker.Transfer> changes = transfers.update(new TransferTracker.State(bankItems,
            snapshot(inventory), snapshot(client.getItemContainer(InventoryID.WORN))), System.nanoTime());
        for (TransferTracker.Transfer transfer : changes)
        {
            history.transfer(canonical(transfer.spriteId), transfer.quantity, transfer.deposit, now);
        }
        if (!bankOpen || changed || !changes.isEmpty()) { dirty = true; needsRefresh = true; }
        bankOpen = true;
        if (now >= nextBirthday)
        {
            nextBirthday = now + 60_000;
            List<BankHistory.Entry> birthdays = history.birthdays(now);
            if (!birthdays.isEmpty())
            {
                dirty = true;
                if (config.birthdays())
                {
                    BankHistory.Entry oldest = birthdays.stream().max(
                        java.util.Comparator.comparingInt(entry -> entry.birthday)).get();
                    String name = itemManager.getItemComposition(oldest.id).getName();
                    notifier.notify(name + ": " + oldest.birthday + " days in your bank."
                        + (birthdays.size() > 1 ? " " + (birthdays.size() - 1) + " other bank birthdays today." : ""));
                }
            }
            needsRefresh = true;
        }
    }

    Map<Integer, TransferTracker.Stack> snapshot(ItemContainer container)
    {
        Map<Integer, TransferTracker.Stack> result = new HashMap<>();
        if (container == null) { return result; }
        for (Item item : container.getItems())
        {
            if (item == null || item.getId() < 0 || item.getQuantity() <= 0) { continue; }
            int sprite = item.getId();
            if (placeholders.computeIfAbsent(sprite,
                id -> itemManager.getItemComposition(id).getPlaceholderTemplateId() != -1)) { continue; }
            int id = canonical(sprite);
            TransferTracker.Stack previous = result.get(id);
            long quantity = item.getQuantity() + (previous == null ? 0 : previous.quantity);
            result.put(id, new TransferTracker.Stack(quantity, sprite, new Point()));
        }
        return result;
    }

    private int canonical(int id)
    {
        return canonicalIds.computeIfAbsent(id, item -> {
            ItemComposition composition = itemManager.getItemComposition(item);
            return composition.getNote() != -1 ? composition.getLinkedNoteId() : item;
        });
    }

    private void flush()
    {
        if (!dirty || history == null || storageKey == null || storage == null || storage.isShutdown()) { return; }
        BankHistory snapshot = history.snapshot();
        String key = storageKey;
        long token = generation;
        HistoryStore currentStore = store;
        dirty = false;
        storage.execute(() -> {
            String message = null;
            try { currentStore.save(key, gson.toJson(snapshot)); }
            catch (IOException e) { message = "History could not be saved. Tracking will retry shortly."; }
            String failure = message;
            clientThread.invokeLater(() -> {
                synchronized (this)
                {
                    if (!active || generation != token) { return; }
                    if (failure != null) { dirty = true; }
                    error = failure;
                    needsRefresh = true;
                }
            });
        });
    }

    private void publish(long now)
    {
        List<HistoryView.Item> items = new ArrayList<>();
        if (history != null && client.getGameState() == GameState.LOGGED_IN)
        {
            for (BankHistory.Entry entry : history.items.values())
            {
                items.add(new HistoryView.Item(displayEntry(entry), itemManager.getItemComposition(entry.id).getName(),
                    itemManager.getItemPrice(entry.id)));
            }
        }
        String status = error != null ? error : profile == null ? "Log in to see your bank history."
            : history == null ? "Loading your bank history..."
            : history.items.isEmpty() ? "Open your bank to start tracking."
            : previewItem != null ? "Screenshot preview: " + itemManager.getItemComposition(previewItem).getName()
            : bankOpen ? "Bank open" : "Bank closed";
        HistoryView view = new HistoryView(items, status, history == null ? 0 : history.lastObserved,
            now, config.dustDays(), previewItem, testingTools || config.screenshotTools());
        BankArchaeologistPanel target = panel;
        if (target != null) { SwingUtilities.invokeLater(() -> target.update(view)); }
    }

    @Subscribe
    public synchronized void onBeforeRender(BeforeRender event)
    {
        if (!active || history == null || !config.hoverHistory() || client.isMenuOpen()
            || client.getGameState() != GameState.LOGGED_IN || !visibleBank()) { return; }
        MenuEntry[] entries = client.getMenuEntries();
        if (entries == null || entries.length == 0) { return; }
        MenuEntry hovered = entries[entries.length - 1];
        if (hovered.getParam1() != InterfaceID.Bankmain.ITEMS) { return; }
        Widget widget = hovered.getWidget();
        int id = widget == null ? hovered.getItemId() : widget.getItemId();
        if (id < 0 || itemManager.getItemComposition(id).getPlaceholderTemplateId() != -1) { return; }
        BankHistory.Entry entry = history.items.get(canonical(id));
        if (entry == null || entry.quantity == 0) { return; }
        tooltipManager.add(new Tooltip(BankTooltip.text(displayEntry(entry),
            itemManager.getItemComposition(entry.id).getName(), System.currentTimeMillis(),
            config.dustDays(), Objects.equals(previewItem, entry.id))));
    }

    private BankHistory.Entry displayEntry(BankHistory.Entry entry)
    {
        return Objects.equals(previewItem, entry.id) ? ScreenshotPreview.aged(entry, previewSince) : entry;
    }

    private void setPreview(int item, long now)
    {
        if (history == null || !history.items.containsKey(item) || history.items.get(item).quantity <= 0) { return; }
        previewItem = item;
        previewSince = now - 730 * BankHistory.DAY;
        needsRefresh = true;
    }

    private void requestPreview(int item)
    {
        long token;
        synchronized (this) { token = generation; }
        clientThread.invokeLater(() -> {
            synchronized (this)
            {
                if (!active || generation != token) { return; }
                setPreview(item, System.currentTimeMillis());
                publish(System.currentTimeMillis());
            }
        });
    }

    private void requestUndoPreview()
    {
        long token;
        synchronized (this) { token = generation; }
        clientThread.invokeLater(() -> {
            synchronized (this)
            {
                if (!active || generation != token) { return; }
                previewItem = null;
                requestedPreview = null;
                publish(System.currentTimeMillis());
            }
        });
    }

    private void requestReset()
    {
        long token;
        synchronized (this) { if (!active || history == null) { return; } token = generation; }
        int answer = JOptionPane.showConfirmDialog(panel,
            "Reset this account's bank history? Dates and counts will start again from your next bank scan.",
            "Reset bank history", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) { return; }
        clientThread.invokeLater(() -> {
            synchronized (this)
            {
                if (!active || generation != token) { return; }
                resetHistory();
            }
        });
    }

    void resetHistory()
    {
        history = new BankHistory();
        previewItem = null;
        requestedPreview = null;
        transfers.reset();
        bankOpen = false;
        captureNeeded = true;
        dirty = true;
        nextBirthday = 0;
        update();
        flush();
        publish(System.currentTimeMillis());
    }
}
