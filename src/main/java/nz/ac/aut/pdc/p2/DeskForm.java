package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.math.BigDecimal;
import java.util.List;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.*;

/** Common, keyboard-accessible form controls for the local store workbench. */
class DeskForm extends JPanel {
    static final Color INK = new Color(28, 45, 56), MUTED = new Color(72, 92, 99),
            GREEN = new Color(0, 103, 82), PAPER = Color.WHITE, CANVAS = new Color(239, 244, 241),
            RULE = new Color(208, 220, 215), ERROR = new Color(151, 48, 36);
    final Desktop ui;

    DeskForm(Desktop ui, String en, String zh) {
        super(new BorderLayout(12, 12));
        this.ui = ui;
        setBackground(CANVAS);
        setBorder(new EmptyBorder(16, 20, 12, 20));
        JLabel title = ui.label(en, zh);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24f));
        title.setForeground(INK);
        add(title, BorderLayout.NORTH);
    }

    static <T extends JComponent> T named(T control, String name) {
        control.setName(name);
        return control;
    }
    static JPanel stack() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.PAGE_AXIS));
        panel.setOpaque(false);
        return panel;
    }
    static JPanel strip() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 4));
        panel.setOpaque(false);
        return panel;
    }
    static JPanel card(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(PAPER);
        panel.setBorder(new CompoundBorder(new LineBorder(RULE), new EmptyBorder(12, 14, 12, 14)));
        return panel;
    }
    static JTextField field(String id, int columns) {
        return named(new JTextField(columns), id);
    }
    JPanel entry(String en, String zh, JComponent control) {
        JPanel box = new JPanel(new BorderLayout(3, 3));
        box.setOpaque(false);
        JLabel label = ui.label(en, zh);
        label.setLabelFor(control);
        box.add(label, BorderLayout.NORTH);
        box.add(control, BorderLayout.CENTER);
        return box;
    }
    JButton action(String id, String en, String zh, Runnable handler) {
        return named(ui.button(en, zh, handler), id);
    }
    static void primary(JButton button) {
        button.setBackground(GREEN);
        button.setForeground(Color.WHITE);
        button.setOpaque(true);
        button.setFont(button.getFont().deriveFont(Font.BOLD));
        button.setBorder(new CompoundBorder(new LineBorder(GREEN), new EmptyBorder(8, 12, 8, 12)));
    }
    static void watch(JTextField field, Runnable action) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            public void changedUpdate(DocumentEvent e) { action.run(); }
            public void insertUpdate(DocumentEvent e) { action.run(); }
            public void removeUpdate(DocumentEvent e) { action.run(); }
        });
    }
    static String money(BigDecimal amount) {
        return amount == null ? "" : amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    /** Language changes update headers without replacing rows or the selected model row. */
    JTable table(String id, String[] english, String[] chinese) {
        DefaultTableModel model = new DefaultTableModel(english, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        JTable table = named(new JTable(model), id);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(29);
        table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        ui.language(() -> {
            for (int i = 0; i < english.length; i++)
                table.getColumnModel().getColumn(i).setHeaderValue(ui.t(english[i], chinese[i]));
            table.getTableHeader().repaint();
        });
        return table;
    }
    static void right(JTable table, int... columns) {
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer();
        renderer.setHorizontalAlignment(SwingConstants.RIGHT);
        for (int col : columns) table.getColumnModel().getColumn(col).setCellRenderer(renderer);
    }
    static void rows(JTable table, List<Object[]> rows) {
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        model.setRowCount(0);
        for (Object[] row : rows) model.addRow(row);
    }
    static void scrollContent(JPanel frame, JComponent component) {
        JScrollPane scroll = new JScrollPane(component);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        frame.add(scroll, BorderLayout.CENTER);
    }

    static String units(int amount, String unit, boolean chinese) {
        String shown=unit;
        if(!chinese && amount!=1)
            shown=switch(unit){case "piece","pack","unit","bag","bottle" -> unit+"s";case "box"->"boxes";default->unit;};
        return amount+" "+shown;
    }

    static int quantity(String text) {
        try {
            int value = Integer.parseInt(text.trim());
            if (value >= 1 && value <= 9999) return value;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("Enter a quantity from 1 to 9999. / 请输入 1 到 9999 的整数。");
    }
}
