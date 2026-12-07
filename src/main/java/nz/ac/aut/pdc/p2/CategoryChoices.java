package nz.ac.aut.pdc.p2;

import java.awt.Component;
import java.awt.GridLayout;
import javax.swing.*;

/** Category names can be edited without replacing the stable code referenced by offers. */
final class CategoryChoices {
    private CategoryChoices() {}

    static void configure(JComboBox<Inventory.Category> box,Desktop desktop,String emptyEn,String emptyZh) {
        box.setRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int index,boolean selected,boolean focus) {
                super.getListCellRendererComponent(list,value,index,selected,focus);
                setText(value instanceof Inventory.Category c ? c.display(desktop.isChinese())+" · "+c.id() : desktop.t(emptyEn,emptyZh));
                return this;
            }
        });
    }

    static void refresh(JComboBox<Inventory.Category> box,Desktop ui,String selectedId) {
        DefaultComboBoxModel<Inventory.Category> options=new DefaultComboBoxModel<>();
        options.addElement(null);
        Inventory.Category selected=null;
        for(var c:ui.inventory.categories(ui.session())){
            options.addElement(c);
            if(c.id().equals(selectedId))selected=c;
        }
        options.setSelectedItem(selected);
        box.setModel(options);
    }

    static String id(JComboBox<Inventory.Category> box) {
        var selected=(Inventory.Category)box.getSelectedItem();
        return selected==null?"":selected.id();
    }

    static void maintain(JComponent owner,Desktop ui) {
        var choices=DeskForm.named(new JComboBox<Inventory.Category>(),"category.list");
        configure(choices,ui,"New category","新增大类");
        refresh(choices,ui,null);
        var id=DeskForm.named(new JTextField(18),"category.id");
        var en=DeskForm.named(new JTextField(24),"category.en");
        var zh=DeskForm.named(new JTextField(24),"category.zh");
        choices.addActionListener(e->{
            var c=(Inventory.Category)choices.getSelectedItem();
            id.setEditable(c==null);id.setText(c==null?"":c.id());
            en.setText(c==null?"":c.en());zh.setText(c==null?"":c.zh());
        });
        JPanel form=new JPanel(new GridLayout(0,1,0,4));
        form.add(new JLabel(ui.t("Choose a category to edit, or create one","选择已有大类修改，或新增大类")));form.add(choices);
        form.add(new JLabel(ui.t("Category code","大类编号")));form.add(id);
        form.add(new JLabel(ui.t("English name","英文名称")));form.add(en);
        form.add(new JLabel(ui.t("Chinese name","中文名称")));form.add(zh);
        String[] buttons={ui.t("Save category","保存大类"),ui.t("Cancel","取消")};
        while(JOptionPane.showOptionDialog(owner,form,ui.t("Product categories","商品大类"),JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE,null,buttons,buttons[0])==0){
            var prior=(Inventory.Category)choices.getSelectedItem();
            try{
                ui.inventory.saveCategory(ui.session(),Store.key(),new Inventory.Category(id.getText().trim(),en.getText(),zh.getText(),prior==null?0:prior.version()));
                ui.message("Category saved · "+en.getText().trim(),"大类已保存 · "+zh.getText().trim());
                return;
            }catch(IllegalArgumentException issue){ui.error(issue);}
        }
    }
}
