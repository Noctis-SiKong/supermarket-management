package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.*;

/** A single row of work areas, with one module selector when the signed-in header is narrower. */
final class WorkspaceNavigation extends JPanel {
    private final JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 3, 0));
    private final JComboBox<String> selector = DeskForm.named(new JComboBox<>(), "nav.modules");
    private final CardLayout layout = new CardLayout();
    private final JPanel compact = new JPanel(new BorderLayout());
    private boolean syncing;

    WorkspaceNavigation(Desktop ui, Map<String,JButton> modules, Consumer<String> open) {
        setOpaque(false);
        setLayout(layout);
        buttons.setOpaque(false);
        compact.setOpaque(false);
        modules.forEach((id, button) -> {buttons.add(button); selector.addItem(id);});
        selector.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int row,boolean selected,boolean focus) {
                super.getListCellRendererComponent(list,value,row,selected,focus);
                JButton button = modules.get(value);
                setText(button == null ? "" : button.getText());
                return this;
            }
        });
        selector.addActionListener(e -> {
            if (!syncing && selector.getSelectedItem() instanceof String id) open.accept(id);
        });
        compact.add(selector, BorderLayout.CENTER);
        var wide = new JPanel(new GridBagLayout());
        wide.setOpaque(false);
        var position = new GridBagConstraints();
        position.weightx = 1;
        position.anchor = GridBagConstraints.LINE_START;
        wide.add(buttons, position);
        add(wide,"buttons");
        add(compact,"selector");
        ui.language(() -> {
            selector.getAccessibleContext().setAccessibleName(ui.t("Work area","切换业务模块"));
            selector.setToolTipText(ui.t("Switch work area","切换业务模块"));
            revalidate();
            repaint();
        });
    }

    void select(String id) {
        syncing = true;
        try {selector.setSelectedItem(id);}
        finally {syncing = false;}
    }

    @Override public void doLayout() {
        layout.show(this, getWidth() >= buttons.getPreferredSize().width ? "buttons" : "selector");
        super.doLayout();
    }
}
