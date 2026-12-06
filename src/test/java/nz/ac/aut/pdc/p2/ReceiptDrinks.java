package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The catalogue and the printed supplier notes describe the same physical units. */
final class ReceiptDrinks {
    record Good(String zh,String en,String code,int quantity) {}
    static final int MANGO_A=4,MANGO_B=13;
    static final List<Good> GOODS=goods();
    private ReceiptDrinks(){}

    private static List<Good> goods(){
        String[] zh={"苹果汁","橙汁","葡萄汁","梨汁","芒果汁","桃汁","菠萝汁","番茄汁","西柚汁","蓝莓汁","石榴汁","胡萝卜汁",
            "椰子水","芒果汁","苏打水","柠檬水","燕麦奶","豆奶","牛奶","杏仁奶","乌龙茶","红茶","绿茶","茉莉花茶"};
        String[] en={"Apple juice","Orange juice","Grape juice","Pear juice","Mango juice","Peach juice","Pineapple juice","Tomato juice",
            "Grapefruit juice","Blueberry juice","Pomegranate juice","Carrot juice","Coconut water","Mango juice","Soda water","Lemon water",
            "Oat milk","Soy milk","Dairy milk","Almond milk","Oolong tea","Black tea","Green tea","Jasmine tea"};
        List<Good> result=new ArrayList<>();
        for(int i=0;i<zh.length;i++){
            String brand=i==MANGO_A?"澄屿":i==MANGO_B?"雾岭山麓联合果园":"云湾";
            String english=i==MANGO_A?"Clear Isle":i==MANGO_B?"Mistwood Foothills Growers Cooperative":"Cloud Bay";
            String code=String.format(Locale.ROOT,"%014d",82108001+i);
            int count=i==MANGO_A?6:i==MANGO_B?105:i==zh.length-1?12:1+i%6;
            result.add(new Good(brand+zh[i],english+" "+en[i],code,count));
        }
        return List.copyOf(result);
    }

    static List<Receipt.Line> register(Store store,Store.Session manager){
        Inventory catalog=new Inventory(store);
        var lines=new ArrayList<Receipt.Line>();
        for(Good d:GOODS){
            catalog.saveProduct(manager,Store.key(),new Inventory.ProductEdit(d.code(),d.zh(),"瓶",
                    new BigDecimal("4.00"),"",0,d.en(),"bottle",d.zh(),"瓶"));
            lines.add(new Receipt.Line(store.number("RL"),d.code(),d.quantity()));
        }
        return lines;
    }
}
