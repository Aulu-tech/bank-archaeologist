package com.bankarchaeologist;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.PluginPanel;

final class BankArchaeologistPanel extends PluginPanel
{
    static final Color BACKGROUND = new Color(32, 32, 35);
    static final Color CARD = new Color(43, 42, 47);
    static final Color PINK = new Color(243, 172, 204);
    private static final Color TEXT = new Color(235, 231, 236);
    private static final Color MUTED = new Color(169, 164, 175);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm")
        .withZone(ZoneId.systemDefault());
    private static final int PAGE_SIZE = 20;
    private final ItemManager itemManager;
    private final JLabel status = label("Log in to see your bank history.", MUTED, 11);
    private final JLabel observed = label("", MUTED, 10);
    private final JLabel tracked = label("0", TEXT, 21);
    private final JLabel dusty = label("0", PINK, 21);
    private final JLabel value = label("0 GP", PINK, 19);
    private final JLabel oldest = label("-", TEXT, 19);
    private final JLabel dustCaption = label("Untouched for 90d", MUTED, 10);
    private final JTextField search = new JTextField();
    private final JComboBox<String> sort = new JComboBox<>(new String[]{"All items", "Dust collectors",
        "Most treasured", "Most withdrawn", "Recently moved"});
    private final JCheckBox archived = new JCheckBox("Include items no longer banked");
    private final JPanel rows = column();
    private final JPanel detail = column();
    private final JLabel pageLabel = label("", MUTED, 11);
    private final JButton previous = button("<");
    private final JButton next = button(">");
    private final JButton undoPreview = button("Undo preview");
    private final IntConsumer previewAction;
    private HistoryView view = new HistoryView(List.of(), "", 0, 0, 90);
    private int page;
    private Integer selected;

    BankArchaeologistPanel(ItemManager itemManager)
    { this(itemManager, () -> {}, item -> {}, () -> {}); }

    BankArchaeologistPanel(ItemManager itemManager, Runnable resetAction, IntConsumer previewAction, Runnable undoAction)
    {
        this.itemManager = itemManager;
        this.previewAction = previewAction;
        setBackground(BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(12, 10, 12, 10));
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        JPanel heading = new JPanel(new BorderLayout(8, 0));
        heading.setOpaque(false);
        JLabel mark = label("BA", PINK, 25);
        mark.setFont(mark.getFont().deriveFont(Font.BOLD));
        heading.add(mark, BorderLayout.WEST);
        JPanel titles = column();
        titles.add(label("Bank Archaeologist", TEXT, 14));
        heading.add(titles, BorderLayout.CENTER);
        addBlock(heading);
        status.setToolTipText("History starts when this plugin first observes an item. Earlier ownership cannot be recovered.");
        addBlock(status);
        undoPreview.setVisible(false);
        undoPreview.addActionListener(e -> undoAction.run());
        addBlock(undoPreview);

        JPanel stats = new JPanel(new GridLayout(2, 2, 7, 7));
        stats.setOpaque(false);
        stats.add(stat(label("Tracked items", MUTED, 10), tracked));
        stats.add(stat(dustCaption, dusty));
        stats.add(stat(label("Untouched value", MUTED, 10), value));
        stats.add(stat(label("Oldest record", MUTED, 10), oldest));
        addBlock(stats);
        addBlock(observed);

        search.setToolTipText("Search your recorded items");
        search.putClientProperty("JTextField.placeholderText", "Search items...");
        search.setBackground(CARD);
        search.setForeground(TEXT);
        search.setCaretColor(PINK);
        search.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(76, 66, 77)),
            BorderFactory.createEmptyBorder(6, 7, 6, 7)));
        JPanel searchBox = new JPanel(new BorderLayout(0, 4));
        searchBox.setOpaque(false);
        searchBox.add(label("Search items", MUTED, 11), BorderLayout.NORTH);
        searchBox.add(search, BorderLayout.CENTER);
        addBlock(searchBox);
        sort.setBackground(CARD);
        sort.setForeground(TEXT);
        addBlock(sort);
        archived.setOpaque(false);
        archived.setForeground(MUTED);
        archived.setFont(archived.getFont().deriveFont(10f));
        addBlock(archived);
        addBlock(detail);
        addBlock(rows);
        JPanel paging = new JPanel(new FlowLayout(FlowLayout.CENTER, 9, 0));
        paging.setOpaque(false);
        paging.add(previous);
        paging.add(pageLabel);
        paging.add(next);
        addBlock(paging);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4));
        controls.setOpaque(false);
        JButton reset = button("Reset history...");
        reset.addActionListener(e -> resetAction.run());
        controls.add(reset);
        addBlock(controls);

        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { filterChanged(); }
            public void removeUpdate(DocumentEvent e) { filterChanged(); }
            public void changedUpdate(DocumentEvent e) { filterChanged(); }
        });
        sort.addActionListener(e -> filterChanged());
        archived.addActionListener(e -> filterChanged());
        previous.addActionListener(e -> { page--; renderRows(); });
        next.addActionListener(e -> { page++; renderRows(); });
        renderRows();
    }

    void update(HistoryView nextView)
    {
        view = nextView;
        undoPreview.setVisible(view.previewItem != null);
        // Swing HTML wraps long status/error messages inside the narrow sidebar.
        status.setText("<html>" + escape(view.status) + "</html>");
        tracked.setText(number(view.items.size()));
        List<HistoryView.Item> dust = view.items.stream().filter(item -> item.dusty(view.now, view.dustDays))
            .collect(Collectors.toList());
        dusty.setText(number(dust.size()));
        dustCaption.setText("Untouched for " + view.dustDays + "d");
        long total = 0;
        boolean unpriced = false;
        for (HistoryView.Item item : dust)
        {
            if (item.price <= 0) { unpriced = true; }
            total = saturatingAdd(total, item.price, item.quantity);
        }
        value.setText((unpriced ? "~" : "") + compact(total) + " GP");
        value.setToolTipText("Estimated current GE value of untouched stacks. Unpriced items contribute zero.");
        long first = view.items.stream().mapToLong(item -> item.firstSeen).min().orElse(0);
        oldest.setText(first == 0 ? "-" : days(view.now, first) + " days");
        observed.setText(view.observed == 0 ? "No bank recorded yet" : "Last seen: " + date(view.observed));
        renderRows();
        renderDetail();
    }

    private void filterChanged() { page = 0; renderRows(); }

    private void renderRows()
    {
        String query = search.getText().trim().toLowerCase(Locale.ROOT);
        int mode = sort.getSelectedIndex();
        List<HistoryView.Item> filtered = view.items.stream()
            .filter(item -> archived.isSelected() || item.quantity > 0)
            .filter(item -> item.name.toLowerCase(Locale.ROOT).contains(query))
            .filter(item -> mode != 1 || item.dusty(view.now, view.dustDays))
            .filter(item -> mode != 2 || item.quantity > 0)
            .filter(item -> mode != 3 || item.withdrawals > 0)
            .collect(Collectors.toCollection(ArrayList::new));
        Comparator<HistoryView.Item> comparator = mode == 1 ? Comparator.comparingLong(item -> item.lastChanged)
            : mode == 2 ? Comparator.comparingLong(item -> item.bankSince)
            : mode == 3 ? Comparator.<HistoryView.Item>comparingLong(item -> item.withdrawals).reversed()
            : mode == 4 ? Comparator.<HistoryView.Item>comparingLong(item -> item.lastChanged).reversed()
            : Comparator.comparing(item -> item.name.toLowerCase(Locale.ROOT));
        filtered.sort(comparator.thenComparingInt(item -> item.id));
        int pages = Math.max(1, (filtered.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(page, pages - 1));
        rows.removeAll();
        if (filtered.isEmpty())
        {
            String message = view.items.isEmpty() ? "Open your bank to start tracking."
                : mode == 1 ? "<html>No dust collectors yet.<br>Items appear after " + view.dustDays
                    + " days without<br>an observed quantity change.</html>"
                : "No matching items.";
            rows.add(label(message, MUTED, 11));
        }
        for (int i = page * PAGE_SIZE; i < Math.min(filtered.size(), (page + 1) * PAGE_SIZE); i++)
        {
            HistoryView.Item item = filtered.get(i);
            JPanel row = new JPanel(new BorderLayout(7, 0));
            row.setBackground(CARD);
            row.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 2, 0, 0,
                isSelected(selected, item.id) ? PINK : CARD), BorderFactory.createEmptyBorder(7, 6, 7, 6)));
            JLabel sprite = new JLabel();
            sprite.setPreferredSize(new Dimension(32, 32));
            if (itemManager != null) { itemManager.getImage(item.id).addTo(sprite); }
            else { sprite.setText("•"); sprite.setForeground(PINK); sprite.setHorizontalAlignment(JLabel.CENTER); }
            row.add(sprite, BorderLayout.WEST);
            JPanel text = column();
            JLabel name = label(item.name, TEXT, 12);
            name.setToolTipText(item.name);
            text.add(name);
            String note = mode == 1 ? "Untouched " + days(view.now, item.lastChanged) + " days"
                : mode == 2 ? "Bank stay: " + days(view.now, item.bankSince) + " days"
                : mode == 3 ? number(item.withdrawals) + " withdrawals"
                : "Tracked " + days(view.now, item.firstSeen) + "d · " + compact(item.quantity) + " banked";
            text.add(label(note, MUTED, 10));
            row.add(text, BorderLayout.CENTER);
            MouseAdapter click = new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e)
                { selected = item.id; renderDetail(); renderRows(); }
            };
            row.addMouseListener(click);
            name.addMouseListener(click);
            text.addMouseListener(click);
            sprite.addMouseListener(click);
            row.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            row.setAlignmentX(LEFT_ALIGNMENT);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
            rows.add(row);
            rows.add(Box.createVerticalStrut(5));
        }
        pageLabel.setText((page + 1) + " / " + pages + " · " + filtered.size() + " items");
        previous.setEnabled(page > 0);
        next.setEnabled(page + 1 < pages);
        revalidate();
        repaint();
    }

    void selectItem(int id) { selected = id; renderDetail(); }

    private void renderDetail()
    {
        detail.removeAll();
        HistoryView.Item item = view.items.stream().filter(i -> isSelected(selected, i.id)).findFirst().orElse(null);
        if (item == null) { detail.setVisible(false); return; }
        detail.setVisible(true);
        detail.setOpaque(true);
        detail.setBackground(CARD);
        detail.setBorder(BorderFactory.createEmptyBorder(10, 9, 10, 9));
        JPanel title = new JPanel(new BorderLayout());
        title.setOpaque(false);
        title.add(label(item.name, PINK, 13), BorderLayout.CENTER);
        JButton close = button("×");
        close.addActionListener(e -> { selected = null; renderDetail(); renderRows(); });
        title.add(close, BorderLayout.EAST);
        detail.add(title);
        detail.add(Box.createVerticalStrut(7));
        detail.add(label(number(item.quantity) + " in bank", TEXT, 13));
        detailLine("First tracked", date(item.firstSeen));
        detailLine("Recorded bank stay", item.bankSince == 0 ? "Not currently banked" : date(item.bankSince));
        detailLine("Last withdrawn", date(item.lastWithdrawn));
        detailLine("Last deposited", date(item.lastDeposited));
        detailLine("Last quantity change seen", date(item.lastChanged));
        detailLine("Withdrawals", number(item.withdrawals) + " · " + number(item.withdrawnUnits) + " items");
        detailLine("Deposits", number(item.deposits) + " · " + number(item.depositedUnits) + " items");
        detail.add(Box.createVerticalStrut(8));
        detail.add(label("Bank quantity", PINK, 11));
        detail.add(new QuantityChart(item.samples));
        if (view.screenshotTools && item.quantity > 0)
        {
            JButton preview = button("Preview 730 days old");
            preview.setToolTipText("Use older dates in the sidebar and bank tooltip for a screenshot. Saved history stays unchanged.");
            preview.addActionListener(e -> previewAction.accept(item.id));
            detail.add(preview);
        }
        revalidate();
        repaint();
    }

    private void detailLine(String caption, String text)
    {
        detail.add(Box.createVerticalStrut(5));
        detail.add(label(caption, MUTED, 10));
        detail.add(label(text, TEXT, 11));
    }

    private void addBlock(javax.swing.JComponent component)
    {
        component.setAlignmentX(LEFT_ALIGNMENT);
        add(component);
        add(Box.createVerticalStrut(10));
    }

    private static JPanel stat(JLabel caption, JLabel figure)
    {
        JPanel panel = column();
        panel.setOpaque(true);
        panel.setBackground(CARD);
        panel.setBorder(BorderFactory.createEmptyBorder(9, 7, 9, 7));
        panel.add(caption);
        panel.add(Box.createVerticalStrut(6));
        panel.add(figure);
        return panel;
    }

    private static JPanel column()
    {
        JPanel panel = new JPanel() {
            @Override protected void addImpl(java.awt.Component component, Object constraints, int index)
            {
                if (component instanceof javax.swing.JComponent)
                { ((javax.swing.JComponent) component).setAlignmentX(LEFT_ALIGNMENT); }
                super.addImpl(component, constraints, index);
            }
        };
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    private static JLabel label(String text, Color color, int size)
    {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, size));
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    private static JButton button(String text)
    {
        JButton button = new JButton(text);
        button.setBackground(CARD);
        button.setForeground(PINK);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        return button;
    }

    private static boolean isSelected(Integer a, int b) { return a != null && a == b; }
    static long days(long now, long then) { return Math.max(0, now - then) / BankHistory.DAY; }
    static String date(long time) { return time == 0 ? "Not recorded" : DATE.format(Instant.ofEpochMilli(time)); }
    static String number(long value) { return NumberFormat.getIntegerInstance(Locale.ENGLISH).format(value); }
    static String compact(long value)
    {
        if (value >= 1_000_000_000) { return String.format(Locale.ENGLISH, "%.1fB", value / 1_000_000_000d); }
        if (value >= 1_000_000) { return String.format(Locale.ENGLISH, "%.1fM", value / 1_000_000d); }
        if (value >= 10_000) { return String.format(Locale.ENGLISH, "%.0fK", value / 1000d); }
        return number(value);
    }
    private static String escape(String text)
    { return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    static long saturatingAdd(long total, long price, long quantity)
    {
        try { return Math.addExact(total, Math.multiplyExact(Math.max(0, price), quantity)); }
        catch (ArithmeticException e) { return Long.MAX_VALUE; }
    }

    private static final class QuantityChart extends JPanel
    {
        private final List<BankHistory.Sample> samples;
        QuantityChart(List<BankHistory.Sample> samples)
        {
            this.samples = samples;
            setOpaque(false);
            setPreferredSize(new Dimension(200, 105));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 105));
            setToolTipText("Recorded stack sizes over time. Recent changes are kept individually; older changes are grouped by day.");
        }

        @Override protected void paintComponent(Graphics graphics)
        {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth() - 8;
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
            if (samples.isEmpty()) { g.setColor(MUTED); g.drawString("No quantities recorded yet", 3, 40); g.dispose(); return; }
            long max = Math.max(1, samples.stream().mapToLong(s -> s.quantity).max().orElse(1));
            long first = samples.get(0).time;
            long span = Math.max(1, samples.get(samples.size() - 1).time - first);
            g.setColor(MUTED);
            g.drawString(compact(max), 3, 13);
            g.setColor(new Color(67, 62, 72));
            g.drawLine(4, 80, w, 80);
            g.drawLine(4, 24, w, 24);
            g.setColor(PINK);
            g.setStroke(new BasicStroke(2f));
            int lastX = 4, lastY = 80 - (int) (56d * samples.get(0).quantity / max);
            for (BankHistory.Sample sample : samples)
            {
                int x = 4 + (int) ((w - 4d) * (sample.time - first) / span);
                int y = 80 - (int) (56d * sample.quantity / max);
                g.drawLine(lastX, lastY, x, lastY);
                g.drawLine(x, lastY, x, y);
                lastX = x;
                lastY = y;
            }
            g.fillOval(lastX - 3, lastY - 3, 6, 6);
            g.setColor(MUTED);
            DateTimeFormatter shortDate = DateTimeFormatter.ofPattern("dd MMM").withZone(ZoneId.systemDefault());
            g.drawString(shortDate.format(Instant.ofEpochMilli(first)), 3, 98);
            String end = shortDate.format(Instant.ofEpochMilli(samples.get(samples.size() - 1).time));
            g.drawString(end, Math.max(3, w - g.getFontMetrics().stringWidth(end)), 98);
            g.dispose();
        }
    }
}
