package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.math.BigDecimal;
import java.util.List;
import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.table.DefaultTableCellRenderer;

/** The catalog stays in place while the operator opens or cancels a product edit. */
final class ProductPage extends DeskForm {
    private final JTextField search = field("product.search", 15);
    private final JTextField barcode = field("product.barcode", 14), name = field("product.name", 22),
            unit = field("product.unit", 7), price = field("product.price", 8), zero = field("product.zeroNote", 20);
    private final JTextField enName = field("product.enName", 18), enUnit = field("product.enUnit", 8),
            zhName = field("product.zhName", 18), zhUnit = field("product.zhUnit", 8);
    private final List<JTextField> inputs = List.of(barcode, name, unit, price, zero, enName, enUnit, zhName, zhUnit);
    private final JComboBox<Inventory.Category> category=named(new JComboBox<>(),"product.category");
    private String originalCategory="";
    private final CardLayout layout = new CardLayout();
    private final JPanel pages = new JPanel(layout);
    private final JTable products;
    private final JScrollPane results;
    private final JPanel translations;
    private final JScrollPane editor;
    private final ProductNameCells names;
    private String filter = "";
    private List<String> originalInputs = List.of();
    private boolean editing;
    private long expectedVersion;

    ProductPage(Desktop ui) {
        super(ui, "Product catalog", "商品目录");
        String[] english = {"Barcode", "Product", "Unit", "Price", "Warehouse W", "Shelf S"};
        String[] chinese = {"条码", "商品", "单位", "售价", "在仓 W", "在架 S"};
        products = table("product.results", english, chinese);
        products.setIntercellSpacing(new Dimension(0, products.getRowMargin()));
        Dimension originalHeaderSize = products.getTableHeader().getPreferredSize();
        products.getTableHeader().setDefaultRenderer(new CatalogCell());
        products.getTableHeader().setPreferredSize(originalHeaderSize);
        products.setDefaultRenderer(Object.class, new CatalogCell());
        names = new ProductNameCells(products, 1);
        int[] widths = {145, 310, 70, 80, 110, 90};
        FontMetrics heading = products.getTableHeader().getFontMetrics(products.getTableHeader().getFont());
        FontMetrics valueFont = products.getFontMetrics(products.getFont());
        for (int i = 0; i < widths.length; i++) {
            var column = products.getColumnModel().getColumn(i);
            column.setPreferredWidth(widths[i]);
            int minimum = Math.max(heading.stringWidth(english[i]), heading.stringWidth(chinese[i]));
            if (i == 0) minimum = Math.max(minimum, valueFont.stringWidth("00000000000000"));
            if (i == 3) minimum = Math.max(minimum, valueFont.stringWidth("999999.99"));
            column.setMinWidth(minimum + ProductNameCells.PAD * 2 + 2);
        }
        results = new JScrollPane(products);
        JPanel browse = new JPanel(new BorderLayout());
        browse.setOpaque(false);
        JPanel tools = strip();
        tools.add(entry("Brand, product or barcode", "品牌、品名或条码", search));
        tools.add(action("product.find", "Find products", "查找商品", this::find));
        tools.add(action("product.load", "View current values", "查看当前值", this::load));
        tools.add(action("product.new", "Add product", "新增商品", this::newProduct));
        tools.add(action("product.categories","Categories","商品大类",()->CategoryChoices.maintain(this,ui)));
        tools.add(action("product.movements", "Product movements", "商品流水", () -> ui.showMovements(selectedBarcode())));
        tools.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { tools.revalidate(); }
        });
        browse.add(tools, BorderLayout.NORTH);
        browse.add(results, BorderLayout.CENTER);

        InventoryFormBody form = new InventoryFormBody();
        JPanel navigation = strip();
        navigation.add(action("product.back", "Back to list", "返回列表", this::cancel));
        form.add(navigation);
        form.fields.add(entry("Barcode", "条码", barcode));
        form.fields.add(entry("Brand and product name", "品牌及品名", name));
        form.fields.add(entry("Original package unit", "包装单位原文", unit));
        form.fields.add(entry("Selling price (CNY)", "售价（元）", price));
        CategoryChoices.configure(category,ui,"Unclassified","未归类");
        form.fields.add(entry("Category","商品大类",category));
        form.fields.add(entry("Zero-price explanation", "零价说明", zero));
        form.add(form.fields);
        translations = form.fieldCard();
        translations.add(entry("English brand and product name", "英文品牌及品名", enName));
        translations.add(entry("English unit", "英文包装单位", enUnit));
        translations.add(entry("Chinese brand and product name", "中文品牌及品名", zhName));
        translations.add(entry("Chinese unit", "中文包装单位", zhUnit));
        JPanel options = strip();
        options.add(action("product.translations", "Name and unit translations", "商品名与单位译名", () -> {
            translations.setVisible(!translations.isVisible());
            form.revalidate();
        }));
        form.add(options);
        form.add(translations);
        JPanel actions = strip();
        actions.add(action("product.save", "Save product", "保存商品", this::save));
        actions.add(action("product.cancel", "Cancel edit", "取消编辑", this::cancel));
        form.add(actions);
        editor = new JScrollPane(form);
        editor.setBorder(BorderFactory.createEmptyBorder());
        editor.getVerticalScrollBar().setUnitIncrement(20);
        pages.setOpaque(false);
        pages.add(browse, "browse");
        pages.add(editor, "edit");
        add(pages, BorderLayout.CENTER);
        ui.language(() -> { updateTitle(); category.repaint(); refreshRows(true); });
    }

    private static final class CatalogCell extends DefaultTableCellRenderer {
        private final Border padding = BorderFactory.createEmptyBorder(0, ProductNameCells.PAD, 0, ProductNameCells.PAD);

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                boolean focused, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            setBorder(padding);
            setHorizontalAlignment(column < 3 ? LEFT : RIGHT);
            if (row == -1) {
                var header = table.getTableHeader();
                setFont(header.getFont());
                setForeground(header.getForeground());
                setBackground(header.getBackground());
            }
            return this;
        }
    }

    private String selectedBarcode() {
        int row = products.getSelectedRow();
        if (row < 0) throw new IllegalArgumentException("Select a product / 请选择商品");
        return products.getValueAt(row, 0).toString();
    }

    private void find() {
        String query = search.getText();
        boolean same = query.equals(filter);
        filter = query;
        refreshRows(same);
    }

    private void refreshRows(boolean keepPosition) {
        int selected = products.getSelectedRow();
        String selection = keepPosition && selected >= 0 ? selectedBarcode() : null;
        JViewport viewport = results.getViewport();
        Point position = keepPosition ? viewport.getViewPosition() : new Point();
        int topRow = products.rowAtPoint(position);
        String topBarcode = keepPosition && topRow >= 0 ? products.getValueAt(topRow, 0).toString() : null;
        int offset = topRow >= 0 ? position.y - products.getCellRect(topRow, 0, true).y : 0;
        rows(products, ui.inventory.products(ui.session(), filter).stream()
                .map(p -> new Object[]{p.barcode(), p.displayName(ui.isChinese()), p.displayUnit(ui.isChinese()),
                        money(p.price()), p.warehouse(), p.shelf()}).toList());
        names.sizeRows();
        for (int row = 0; row < products.getRowCount(); row++) {
            Object code = products.getValueAt(row, 0);
            if (code.equals(selection)) products.setRowSelectionInterval(row, row);
            if (code.equals(topBarcode)) position.y = products.getCellRect(row, 0, true).y + Math.min(offset, products.getRowHeight(row) - 1);
        }
        viewport.setViewPosition(position);
    }

    private void newProduct() {
        inputs.forEach(field -> field.setText(""));
        openEditor(0,null);
    }

    private void load() {
        String code = selectedBarcode();
        var product = ui.inventory.products(ui.session(), code).stream().filter(p -> code.equals(p.barcode()))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Select a product / 请选择商品"));
        barcode.setText(product.barcode()); name.setText(product.name()); unit.setText(product.unit());
        price.setText(money(product.price())); zero.setText(product.zeroNote());
        enName.setText(product.enName()); enUnit.setText(product.enUnit());
        zhName.setText(product.zhName()); zhUnit.setText(product.zhUnit());
        openEditor(product.version(),product.categoryId());
    }

    private void openEditor(long version,String categoryId) {
        editing = true;
        expectedVersion = version;
        originalInputs = inputs.stream().map(JTextField::getText).toList();
        CategoryChoices.refresh(category,ui,categoryId);
        originalCategory=CategoryChoices.id(category);
        barcode.setEditable(version == 0);
        translations.setVisible(false);
        updateTitle();
        layout.show(pages, "edit");
        editor.getViewport().setViewPosition(new Point());
        (version == 0 ? barcode : name).requestFocusInWindow();
    }

    private void updateTitle() {
        if (!editing) pageTitle.setText(ui.t("Product catalog", "商品目录"));
        else if (expectedVersion == 0) pageTitle.setText(ui.t("Add product", "新增商品"));
        else pageTitle.setText(ui.t("Product details", "商品详情"));
    }

    private void cancel() {
        if ((!originalInputs.equals(inputs.stream().map(JTextField::getText).toList()) || !originalCategory.equals(CategoryChoices.id(category)))
                && !ui.confirm("Discard unsaved changes?", "放弃未保存的修改？")) return;
        browse();
    }

    private void browse() {
        editing = false;
        updateTitle();
        layout.show(pages, "browse");
        products.requestFocusInWindow();
    }

    private void save() {
        BigDecimal amount;
        try { amount = new BigDecimal(price.getText().trim()); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Enter a valid price / 请输入有效售价"); }
        var product = new Inventory.ProductEdit(barcode.getText().trim(), name.getText(), unit.getText(), amount,
                zero.getText(), expectedVersion, enName.getText(), enUnit.getText(), zhName.getText(), zhUnit.getText());
        ui.inventory.saveProduct(ui.session(), Store.key(), product,CategoryChoices.id(category));
        browse();
        refreshRows(true);
        ui.message("Product saved · " + product.barcode(), "商品已保存 · " + product.barcode());
    }
}
