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
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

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
    final ShopAfterSaleNotes practiceNotes;
    private final int counterNumber;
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
    private WorkspaceNavigation workAreas;
    private final JPanel noticeBar = new JPanel(new BorderLayout(8, 0));
    private final Timer successTimeout = new Timer(7000, event -> message(" ", " "));
    private JPanel receiptNoticeSlot;
    private InventoryPanel inventoryPage;
    private CheckoutPage checkout;
    private AfterSalePage afterPage;
    private HistoryPage historyPage;
    private RecoveryPage recoveryPage;
    private final JLabel status = new JLabel(" ");
    private String noticeEn = " ", noticeZh = " ";
    private String currentPage;

    public static void main(String[] args) {
        var launch=StoreLaunch.parse(args);
        Path chosen=launch.directory();
        try {
            System.out.println("P2 desktop | "+StoreLaunch.executable());
            System.out.println("Opening database: "+chosen);
            Store store=Store.open(chosen,launch.requestedProfile());
            System.out.println("Store purpose: "+store.purpose());
            Store second;
            try {second=launch.twoCounters()?Store.open(chosen,launch.requestedProfile()):null;}
            catch(RuntimeException error){store.close();throw error;}
            SwingUtilities.invokeLater(() -> {
                installTheme();
                Desktop frame=new Desktop(store,second==null?0:1);
                frame.setVisible(true);
                if(second!=null){
                    Desktop peer=new Desktop(second,2);
                    peer.setLocation(frame.getX()+24,frame.getY()+24);
                    peer.setVisible(true);
                }
            });
        } catch (Exception error) {
            recordFailure(chosen,error);
            String message = "Unable to open this store. Its files have been kept for recovery.\n无法打开此门店，已保留文件供恢复。\n" + chosen;
            System.err.println(message);
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null, message, "Supermarket", JOptionPane.ERROR_MESSAGE));
        }
    }

    private static void installTheme() {
        FlatLaf.registerCustomDefaultsSource("nz.ac.aut.pdc.p2.theme");
        FlatLightLaf.setup();
        Font font = javax.swing.text.StyleContext.getDefaultStyleContext().getFont("Microsoft YaHei UI",Font.PLAIN,14);
        UIManager.put("defaultFont",new javax.swing.plaf.FontUIResource(font));
        JFrame.setDefaultLookAndFeelDecorated(true);
    }

    /** A shopping basket, used for both the system window icon and the store header. */
    private static java.awt.image.BufferedImage storeIcon(int size) {
        var image=new java.awt.image.BufferedImage(size,size,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();
        try {
            g.scale(size/36d,size/36d);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(DeskForm.GREEN);
            g.fillRoundRect(0,0,36,36,12,12);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(1.9f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.drawLine(12,15,17,9); g.drawLine(24,15,20,10);
            g.drawLine(8,16,28,16);
            g.drawPolyline(new int[]{10,12,24,26},new int[]{17,26,26,17},4);
            g.drawLine(16,19,16,22);g.drawLine(20,19,20,22);
        } finally { g.dispose(); }
        return image;
    }

    Desktop(Store store) { this(store,0); }
    private Desktop(Store store,int counterNumber) {
        this.counterNumber=counterNumber;
        this.store = store;
        this.practiceNotes = ShopAfterSaleNotes.forStore(store);
        this.sales = new Sales(store);
        this.after = new AfterSale(store);
        this.inventory = new Inventory(store);
        this.finance = new Finance(store);
        this.history = new History(store);
        setName("supermarket");
        setIconImage(storeIcon(64));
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
    String number(String id) { return store.publicNumber(id); }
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
        successTimeout.stop();
        noticeBar.setVisible(!status.getText().isBlank());
    }
    void numberedMessage(String en, String zh, String displayNumber) {
        message(en + displayNumber, zh + displayNumber);
    }
    void numberedSuccess(String en, String zh, String displayNumber) {
        success(en + displayNumber, zh + displayNumber);
    }
    void success(String en, String zh) {
        message(en, zh);
        successTimeout.setRepeats(false);
        successTimeout.restart();
    }

    JPanel receiptNoticeSlot() {
        JPanel slot = new JPanel(new BorderLayout());
        slot.setOpaque(false);
        receiptNoticeSlot = slot;
        slot.addHierarchyListener(event -> {
            if (receiptNoticeSlot != slot || (event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) return;
            Container destination = slot.isShowing() ? slot : getContentPane();
            if (noticeBar.getParent() == destination) return;
            destination.add(noticeBar, slot.isShowing() ? BorderLayout.CENTER : BorderLayout.SOUTH);
            getContentPane().revalidate();
        });
        return slot;
    }

    void error(RuntimeException ex) {
        String[] parts=operatorError(ex,"The operation could not be completed. Reopen the document to check its status.",
                "办理未完成。请重新打开这张单据，查看办理结果。");
        message(parts[0],parts[1]);
        status.setForeground(DeskForm.ERROR);
    }
    String[] operatorError(RuntimeException ex,String fallbackEn,String fallbackZh) {
        String full = ex.getMessage();
        boolean databaseFailure=false;
        for(Throwable cause=ex;cause!=null;cause=cause.getCause())if(cause instanceof java.sql.SQLException
                ||cause instanceof com.fasterxml.jackson.core.JsonProcessingException)databaseFailure=true;
        if(databaseFailure || technical(full) || full==null || !full.contains(" / ")) {
            recordFailure(store.path,ex);
            return new String[]{fallbackEn,fallbackZh};
        }
        return full.split(" / ",2);
    }
    public boolean confirm(String en, String zh) {
        Object[] choices = { t("Continue", "继续"), t("Go back", "返回") };
        return JOptionPane.showOptionDialog(this, t(en, zh), t("Please confirm", "请确认"),
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE, null, choices, choices[1]) == 0;
    }
    private void resetLayout() {
        receiptNoticeSlot = null;
        workAreas = null;
        translations.clear(); navigation.clear();
        message(" ", " ");
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(DeskForm.CANVAS);
        setContentPane(root);
        status.setName("status");
        status.setBorder(new EmptyBorder(0, 8, 0, 0));
        noticeBar.removeAll();
        noticeBar.setBackground(DeskForm.MINT);
        noticeBar.add(status, BorderLayout.CENTER);
        JButton dismiss = DeskForm.named(button("Dismiss", "收起", () -> message(" ", " ")), "notice.dismiss");
        dismiss.setMargin(new Insets(1, 6, 1, 6));
        dismiss.putClientProperty("JButton.buttonType", "borderless");
        noticeBar.add(dismiss, BorderLayout.EAST);
        root.add(noticeBar, BorderLayout.SOUTH);
        language(() -> {
            String title=practiceNotes.isShop()?t("Supermarket · Shop practice","超市货物管理系统 · 门店试用库"):
                    t("Supermarket · Grading store","超市货物管理系统 · 评分库");
            setTitle(counterNumber==0?title:title+t(" · Counter "," · 柜台 ")+counterNumber);
            status.setText(t(noticeEn, noticeZh));
            status.setToolTipText(status.getText());
        });
    }
    private JPanel header() {
        JPanel head = new JPanel(new BorderLayout(actor == null ? 18 : 8, 0));
        head.setBackground(Color.WHITE);
        head.setBorder(actor == null ? new EmptyBorder(9, 24, 6, 20) : new EmptyBorder(3, 14, 3, 12));
        JLabel name = new JLabel();
        name.setIcon(new ImageIcon(storeIcon(34)));
        name.setIconTextGap(10);
        name.setForeground(DeskForm.INK);
        name.setFont(name.getFont().deriveFont(Font.BOLD, 19f));
        head.add(name, BorderLayout.WEST);
        JPanel actions = DeskForm.strip();
        if (actor != null) {
            String en = switch(actor.role()) { case "CLERK" -> "Clerk"; case "MANAGER" -> "Store manager"; default -> "Administrator"; };
            String zh = switch(actor.role()) { case "CLERK" -> "店员"; case "MANAGER" -> "店长"; default -> "管理员"; };
            JPanel operator = DeskForm.stack();
            JLabel identity = new JLabel(actor.id());
            identity.setName("identity");
            identity.setForeground(DeskForm.INK);
            JLabel role = label(en, zh);
            role.setFont(role.getFont().deriveFont(12f));
            role.setForeground(DeskForm.MUTED);
            operator.add(identity);
            operator.add(role);
            actions.add(operator);
        }
        if (actor != null) {
            var logout=DeskForm.named(button("Sign out", "退出登录", this::logout),"logout");
            logout.putClientProperty("JButton.buttonType","borderless");
            actions.add(logout);
        }
        actions.add(languageSelector());
        head.add(actions, BorderLayout.EAST);
        Runnable fitBrand=()->{
            String title=t("Supermarket","超市货物管理系统");
            Insets insets=head.getInsets();
            int room=head.getWidth()-insets.left-insets.right-actions.getPreferredSize().width-18;
            boolean compact=head.getWidth()>0 && room < name.getIcon().getIconWidth()+name.getIconTextGap()
                    +name.getFontMetrics(name.getFont()).stringWidth(title);
            name.setText(compact || actor != null ? "" : title);
            name.setToolTipText(title);
            name.getAccessibleContext().setAccessibleName(title);
        };
        language(fitBrand);
        head.addComponentListener(new ComponentAdapter(){
            @Override public void componentResized(ComponentEvent event){fitBrand.run();}
        });
        return head;
    }

    private JPanel languageSelector() {
        JPanel selector = DeskForm.card(new GridLayout(1, 2,2,0));
        selector.setName("language");
        selector.setBackground(DeskForm.CANVAS);
        selector.setBorder(new EmptyBorder(3,3,3,3));
        ButtonGroup group = new ButtonGroup();
        for (boolean zh : new boolean[]{false,true}) {
            JToggleButton option = new JToggleButton(zh ? "中文" : "English");
            option.setName(zh ? "language.zh" : "language.en");
            option.setMnemonic(zh ? KeyEvent.VK_Z : KeyEvent.VK_E);
            option.setFont(option.getFont().deriveFont(Font.BOLD));
            option.setMargin(new Insets(2,7,2,7));
            int optionWidth=Math.max(84,option.getFontMetrics(option.getFont()).stringWidth("English")+24);
            option.setPreferredSize(new Dimension(optionWidth,30));
            option.putClientProperty("FlatLaf.style","arc: 12; borderWidth: 0; focusWidth: 1; selectedBackground: #086550; selectedForeground: #ffffff");
            group.add(option);
            selector.add(option);
            language(() -> {
                boolean active=chinese==zh;
                option.setSelected(active);
                option.setBackground(active ? DeskForm.GREEN : DeskForm.CANVAS);
                option.setForeground(active ? Color.WHITE : DeskForm.INK);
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
        JLabel location=new JLabel();
        location.setForeground(DeskForm.MUTED);
        location.setFont(location.getFont().deriveFont(12f));
        language(()->location.setText((practiceNotes.isShop()?t("Shop practice","门店试用库"):t("Grading store","评分库"))+" · "+store.path.getFileName()));
        location.setToolTipText(store.path.toString());
        g.gridy++;sheet.add(location,g);
        center.add(sheet); add(center, BorderLayout.CENTER);
        getRootPane().setDefaultButton(login);
        revalidate(); repaint(); SwingUtilities.invokeLater(user::requestFocusInWindow);
    }

    private void workspace() {
        resetLayout();
        JPanel head = header();
        add(head, BorderLayout.NORTH);
        getRootPane().setDefaultButton(null);
        deck = new JPanel(pages);
        add(deck, BorderLayout.CENTER);
        inventoryPage = new InventoryPanel(this);
        historyPage = new HistoryPage(this);
        recoveryPage = new RecoveryPage(this);
        if (!actor.role().equals("ADMIN")) {
            checkout = new CheckoutPage(this);
            page("checkout", "Checkout", "收银台", checkout);
        }
        afterPage = new AfterSalePage(this);
        page("after", "After-sales", "售后", afterPage);
        page("inventory", "Inventory", "库存与商品", inventoryPage);
        if (!actor.role().equals("CLERK"))
            page("offers", "Promotions", "促销活动", new PromotionPage(this));
        page("history", "History", "历史", historyPage);
        page("recovery", "Check payments", "查询收退款", recoveryPage);
        workAreas = new WorkspaceNavigation(this, navigation, this::navigate);
        head.add(workAreas, BorderLayout.CENTER);
        showPage(actor.role().equals("CLERK") ? "checkout" : "inventory");
        recoveryPage.scan(true);
        revalidate(); repaint();
    }
    private void page(String id, String en, String zh, JComponent panel) {
        JButton b = DeskForm.named(button(en, zh, () -> navigate(id)), "nav." + id);
        b.setMargin(new Insets(4,8,4,8));
        b.putClientProperty("FlatLaf.style","arc: 16; borderWidth: 0; focusWidth: 1; hoverBackground: #eaf4ee");
        navigation.put(id, b); deck.add(panel, id);
    }
    private void navigate(String id) {
        boolean enteringPayments = id.equals("recovery") && !id.equals(currentPage);
        if ("recovery".equals(currentPage) && !id.equals(currentPage) && !recoveryPage.requiresReconciliation())
            message("", "");
        showPage(id);
        if (enteringPayments) recoveryPage.scan(false);
    }
    void showPage(String id) {
        if (recoveryPage.requiresReconciliation() && !id.equals("recovery") && !id.equals("history")) {
            if (workAreas != null) workAreas.select(currentPage);
            message("Posting result awaiting confirmation. Query the original operation.", "入账结果待确认，请查询原操作结果。");
            return;
        }
        pages.show(deck, id); currentPage = id;
        if (workAreas != null) workAreas.select(id);
        navigation.forEach((key,btn)->{
            boolean selected=key.equals(id);
            btn.setBackground(selected?DeskForm.MINT:Color.WHITE);
            btn.setForeground(selected?DeskForm.GREEN:DeskForm.MUTED);
            btn.setFont(btn.getFont().deriveFont(selected?Font.BOLD:Font.PLAIN));
        });
        if (id.equals("history")) historyPage.refresh();
        if (id.equals("checkout")) checkout.refreshStock();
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
        if(inventoryPage!=null){inventoryPage.endSession();inventoryPage=null;}
        store.logout(session);
        session = null; actor = null; checkout = null; afterPage = null; recoveryPage = null;
        loginPage();
    }
    private void closeApplication() {
        if (session != null) {
            if(inventoryPage!=null)inventoryPage.endSession();
            store.logout(session);
        }
        store.close();
        dispose();
    }
}
