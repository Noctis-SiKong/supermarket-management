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
    static final Color INK = new Color(0x182C29), MUTED = new Color(0x526963),
            GREEN = new Color(0x086550), PAPER = Color.WHITE, CANVAS = new Color(0xF3F6F4),
            RULE = new Color(0xDCE5E1), MINT = new Color(0xE0F1E9), ERROR = new Color(0xA5332E);
    final Desktop ui;
    final JLabel pageTitle;

    DeskForm(Desktop ui, String en, String zh) {
        super(new BorderLayout(12, 12));
        this.ui = ui;
        setBackground(CANVAS);
        setBorder(new EmptyBorder(20, 24, 16, 24));
        pageTitle = ui.label(en, zh);
        pageTitle.setFont(pageTitle.getFont().deriveFont(Font.BOLD, 28f));
        pageTitle.setForeground(INK);
        add(pageTitle, BorderLayout.NORTH);
    }

    static <T extends JComponent> T named(T control, String name) {
        control.setName(name);
        return control;
    }
    static JPanel stack() {
        JPanel panel = new JPanel() {
            @Override protected void addImpl(Component child, Object constraints, int index) {
                if (child instanceof JComponent section) section.setAlignmentX(LEFT_ALIGNMENT);
                super.addImpl(child, constraints, index);
            }
        };
        panel.setLayout(new BoxLayout(panel, BoxLayout.PAGE_AXIS));
        panel.setOpaque(false);
        return panel;
    }
    static JPanel strip() {
        return new FormRow();
    }
    static JPanel card(LayoutManager layout) {
        JPanel panel = new JPanel(layout) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D ink=(Graphics2D)g.create();
                try {
                    ink.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                    ink.setColor(getBackground());
                    ink.fillRoundRect(0,0,getWidth()-1,getHeight()-1,22,22);
                    ink.setColor(RULE);
                    ink.drawRoundRect(0,0,getWidth()-1,getHeight()-1,22,22);
                } finally { ink.dispose(); }
            }
        };
        panel.setOpaque(false);
        panel.setBackground(PAPER);
        panel.setBorder(new EmptyBorder(15, 18, 15, 18));
        return panel;
    }
    static JTextField field(String id, int columns) {
        return named(new JTextField(columns), id);
    }
    JLabel entryLabel(String en, String zh, JComponent control) {
        JLabel label = ui.label(en, zh);
        label.setForeground(MUTED);
        label.setFont(label.getFont().deriveFont(Font.PLAIN,13f));
        label.setLabelFor(control);
        return label;
    }
    JPanel entry(String en, String zh, JComponent control) {
        JPanel box = new JPanel(new BorderLayout(3, 3));
        box.setOpaque(false);
        JLabel label=entryLabel(en, zh, control);
        box.add(label, BorderLayout.NORTH);
        box.putClientProperty("fieldLabel",label);
        box.add(control, BorderLayout.CENTER);
        return box;
    }
    JButton action(String id, String en, String zh, Runnable handler) {
        return named(ui.button(en, zh, handler), id);
    }
    static void primary(JButton button) {
        primary(button, 2);
    }
    static void primary(JButton button, int focusWidth) {
        button.setBackground(GREEN);
        button.setForeground(Color.WHITE);
        button.putClientProperty("FlatLaf.style","arc: 18; borderWidth: 0; focusWidth: "+focusWidth+"; hoverBackground: #075640; pressedBackground: #084634");
        button.setMargin(new Insets(8,16,8,16));
        button.setFont(button.getFont().deriveFont(Font.BOLD));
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
        return table(id,english,chinese,false);
    }
    JTable documentTable(String id, String[] english, String[] chinese) {
        return table(id,english,chinese,true);
    }
    private JTable table(String id,String[] english,String[] chinese,boolean fullHeadings) {
        DefaultTableModel model = new DefaultTableModel(english, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        JTable table = named(fullHeadings?new DocumentTable(model):new JTable(model),id);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(33);
        table.setShowGrid(false);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        ui.language(() -> {
            for (int i = 0; i < english.length; i++)
                table.getColumnModel().getColumn(i).setHeaderValue(ui.t(english[i], chinese[i]));
            if(table instanceof DocumentTable documents)documents.fitHeadings();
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
