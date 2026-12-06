package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Delivered Swing entry point. The frame owns display state; only services touch the database. */
public final class Desktop extends JFrame {
    private static final java.util.regex.Pattern INTERNAL_TEXT = java.util.regex.Pattern.compile(
            "(?is)\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b"
            + "|\\{\\s*\"[A-Za-z_][\\w.]*\"\\s*:|\\b(?:SQLSTATE|SQLException|COMMIT_ORDINAL|REQUEST_KEY|CANONICAL_INPUT|OP_INTENT|OP_RESULT|DETAIL_SNAPSHOT|AMOUNT_SIGNED)\\b"
            + "|\\bSELECT\\s+.{1,80}?\\s+FROM\\s+|\\b(?:java\\.sql|org\\.apache\\.derby)\\.");
    static boolean technical(String text) { return text!=null && INTERNAL_TEXT.matcher(text).find(); }
    private static void recordFailure(Path database, Throwable problem) {
        Path log=database.toAbsolutePath().resolveSibling("desktop-errors.log");
        try (var writer=new java.io.PrintWriter(java.nio.file.Files.newBufferedWriter(log,
                java.nio.charset.StandardCharsets.UTF_8,java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND))){
            writer.println(java.time.Instant.now());problem.printStackTrace(writer);
        } catch (java.io.IOException unavailable) { problem.printStackTrace(System.err); }
    }
    private final Store store;
    private Store.Session session;
    private Store.Actor actor;
    final Sales sales;
    final AfterSale after;
    final Inventory inventory;
    final Finance finance;
    final History history;
    private boolean chinese;
    private final List<Runnable> translations = new ArrayList<>();
    private final Map<String, JButton> navigation = new LinkedHashMap<>();
    private final CardLayout pages = new CardLayout();
    private JPanel deck;
    private InventoryPanel inventoryPage;
    private CheckoutPage checkout;
    private AfterSalePage afterPage;
    private HistoryPage historyPage;
    private RecoveryPage recoveryPage;
    private final JLabel status = new JLabel(" ");
    private String noticeEn = " ", noticeZh = " ";
    private String currentPage;
    private final java.util.Set<String> unresolved = new java.util.HashSet<>();

    public static void main(String[] args) {
        Path path = Path.of("data", "p2-store");
        if (args.length == 2 && args[0].equals("--db")) path = Path.of(args[1]);
        else if (args.length != 0) throw new IllegalArgumentException("Usage: java -jar supermarket.jar [--db DIRECTORY]");
        final Path chosen = path.toAbsolutePath().normalize();
        try {
            Store store = Store.open(chosen);
            SwingUtilities.invokeLater(() -> {
                installTheme();
                Desktop frame = new Desktop(store);
                frame.setVisible(true);
            });
        } catch (Exception error) {
            recordFailure(chosen,error);
            String message = "Unable to open this store. Its files have been kept for recovery.\n无法打开此门店，已保留文件供恢复。\n" + chosen;
            System.err.println(message);
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null, message, "Supermarket", JOptionPane.ERROR_MESSAGE));
        }
    }

    private static void installTheme() {
        Font font = new Font("Microsoft YaHei UI", Font.PLAIN, 14);
        for (Object key : List.copyOf(UIManager.getDefaults().keySet())) {
            if (UIManager.get(key) instanceof Font)
                UIManager.put(key, new javax.swing.plaf.FontUIResource(font));
        }
        UIManager.put("Table.background", Color.WHITE);
        UIManager.put("Table.selectionBackground", new Color(209, 235, 226));
        UIManager.put("Table.selectionForeground", DeskForm.INK);
        UIManager.put("Table.gridColor", DeskForm.RULE);
        UIManager.put("TextField.margin", new Insets(4, 6, 4, 6));
        UIManager.put("Button.margin", new Insets(5, 10, 5, 10));
    }

    Desktop(Store store) {
        this.store = store;
        this.sales = new Sales(store);
        this.after = new AfterSale(store);
        this.inventory = new Inventory(store);
        this.finance = new Finance(store);
        this.history = new History(store);
        setName("supermarket");
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { closeApplication(); }
        });
        setSize(1160, 780);
        setMinimumSize(new Dimension(660, 500));
        setLocationRelativeTo(null);
        loginPage();
    }
    public boolean isChinese() { return chinese; }
    public Store store() { return store; }
    public Store.Session session() { return session; }
    public Store.Actor actor() { return actor; }
    public String t(String en, String zh) { return chinese ? zh : en; }
    public void language(Runnable callback) {
        translations.add(callback);
        callback.run();
    }
    public JLabel label(String en, String zh) {
        JLabel result = new JLabel();
        language(() -> result.setText(t(en, zh)));
        return result;
    }
    public JButton button(String en, String zh, Runnable action) {
        JButton result = new JButton();
        language(() -> result.setText(t(en, zh)));
        result.addActionListener(e -> {
            try { action.run(); } catch (RuntimeException ex) { error(ex); }
        });
        return result;
    }
    public void message(String en, String zh) {
        noticeEn = en; noticeZh = zh;
        status.setForeground(DeskForm.GREEN);
        status.setText(t(en, zh));
        status.setToolTipText(status.getText());
    }
    void error(RuntimeException ex) {
        String full = ex.getMessage();
        boolean databaseFailure=false;
        for(Throwable cause=ex;cause!=null;cause=cause.getCause())if(cause instanceof java.sql.SQLException
                ||cause instanceof com.fasterxml.jackson.core.JsonProcessingException)databaseFailure=true;
        if(databaseFailure || technical(full) || full==null || !full.contains(" / ")) {
            recordFailure(store.path,ex);
            message("The operation could not be completed. Reopen the document to check its status.",
                    "办理未完成。请重新打开这张单据，查看办理结果。");
        } else {
            String[] parts=full.split(" / ",2);
            message(parts[0],parts[1]);
        }        status.setForeground(DeskForm.ERROR);
    }
    public boolean confirm(String en, String zh) {
        Object[] choices = { t("Continue", "继续"), t("Go back", "返回") };
        return JOptionPane.showOptionDialog(this, t(en, zh), t("Please confirm", "请确认"),
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE, null, choices, choices[1]) == 0;
    }
    private void resetLayout() {
        translations.clear(); navigation.clear();
        message(" ", " ");
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(DeskForm.CANVAS);
        setContentPane(root);
        status.setName("status");
        status.setOpaque(true);
        status.setBackground(Color.WHITE);
        status.setBorder(new EmptyBorder(7, 16, 7, 16));
        root.add(status, BorderLayout.SOUTH);
        language(() -> {
            setTitle(t("Supermarket · Store workspace", "超市货物管理系统 · 门店工作台"));
            status.setText(t(noticeEn, noticeZh));
        });
    }
    private JPanel header() {
        JPanel head = new JPanel(new BorderLayout(18, 0));
        head.setBackground(DeskForm.INK);
        head.setBorder(new EmptyBorder(11, 18, 11, 18));
        JLabel name = label("Supermarket", "超市货物管理系统");
        name.setForeground(Color.WHITE);
        name.setFont(name.getFont().deriveFont(Font.BOLD, 20f));
        head.add(name, BorderLayout.WEST);
        JPanel actions = DeskForm.strip();
        if (actor != null) {
            String en = switch(actor.role()) { case "CLERK" -> "Clerk"; case "MANAGER" -> "Store manager"; default -> "Administrator"; };
            String zh = switch(actor.role()) { case "CLERK" -> "店员"; case "MANAGER" -> "店长"; default -> "管理员"; };
            JLabel identity = label(actor.id() + "  ·  " + en, actor.id() + "  ·  " + zh);
            identity.setName("identity"); identity.setForeground(Color.WHITE);
            actions.add(identity);
        }
        if (actor != null)
            actions.add(DeskForm.named(button("Sign out", "退出登录", this::logout), "logout"));
        actions.add(languageSelector());
        head.add(actions, BorderLayout.EAST);
        return head;
    }

    private JPanel languageSelector() {
        JPanel selector = new JPanel(new GridLayout(1, 2));
        selector.setName("language");
        selector.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        for (boolean zh : new boolean[]{false,true}) {
            JToggleButton option = new JToggleButton(zh ? "中文" : "English");
            option.setName(zh ? "language.zh" : "language.en");
            option.setMnemonic(zh ? KeyEvent.VK_Z : KeyEvent.VK_E);
            option.setFont(option.getFont().deriveFont(Font.BOLD));
            option.setContentAreaFilled(false);
            option.setOpaque(true);
            option.setPreferredSize(new Dimension(80,33));
            option.setBorder(BorderFactory.createLineBorder(new Color(196,215,209)));
            group.add(option);
            selector.add(option);
            language(() -> {
                boolean active=chinese==zh;
                option.setSelected(active);
                option.setBackground(active ? Color.WHITE : DeskForm.INK);
                option.setForeground(active ? DeskForm.INK : Color.WHITE);
                option.getAccessibleContext().setAccessibleDescription(active ? t("Current language","当前语言") : t("Choose language","选择语言"));
            });
            option.addActionListener(e -> {
                if(chinese==zh)return;
                chinese=zh;
                for(Runnable update : List.copyOf(translations))update.run();
                revalidate();repaint();
            });
        }
        return selector;
    }

    private void loginPage() {
        resetLayout();
        add(header(), BorderLayout.NORTH);
        JPanel center = new JPanel(new GridBagLayout());
        center.setBackground(DeskForm.CANVAS);
        JPanel sheet = DeskForm.card(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0; g.anchor = GridBagConstraints.LINE_START; g.fill = GridBagConstraints.HORIZONTAL;
        g.insets = new Insets(5, 16, 5, 16);
        JLabel headline = label("Sign in to your store", "登录门店工作台");
        headline.setFont(headline.getFont().deriveFont(Font.BOLD, 26f));
        g.gridy = 0; sheet.add(headline, g);
        JTextField user = DeskForm.field("username", 24);
        JPasswordField pass = DeskForm.named(new JPasswordField(24), "password");
        JLabel username = label("Username", "账号"); username.setLabelFor(user);
        JLabel password = label("Password", "密码"); password.setLabelFor(pass);
        g.gridy++; sheet.add(username, g); g.gridy++; sheet.add(user, g);
        g.gridy++; sheet.add(password, g); g.gridy++; sheet.add(pass, g);
        JButton login = button("Sign in", "登录", () -> {
            char[] chars = pass.getPassword();
            try {
                session = store.login(user.getText().trim(), new String(chars));
                actor = store.resolve(session);
            } catch (SecurityException denied) {
                message("Incorrect username or password. Try again.", "账号或密码不正确，请重新输入。");
                status.setForeground(DeskForm.ERROR);
                pass.selectAll(); pass.requestFocusInWindow(); return;
            } finally { Arrays.fill(chars, '\0'); }
            workspace();
        });
        DeskForm.primary(login); login.setName("login");
        g.gridy++; g.insets = new Insets(12, 16, 10, 16); sheet.add(login, g);
        center.add(sheet); add(center, BorderLayout.CENTER);
        getRootPane().setDefaultButton(login);
        revalidate(); repaint(); SwingUtilities.invokeLater(user::requestFocusInWindow);
    }

    private void workspace() {
        resetLayout();
        add(header(), BorderLayout.NORTH);
        getRootPane().setDefaultButton(null);
        JPanel center = new JPanel(new BorderLayout());
        JPanel nav = new JPanel(new FlowLayout(FlowLayout.LEADING, 5, 3));
        nav.setBackground(Color.WHITE);
        deck = new JPanel(pages);
        center.add(nav, BorderLayout.NORTH); center.add(deck, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);
        inventoryPage = new InventoryPanel(this);
        historyPage = new HistoryPage(this);
        recoveryPage = new RecoveryPage(this);
        if (!actor.role().equals("ADMIN")) {
            checkout = new CheckoutPage(this);
            page(nav, "checkout", "Checkout", "收银台", checkout);
        }
        afterPage = new AfterSalePage(this);
        page(nav, "after", "After-sales", "售后", afterPage);
        page(nav, "inventory", "Inventory", "库存与商品", inventoryPage);
        if (!actor.role().equals("CLERK"))
            page(nav, "offers", "Promotions", "促销活动", new PromotionPage(this));
        page(nav, "history", "History", "历史", historyPage);
        page(nav, "recovery", "Check payments", "查询收退款", recoveryPage);
        showPage(actor.role().equals("CLERK") ? "checkout" : "inventory");
        recoveryPage.scan(true);
        revalidate(); repaint();
    }
    private void page(JPanel nav, String id, String en, String zh, JComponent panel) {
        JButton b = DeskForm.named(button(en, zh, () -> showPage(id)), "nav." + id);
        navigation.put(id, b); nav.add(b); deck.add(panel, id);
    }
    void showPage(String id) {
        if (!unresolved.isEmpty() && !id.equals("recovery") && !id.equals("history")) {
            message("Posting result awaiting confirmation. Query the original operation.", "入账结果待确认，请查询原操作结果。");
            return;
        }
        pages.show(deck, id); currentPage = id;
        navigation.forEach((key, btn) -> btn.setForeground(key.equals(id) ? DeskForm.GREEN : DeskForm.INK));
        if (id.equals("history")) historyPage.refresh();
        if (id.equals("checkout")) checkout.refreshStock();
    }
    void resolution(String target, boolean pending) {
        if (pending) unresolved.add(target); else unresolved.remove(target);
    }
    public void showMovements(String barcode) { showPage("history"); historyPage.movements(barcode); }
    void documentAction(String id, boolean correction) {
        showPage("inventory"); inventoryPage.openDocumentAction(id, correction);
    }
    void posted(Finance.Check result) {
        if (result.kind().equals("SALE_CONFIRM") && checkout != null) checkout.closePostedTarget(result.target());
        if (result.kind().equals("AFTERSALE_CONFIRM") && afterPage != null) afterPage.closePostedTarget(result.target());
    }
    void recover(String kind, String target, String key) {
        showPage("recovery"); recoveryPage.check(kind, target, key);
    }
    void resumeAfter(String id, String replaces) {
        showPage("after"); afterPage.resume(id, replaces);
    }
    void resumeSale(Finance.Check original) {
        showPage("checkout"); checkout.resume(original);
    }
    private void logout() {
        store.logout(session);
        session = null; actor = null; checkout = null; afterPage = null; unresolved.clear();
        loginPage();
    }
    private void closeApplication() {
        if (session != null) store.logout(session);
        store.close();
        dispose();
    }
}
