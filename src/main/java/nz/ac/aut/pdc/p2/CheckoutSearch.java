package nz.ac.aut.pdc.p2;

import com.ibm.icu.text.Transliterator;
import java.awt.*;
import java.awt.event.*;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.*;

/** Per-login product index and a non-focus-stealing suggestion list for the cashier. */
final class CheckoutSearch {
    private record Entry(Inventory.Product product,String words,String full,String initials) {}
    private static final ThreadLocal<Transliterator> PINYIN=ThreadLocal.withInitial(()->
            Transliterator.getInstance("Han-Latin; Latin-ASCII; Lower()"));
    private final Field field;
    private final JList<Inventory.Product> options=new JList<>();
    private final JScrollPane pane=new JScrollPane(options);
    private final Consumer<Inventory.Product> accept;
    private List<Entry> catalog=List.of();
    private final java.util.Map<String,String> romanizedNames=new java.util.HashMap<>();
    private Popup popup;

    static final class Field extends JTextField {
        private boolean composing, commitInProgress;
        private long committedAt=-1;
        Field(){super(10);}
        @Override protected void processInputMethodEvent(InputMethodEvent event) {
            if(event.getID()!=InputMethodEvent.INPUT_METHOD_TEXT_CHANGED){super.processInputMethodEvent(event);return;}
            var letters=event.getText();
            boolean previouslyComposing=composing;
            composing=letters!=null && letters.getEndIndex()-letters.getBeginIndex()>event.getCommittedCharacterCount();
            // One physical Enter can finish a Windows IME composition and generate a field action.
            if(previouslyComposing && !composing && event.getCommittedCharacterCount()>0) {
                committedAt=event.getWhen();commitInProgress=true;
                EventQueue.invokeLater(()->commitInProgress=false);
            }
            super.processInputMethodEvent(event);
        }
        boolean handlingComposition(){return composing || commitInProgress;}
        boolean consumesEnter(KeyEvent event){return handlingComposition() || event.getWhen()==committedAt;}
    }
    CheckoutSearch(Field field,ListCellRenderer<? super Inventory.Product> renderer,Consumer<Inventory.Product> accept) {
        this.field=field;this.accept=accept;
        options.setCellRenderer(renderer);options.setName("sale.suggestions");
        options.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        options.setFocusable(false);pane.setFocusable(false);options.setFixedCellHeight(31);
        options.addMouseListener(new MouseAdapter(){
            @Override public void mousePressed(MouseEvent e){
                int i=options.locationToIndex(e.getPoint());
                if(i>=0 && options.getCellBounds(i,i).contains(e.getPoint()))choose(i);
            }
        });
        field.addKeyListener(new KeyAdapter(){
            @Override public void keyPressed(KeyEvent e){
                if(field.handlingComposition())return;
                switch(e.getKeyCode()){
                    case KeyEvent.VK_DOWN, KeyEvent.VK_UP -> {
                        if(options.getModel().getSize()==0)return;
                        show();
                        int previous=options.getSelectedIndex();
                        int next=previous<0?0:previous+(e.getKeyCode()==KeyEvent.VK_DOWN?1:-1);
                        int i=Math.max(0,Math.min(next,options.getModel().getSize()-1));
                        options.setSelectedIndex(i);options.ensureIndexIsVisible(i);e.consume();
                    }
                    case KeyEvent.VK_ENTER -> {
                        if(!field.consumesEnter(e))chooseHighlighted();
                        e.consume();
                    }
                    case KeyEvent.VK_ESCAPE -> { hide();e.consume(); }
                }
            }
        });
        field.addFocusListener(new FocusAdapter(){@Override public void focusLost(FocusEvent e){hide();}});
        field.addHierarchyListener(e->{if(!field.isShowing())hide();});
        field.addHierarchyBoundsListener(new HierarchyBoundsAdapter(){
            @Override public void ancestorMoved(HierarchyEvent e){hide();}
            @Override public void ancestorResized(HierarchyEvent e){hide();}
        });
    }
    void catalog(List<Inventory.Product> products) {
        catalog=products.stream().map(product->{
            String zh=product.displayName(true);
            String words=(product.displayName(false)+" "+zh+" "+product.name()+" "+product.displayUnit(false)+" "+product.displayUnit(true)).toLowerCase(Locale.ROOT);
            String roman=romanizedNames.computeIfAbsent(zh,name->PINYIN.get().transliterate(name));
            var full=new StringBuilder();var initials=new StringBuilder();
            for(String part:roman.split("[^a-z0-9]+"))if(!part.isEmpty()){full.append(part);initials.append(part.charAt(0));}
            return new Entry(product,words,full.toString(),initials.toString());
        }).toList();
    }
    List<Inventory.Product> matches(String text) {
        String term=text.strip().toLowerCase(Locale.ROOT);
        boolean scanned=term.matches("[0-9]{8,14}");
        return catalog.stream().filter(e->scanned?term.equals(e.product.barcode()):
                e.words.contains(term)||e.product.barcode().contains(term)||e.full.contains(term)||e.initials.contains(term))
                .map(Entry::product).toList();
    }
    void display(List<Inventory.Product> found,boolean expand) {
        hide();options.setListData(found.toArray(Inventory.Product[]::new));
        if(expand && !found.isEmpty() && field.isFocusOwner()){
            if(!field.handlingComposition())show();
            else EventQueue.invokeLater(()->{
                if(!field.handlingComposition() && field.isFocusOwner() && options.getModel().getSize()>0)show();
            });
        }
    }
    private void show(){
        if(popup!=null || !field.isShowing() || options.getModel().getSize()==0)return;
        int n=Math.min(7,options.getModel().getSize());
        var bounds=field.getGraphicsConfiguration().getBounds();
        var at=field.getLocationOnScreen();
        int width=Math.min(bounds.width,Math.max(field.getWidth(),Math.min(690,options.getPreferredSize().width+30)));
        pane.setPreferredSize(new Dimension(width,n*options.getFixedCellHeight()+4));
        int height=pane.getPreferredSize().height;
        int y=at.y+field.getHeight()+height<=bounds.y+bounds.height?at.y+field.getHeight():at.y-height;
        popup=PopupFactory.getSharedInstance().getPopup(field,pane,Math.min(at.x,bounds.x+bounds.width-width),y);
        popup.show();
    }
    String highlightedBarcode() {
        var highlighted=options.getSelectedValue();
        return highlighted==null?null:highlighted.barcode();
    }
    void chooseHighlighted() { choose(Math.max(0,options.getSelectedIndex())); }
    private void choose(int i) {
        if(i<options.getModel().getSize()){var product=options.getModel().getElementAt(i);hide();accept.accept(product);}
    }
    void hide(){if(popup!=null){popup.hide();popup=null;}}
}
