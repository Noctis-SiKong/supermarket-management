package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.swing.*;

/** Editable numbers stay copyable; opening the list rereads only the current operator’s permitted clues. */
final class DocumentPicker extends JComboBox<String> {
    private final Desktop ui;
    private final Map<String,DocumentChoice> choices = new LinkedHashMap<>();
    private Supplier<List<DocumentChoice>> source;

    DocumentPicker(Desktop ui, String name, int width) {
        this.ui = ui;
        setName(name);
        setPrototypeDisplayValue("RCV-000000");
        setPreferredSize(new Dimension(width, getPreferredSize().height));
        setMaximumRowCount(5);
        var normal = new DefaultListCellRenderer();
        setRenderer((list, value, index, selected, focus) -> {
            var item = choices.get(value);
            if (index < 0 || item == null)
                return normal.getListCellRendererComponent(list, value, index, selected, focus);
            var text = new JTextArea(ui.t(item.english(), item.chinese()) + "\n" + item.caption(ui) + "\n" + value);
            text.setFont(list.getFont());
            text.setLineWrap(true);
            text.setWrapStyleWord(true);
            text.setBorder(BorderFactory.createEmptyBorder(5,8,5,8));
            text.setForeground(selected ? list.getSelectionForeground() : list.getForeground());
            text.setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            // Account for the vertical scrollbar of a full popup; also wrap unbroken long names.
            text.setSize(Math.max(80, getWidth() - 32), Short.MAX_VALUE);
            return text;
        });
    }

    void source(Supplier<List<DocumentChoice>> source) { this.source = source; }

    void replace(List<DocumentChoice> data) {
        choices.clear();
        var model = new DefaultComboBoxModel<String>();
        for (var row : data) {
            String number = ui.number(row.id());
            choices.put(number, row);
            model.addElement(number);
        }
        setModel(model);
    }

    @Override public void setPopupVisible(boolean visible) {
        if (visible && source != null) {
            Object current = isEditable() ? getEditor().getItem() : getSelectedItem();
            DocumentChoice previous=choices.get(current);
            try {
                replace(source.get());
                if(previous!=null && choices.containsKey(ui.number(previous.id())))setSelectedItem(ui.number(previous.id()));
                else if (current != null && (isEditable() || choices.containsKey(current))) setSelectedItem(current);
            } catch (RuntimeException failure) {
                replace(List.of());
                if (isEditable()) getEditor().setItem(current);
                ui.error(failure);
                return;
            }
        }
        super.setPopupVisible(visible);
    }
}
