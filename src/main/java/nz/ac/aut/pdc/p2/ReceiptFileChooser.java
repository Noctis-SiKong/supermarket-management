package nz.ac.aut.pdc.p2;

import java.awt.*;
import java.io.File;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.filechooser.FileSystemView;

/** The desktop supplies places and drive roots. Operators can also type a complete folder or file path. */
final class ReceiptFileChooser extends JFileChooser {
    private final Desktop ui;

    ReceiptFileChooser(Desktop ui) {
        this.ui = ui;
        // Swing's base bundle is English. An "en" variant can fall back to the Windows default locale.
        setLocale(ui.isChinese() ? Locale.SIMPLIFIED_CHINESE : Locale.ROOT);
        updateUI();
        setDialogTitle(ui.t("Choose delivery image", "选择收货票据图片"));
        setApproveButtonText(ui.t("Select image", "选择图片"));
        setAcceptAllFileFilterUsed(false);
        setFileFilter(new FileNameExtensionFilter("JPG / JPEG / PNG", "jpg", "jpeg", "png"));
    }

    @Override protected JDialog createDialog(Component parent) {
        JDialog dialog = super.createDialog(parent);
        JPanel navigation = new JPanel(new BorderLayout(8,6));
        navigation.setBorder(BorderFactory.createEmptyBorder(10,12,0,12));
        FileSystemView fs = getFileSystemView();
        Set<File> folders = new LinkedHashSet<>();
        folders.add(fs.getHomeDirectory());
        folders.add(fs.getDefaultDirectory());
        folders.addAll(List.of(fs.getChooserShortcutPanelFiles()));
        folders.removeIf(f -> !fs.isFileSystem(f) || !f.isDirectory() || fs.isFileSystemRoot(f));
        JPanel locations = new JPanel(new FlowLayout(FlowLayout.LEADING,6,0));
        locations.add(places("receipt.file.folders", ui.t("Common folders", "常用文件夹"), folders));
        locations.add(places("receipt.file.drives", ui.t("Drives", "磁盘"), List.of(File.listRoots())));
        navigation.add(locations, BorderLayout.NORTH);

        JTextField path = new JTextField(getCurrentDirectory().getAbsolutePath());
        path.setName("receipt.file.path");
        JLabel address = new JLabel(ui.t("Current folder or file path", "当前目录或文件路径"));
        address.setLabelFor(path);
        JButton go = new JButton(ui.t("Go", "前往"));
        go.setName("receipt.file.go");
        go.addActionListener(e -> {
            File entered = new File(path.getText().strip());
            File dest = entered.isAbsolute() ? entered : new File(getCurrentDirectory(), entered.getPath());
            if (dest.isDirectory()) {
                setCurrentDirectory(dest);
            } else if (dest.isFile()) {
                setSelectedFile(dest);
                approveSelection();
            } else {
                JOptionPane.showMessageDialog(dialog, ui.t("Choose an existing folder or file.", "请选择已有的文件夹或文件。"),
                        getDialogTitle(), JOptionPane.INFORMATION_MESSAGE);
            }
        });
        path.addActionListener(e -> go.doClick(0));
        addPropertyChangeListener(DIRECTORY_CHANGED_PROPERTY, e -> {
            path.setText(getCurrentDirectory().getAbsolutePath());
            path.setCaretPosition(0);
        });
        navigation.add(address, BorderLayout.WEST);
        navigation.add(path, BorderLayout.CENTER);
        navigation.add(go, BorderLayout.EAST);
        dialog.add(navigation, BorderLayout.NORTH);
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        return dialog;
    }

    private JButton places(String name, String label, Iterable<File> entries) {
        JButton button = new JButton(label+" ▾");
        button.setName(name);
        JPopupMenu menu = new JPopupMenu();
        for (File location : entries) {
            String display = getFileSystemView().getSystemDisplayName(location);
            String path = location.getAbsolutePath();
            String text=display.isBlank()?path:display;
            JMenuItem item = new JMenuItem(text.contains(path)?text:text+"   "+path);
            item.setToolTipText(path);
            item.addActionListener(e -> setCurrentDirectory(location));
            menu.add(item);
        }
        button.setEnabled(menu.getComponentCount()>0);
        button.addActionListener(e -> menu.show(button,0,button.getHeight()));
        return button;
    }
}
