package com.bankarchaeologist;

import com.google.gson.Gson;
import net.runelite.client.util.Filepath;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.PostClientTick;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class BankArchaeologistPluginTest
{
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final Client client = mock(Client.class);
    private final ItemManager items = mock(ItemManager.class);
    private final ConfigManager config = mock(ConfigManager.class);
    private final ClientThread clientThread = mock(ClientThread.class);
    private final Widget bank = mock(Widget.class);
    private final BankArchaeologistPlugin plugin = new BankArchaeologistPlugin();
    private final Gson gson = new Gson();
    private final TooltipManager tooltips = new TooltipManager();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Before public void setUp() throws Exception
    {
        inject("client", client);
        inject("clientThread", clientThread);
        inject("itemManager", items);
        inject("configManager", config);
        inject("config", new BankArchaeologistConfig() {});
        inject("notifier", mock(Notifier.class));
        inject("gson", gson);
        inject("tooltipManager", tooltips);
        inject("active", true);
        inject("history", new BankHistory());
        inject("profile", "test-account");
        inject("storageKey", HistoryStore.key("test-account"));
        inject("store", new HistoryStore(() -> Filepath.Unchecked.getRooted(folder.getRoot().toPath()), gson));
        inject("storage", executor);
        inject("nextBirthday", Long.MAX_VALUE);
        when(config.getRSProfileKey()).thenReturn("test-account");
        when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
        when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(bank);
        when(items.getItemComposition(anyInt())).thenAnswer(call -> composition(-1, -1, -1));
        doAnswer(call -> { ((Runnable) call.getArgument(0)).run(); return null; })
            .when(clientThread).invokeLater(any(Runnable.class));
    }

    @After public void tearDown() throws Exception
    { executor.shutdown(); assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS)); }

    @Test public void baselineIsNotCountedAsADeposit() throws Exception
    {
        frame(10, 0, 0);
        assertEquals(10, history().items.get(100).quantity);
        assertEquals(0, history().items.get(100).deposits);
    }

    @Test public void openingBankScansOnTheFirstTickWithoutAnItemChangeEvent() throws Exception
    {
        doReturn(container(new Item(100, 40), new Item(200, 8))).when(client).getItemContainer(InventoryID.BANK);
        doReturn(container()).when(client).getItemContainer(InventoryID.INV);
        plugin.onPostClientTick(new PostClientTick());
        assertEquals(2, history().items.size());
        assertEquals(40, history().items.get(100).quantity);
        assertTrue(history().items.get(100).firstSeen > 0);
        assertEquals(0, history().items.get(100).withdrawals);
    }

    @Test public void reopeningAnUnchangedBankDoesNotNeedATransfer() throws Exception
    {
        frame(40, 0, 0);
        long first = history().items.get(100).firstSeen;
        when(bank.isHidden()).thenReturn(true);
        plugin.onPostClientTick(new PostClientTick());
        when(bank.isHidden()).thenReturn(false);
        plugin.onPostClientTick(new PostClientTick());
        assertEquals(true, read("bankOpen"));
        assertEquals(first, history().items.get(100).firstSeen);
        assertEquals(0, history().items.get(100).withdrawals);
    }

    @Test public void bankHoverShowsHistoryFromTheHoveredWidget() throws Exception
    {
        frame(40, 0, 0);
        hover(100, InterfaceID.Bankmain.ITEMS);
        plugin.onBeforeRender(new BeforeRender());
        assertEquals(1, tooltips.getTooltips().size());
        assertTrue(tooltips.getTooltips().get(0).getText().startsWith("<col=aaa4af>In bank:"));
        assertFalse(tooltips.getTooltips().get(0).getText().contains("First tracked"));
        assertTrue(tooltips.getTooltips().get(0).getText().contains("Last withdrawn"));
    }

    @Test public void inventoryHoverAndOpenMenusDoNotShowBankHistory() throws Exception
    {
        frame(40, 0, 0);
        hover(100, InterfaceID.Bankside.ITEMS);
        plugin.onBeforeRender(new BeforeRender());
        assertTrue(tooltips.getTooltips().isEmpty());
        hover(100, InterfaceID.Bankmain.ITEMS);
        when(client.isMenuOpen()).thenReturn(true);
        plugin.onBeforeRender(new BeforeRender());
        assertTrue(tooltips.getTooltips().isEmpty());
    }

    @Test public void disabledTooltipsAndPlaceholdersAreIgnored() throws Exception
    {
        frame(40, 0, 0);
        hover(101, InterfaceID.Bankmain.ITEMS);
        doReturn(composition(14401, -1, -1)).when(items).getItemComposition(101);
        plugin.onBeforeRender(new BeforeRender());
        assertTrue(tooltips.getTooltips().isEmpty());
        inject("config", new BankArchaeologistConfig() { @Override public boolean hoverHistory() { return false; } });
        hover(100, InterfaceID.Bankmain.ITEMS);
        plugin.onBeforeRender(new BeforeRender());
        assertTrue(tooltips.getTooltips().isEmpty());
    }

    @Test public void resetClearsCountersAndImmediatelyDatesTheOpenBank() throws Exception
    {
        frame(40, 0, 0);
        frame(35, 5, 0);
        history().items.get(100).firstSeen = 1000;
        plugin.resetHistory();
        assertEquals(35, history().items.get(100).quantity);
        assertEquals(0, history().items.get(100).withdrawals);
        assertTrue(history().items.get(100).firstSeen > 1000);
        assertEquals(0, history().items.get(100).lastWithdrawn);
    }

    @Test public void requestedScreenshotUsesOnlyTheMatchingAccountAndDoesNotSaveFakeDates() throws Exception
    {
        inject("requestedPreview", 100);
        inject("requestedProfile", HistoryStore.key("test-account"));
        frame(40, 0, 0);
        assertEquals(100, read("previewItem"));
        assertTrue(history().items.get(100).firstSeen > System.currentTimeMillis() - BankHistory.DAY);
        hover(100, InterfaceID.Bankmain.ITEMS);
        plugin.onBeforeRender(new BeforeRender());
        assertTrue(tooltips.getTooltips().get(0).getText().contains("730 days"));
        assertTrue(tooltips.getTooltips().get(0).getText().contains("Screenshot preview"));
    }

    private void hover(int itemId, int widgetId)
    {
        MenuEntry entry = mock(MenuEntry.class);
        Widget widget = mock(Widget.class);
        when(widget.getItemId()).thenReturn(itemId);
        when(entry.getWidget()).thenReturn(widget);
        when(entry.getParam1()).thenReturn(widgetId);
        when(client.getMenuEntries()).thenReturn(new MenuEntry[]{entry});
    }

    @Test public void openingBankDatesTheEntireContainerWithoutVisibleItemWidgets() throws Exception
    {
        Item[] contents = new Item[800];
        for (int slot = 0; slot < contents.length; slot++)
        { contents[slot] = new Item(1000 + slot, slot + 1); }
        doReturn(container(contents)).when(client).getItemContainer(InventoryID.BANK);
        doReturn(container()).when(client).getItemContainer(InventoryID.INV);
        change(InventoryID.BANK);
        assertEquals(800, history().items.size());
        long openedAt = history().items.get(1000).firstSeen;
        assertTrue(openedAt > 0);
        for (BankHistory.Entry entry : history().items.values())
        {
            assertEquals(openedAt, entry.firstSeen);
            assertEquals(openedAt, entry.bankSince);
            assertEquals(0, entry.deposits);
        }
    }

    @Test public void rapidWithdrawalsAreAllRecordedBeforeAnotherTick() throws Exception
    {
        frame(10, 0, 0);
        for (int i = 1; i <= 5; i++) { frame(10 - i, i, 0); }
        assertEquals(5, history().items.get(100).withdrawals);
        assertEquals(5, history().items.get(100).withdrawnUnits);
        assertEquals(5, history().items.get(100).quantity);
    }

    @Test public void pendingRoundTripKeepsBothDirections() throws Exception
    {
        frame(1, 0, 0);
        frame(0, 0, 0);
        frame(1, 0, 0);
        frame(1, 1, 0);
        frame(1, 0, 0);
        assertEquals(1, history().items.get(100).withdrawals);
        assertEquals(1, history().items.get(100).deposits);
    }

    @Test public void placeholderWithQuantityOneIsNotARealItem() throws Exception
    {
        doReturn(composition(14401, -1, -1)).when(items).getItemComposition(101);
        doReturn(container(new Item(101, 1))).when(client).getItemContainer(InventoryID.BANK);
        doReturn(container()).when(client).getItemContainer(InventoryID.INV);
        change(InventoryID.BANK);
        assertTrue(history().items.isEmpty());
    }

    @Test public void notedWithdrawalMatchesTheUnnotedBankItem() throws Exception
    {
        doReturn(composition(-1, 799, 100)).when(items).getItemComposition(101);
        frame(20, 0, 0);
        doReturn(container(new Item(100, 5))).when(client).getItemContainer(InventoryID.BANK);
        doReturn(container(new Item(101, 15))).when(client).getItemContainer(InventoryID.INV);
        change(InventoryID.BANK);
        assertEquals(15, history().items.get(100).withdrawnUnits);
        assertFalse(history().items.containsKey(101));
    }

    @Test public void depositingWornEquipmentIsCounted() throws Exception
    {
        frame(0, 0, 1);
        frame(1, 0, 0);
        assertEquals(1, history().items.get(100).deposits);
        assertEquals(1, history().items.get(100).depositedUnits);
    }

    @Test public void reorderedSlotsDoNotCreateMovement() throws Exception
    {
        doReturn(container(new Item(100, 1), new Item(200, 2))).when(client).getItemContainer(InventoryID.BANK);
        doReturn(container()).when(client).getItemContainer(InventoryID.INV);
        change(InventoryID.BANK);
        doReturn(container(new Item(200, 2), new Item(100, 1))).when(client).getItemContainer(InventoryID.BANK);
        change(InventoryID.BANK);
        assertEquals(1, history().items.get(100).samples.size());
        assertEquals(0, history().items.get(100).withdrawals);
    }

    @Test public void reopeningReconcilesWithoutFabricatingWithdrawals() throws Exception
    {
        frame(20, 0, 0);
        when(bank.isHidden()).thenReturn(true);
        change(InventoryID.INV);
        when(bank.isHidden()).thenReturn(false);
        frame(5, 15, 0);
        assertEquals(5, history().items.get(100).quantity);
        assertEquals(0, history().items.get(100).withdrawals);
    }

    @Test public void accountSwitchPersistsOldHistoryAndLoadsOnlyTheNewAccount() throws Exception
    {
        frame(20, 0, 0);
        when(config.getRSProfileKey()).thenReturn("second-account");
        plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged("test-account", "second-account"));
        executor.submit(() -> {}).get(5, TimeUnit.SECONDS);
        assertTrue(history().items.isEmpty());
        BankHistory original = new HistoryStore(() -> Filepath.Unchecked.getRooted(folder.getRoot().toPath()), gson).load(HistoryStore.key("test-account"));
        assertEquals(20, original.items.get(100).quantity);
        assertEquals(HistoryStore.key("second-account"), read("storageKey"));
    }

    @Test public void disableFlushesAndStopsTracking() throws Exception
    {
        frame(20, 0, 0);
        plugin.shutDown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        frame(10, 10, 0);
        assertNull(history());
        assertEquals(20, new HistoryStore(() -> Filepath.Unchecked.getRooted(folder.getRoot().toPath()), gson)
            .load(HistoryStore.key("test-account")).items.get(100).quantity);
    }

    @Test public void quantitySnapshotsUseLongTotalsAndExcludeEmptySlots()
    {
        Map<Integer, TransferTracker.Stack> stacks = plugin.snapshot(container(
            new Item(-1, 0), new Item(100, 0), new Item(200, Integer.MAX_VALUE), new Item(200, 1)));
        assertEquals(1, stacks.size());
        assertEquals(2_147_483_648L, stacks.get(200).quantity);
    }

    @Test public void startupLoadsTheSidebarIconAndDisableRemovesIt() throws Exception
    {
        ClientToolbar toolbar = mock(ClientToolbar.class);
        inject("toolbar", toolbar);
        plugin.startUp();
        try
        {
            NavigationButton navigation = (NavigationButton) read("button");
            assertNotNull(navigation.getPanel());
            assertEquals(16, navigation.getIcon().getWidth());
            verify(toolbar).addNavigation(navigation);
            plugin.shutDown();
            verify(toolbar).removeNavigation(navigation);
        }
        finally
        {
            ExecutorService created = (ExecutorService) read("storage");
            created.shutdown();
            assertTrue(created.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    private void frame(int bankQuantity, int inventoryQuantity, int wornQuantity)
    {
        doReturn(container(new Item(100, bankQuantity))).when(client).getItemContainer(InventoryID.BANK);
        doReturn(container(new Item(100, inventoryQuantity))).when(client).getItemContainer(InventoryID.INV);
        doReturn(container(new Item(100, wornQuantity))).when(client).getItemContainer(InventoryID.WORN);
        change(InventoryID.BANK);
    }

    private void change(int id) { plugin.onItemContainerChanged(new ItemContainerChanged(id, client.getItemContainer(id))); }
    private BankHistory history() throws Exception { return (BankHistory) read("history"); }
    private Object read(String name) throws Exception
    { Field field = BankArchaeologistPlugin.class.getDeclaredField(name); field.setAccessible(true); return field.get(plugin); }
    private void inject(String name, Object value) throws Exception
    { Field field = BankArchaeologistPlugin.class.getDeclaredField(name); field.setAccessible(true); field.set(plugin, value); }
    private static ItemContainer container(Item... items)
    { ItemContainer container = mock(ItemContainer.class); when(container.getItems()).thenReturn(items); return container; }
    private static ItemComposition composition(int placeholder, int note, int linked)
    {
        ItemComposition item = mock(ItemComposition.class);
        when(item.getPlaceholderTemplateId()).thenReturn(placeholder);
        when(item.getNote()).thenReturn(note);
        when(item.getLinkedNoteId()).thenReturn(linked);
        when(item.getName()).thenReturn("Test item");
        return item;
    }
}
