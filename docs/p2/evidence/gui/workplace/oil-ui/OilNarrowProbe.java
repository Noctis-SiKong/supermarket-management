package nz.ac.aut.pdc.p2;

import javax.swing.JComponent;
import javax.swing.JTable;

/** Exercises the isolated demo with the project's existing Swing driver. */
public class OilNarrowProbe {
    public static void main(String[] args) {
        GuiDriver.launch(args, (d, stage) -> {
            d.login("clerk.a"); d.click("nav.checkout");
            d.type("sale.search","82000001"); d.click("sale.find"); d.type("sale.qty","2");
            d.edt(() -> {d.ui.setSize(740,690);d.ui.validate();return null;});
            for(boolean chinese : new boolean[]{false,true}) {
                d.click(chinese?"language.zh":"language.en");
                d.check(d.read("sale.amount").contains("8.00"), "Amount due is CNY 8.00");
                d.check(d.edt(() -> {
                    JTable t=d.table("sale.lines");
                    return t.getValueAt(0,0).equals(chinese?"青禾纸巾":"Qinghe tissues")
                            && t.getVisibleRect().contains(t.getCellRect(0,1,false));
                }), "The two-pack basket line is fully visible");
                d.check(d.edt(() -> {
                    JComponent button=(JComponent)d.component("sale.confirm");
                    return button.getVisibleRect().height==button.getHeight();
                }),"Payment confirmation is visible without scrolling");
                d.shot("checkout-narrow-"+(chinese?"zh":"en"));
            }
        });
    }
}

