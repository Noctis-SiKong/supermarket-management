package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;

/** Run prepare with a v1 JAR, exit, then run retry with the current JAR on the same saved Derby path. */
public final class SalesUpgradeProbe {
    private static final String DRAFT="AS-PREP",KEY="00000000-0000-4000-a001-000000000001";
    public static void main(String[] args)throws Exception{
        if(args.length!=2 || !Set.of("prepare","retry").contains(args[1]))throw new IllegalArgumentException("DB_PATH prepare|retry");
        Path path=Path.of(args[0]).toAbsolutePath().normalize();
        boolean prepare=args[1].equals("prepare");
        if(prepare==Files.exists(path))throw new IllegalArgumentException("Prepare requires a fresh database; retry requires the original database");
        try(var db=Store.open(path)){
            var a=db.login("clerk.a","DemoClerkA26");
            var after=new AfterSale(db);var finance=new Finance(db);
            long schema=db.read(a,(c,actor)->Sql.count(c,"select schema_version from seed_state"));
            System.out.printf("phase=%s pid=%d schema=%d database=%s actor=clerk.a target=%s original=SL-DEMO-01 key=%s%n",
                    args[1],ProcessHandle.current().pid(),schema,path,DRAFT,KEY);
            if(schema!=(prepare?1:5))throw new AssertionError("Unexpected schema");
            if(prepare){
                after.readOriginal(a,DRAFT,"SL-DEMO-01",List.of(),Store.key());
                var form=new AfterSale.Input(List.of(new AfterSale.Surrender("IN","SL-DEMO-01","EXCHANGE",1,false,false,"Customer request","Hold for manager")),
                        List.of(new AfterSale.Outgoing("OUT","82000004",1,null)));
                after.saveDraft(a,DRAFT,1,form,Store.key());
                var quote=after.preview(a,DRAFT,2,form);
                if(quote.net().compareTo(new BigDecimal("2.00"))!=0)throw new AssertionError(quote);
                System.out.println("Original reviewed amount +2.00; customer payment verified; quote basis "+quote.basis());
                db.faults(point->{if(point.equals("PARTIAL"))throw new IllegalStateException("Partial rollback");});
                try{after.confirm(a,DRAFT,2,form,quote,true,KEY);throw new AssertionError("Expected rollback");}
                catch(IllegalStateException ex){if(!"Partial rollback".equals(ex.getMessage()))throw ex;}
                db.faults(null);
            }
            var old=finance.reconcile(a,"AFTERSALE_CONFIRM",DRAFT,KEY);
            if(!old.state().equals("UNPOSTED"))throw new AssertionError(old);
            String hash=db.read(a,(c,actor)->(String)Sql.one(c,"select content_hash from op_intent where request_key=?",KEY).get("CONTENT_HASH"));
            System.out.println("Recovery before retry "+old.state()+" original input SHA-256 "+hash);
            if(!prepare){
                after.retry(a,old.input(),KEY);
                var result=finance.reconcile(a,"AFTERSALE_CONFIRM",DRAFT,KEY);
                if(!result.state().equals("POSTED"))throw new AssertionError(result);
                System.out.println("Original result "+result.summary());
            }
            db.read(a,(c,actor)->{
                long payments=Sql.count(c,"select count(*) from money_entry where document_id=? and amount_signed=2 and request_key=?",DRAFT,KEY);
                long shelf=Sql.balance(c,"82000004","S");var quota=SalesDao.original(c,"SL-DEMO-01");
                if(payments!=(prepare?0:1) || shelf!=(prepare?3:2) || quota.remaining()!=(prepare?2:1)
                        || quota.remainingAmount().intValueExact()!=(prepare?16:8))throw new AssertionError("Wrong ledger state");
                System.out.printf("payment rows=%d replacement shelf=%d remaining=%d units / %s CNY%n",payments,shelf,quota.remaining(),quota.remainingAmount());
                return null;
            });
        }
    }
}
