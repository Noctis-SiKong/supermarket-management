package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

final class AfterSaleFixture {
    record Counter(AfterSale service,Store.Session clerk,String id,long version,AfterSale.Input items,AfterSale.Quote quote,String key) {
        String confirm(){return service.confirm(clerk,id,version,items,quote,true,key);}
    }

    static void approve(AfterSale service,Store.Session clerk,Store.Session manager,String id,long version,
                        AfterSale.Input input) {
        service.submit(clerk,id,version,input,service.preview(clerk,id,version,input),List.of(),Store.key());
        service.review(manager,id,version+1,true,"Reviewed for counter handover",Store.key());
    }

    static Counter counter(AfterSale service,Store.Session clerk,Store.Session manager,String id,long version,
                           AfterSale.Input input,String key){
        approve(service,clerk,manager,id,version,input);
        service.beginHandoff(clerk,id,version+1,key,Store.key());
        return new Counter(service,clerk,id,version+1,input,service.counterPreview(clerk,id),key);
    }

    /** Captures the exact old DRAFT financial envelope for compatibility branches that cannot start on a new desk. */
    static void legacyIntent(Store store,Store.Session clerk,String id,long version,AfterSale.Input input,String key){
        var quote=new AfterSale(store).preview(clerk,id,version,input);
        var payment=new AfterSale.ConfirmInput(id,version,input,quote.basis(),true);
        String json=Store.json(Map.of("version",1,"target",id,"input",payment));
        String actor=store.resolve(clerk).id();
        store.transaction(Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,"""
                insert into op_intent(request_key,kind,actor_id,canonical_input,content_hash,target_id,draft_id,expected_version,created_at)
                values(?,'AFTERSALE_CONFIRM',?,?,?,?,?,?,?)
                """,key,actor,json,Store.digest(json),id,id,version,Timestamp.from(store.now())));
    }
}
