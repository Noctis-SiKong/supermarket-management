package nz.ac.aut.pdc.p2;

import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;
import org.junit.*;
import static org.junit.Assert.*;

/** Runs every scenario against new Derby files. Separate Store instances use separate JDBC connections. */
public class SalesDatabaseTest {
    private Store db;
    private Path path;
    private Store.Session manager,a,b;
    private Sales sales;
    private AfterSale after;
    private Inventory inventory;
    private static BigDecimal d(String s){return new BigDecimal(s);}
    private static String k(){return Store.key();}
    @Before public void open() throws Exception {
        Path root=Files.createDirectories(Path.of("target","p2-test-databases"));
        path=Files.createTempDirectory(root,"sales-").resolve("store");
        login();
        System.out.println("Derby file "+path.toAbsolutePath());
    }
    private void login() {
        db=Store.open(path);manager=db.login("manager.demo","DemoManager26");
        a=db.login("clerk.a","DemoClerkA26");b=db.login("clerk.b","DemoClerkB26");
        sales=new Sales(db);after=new AfterSale(db);inventory=new Inventory(db);
    }
    @After public void close(){if(db!=null)db.close();}
    private void product(String code,String price,int shelf) {
        inventory.saveProduct(manager,k(),new Inventory.ProductEdit(code,"商品 "+code,"件",d(price),null,0));
        inventory.opening(manager,k(),Store.id("OPEN"),new Inventory.StockForm(code,"S",shelf,"Sealed stock at first count"));
    }
    private Promotion reduction(String id,String threshold,String reduction,Set<String> scope) {
        return new Promotion(id,Promotion.Kind.REDUCTION,null,d(threshold),d(reduction),null,"2000-01-01","2099-12-31",scope);
    }
    private Promotion percent(String value,Set<String> scope) {
        return new Promotion("OFFER-PERCENT",Promotion.Kind.PERCENT,d(value),null,null,1,"2000-01-01","2099-12-31",scope);
    }
    private List<Sales.Item> boxes(){
        List<Sales.Item> items=new ArrayList<>();
        for(int i=1;i<=3;i++){
            String code="8200030"+i; product(code,"10.00",1);items.add(new Sales.Item("SL-BOX-"+i,code,1));
        }
        return items;
    }
    private long count(String query,Object... args){return db.read(manager,(c,actor)->Sql.count(c,query,args));}
    private long ordinal(){return count("select last_ordinal from commit_counter");}
    private long shelf(String code){return db.read(manager,(c,actor)->Sql.balance(c,code,"S"));}
    private static void refuses(Runnable action,String reason) {
        var error=assertThrows(RuntimeException.class,action::run);
        assertTrue(error.toString(),error.getMessage().contains(reason));
    }
    private static final String CUP_SALE="SALE-COUNTER-CUP", CUP_LINE="SL-COUNTER-CUP", REFUND="AS-COUNTER-CUP";

    private AfterSale.Input approveRefundForReversal() {
        var items=List.of(new Sales.Item(CUP_LINE,"82000003",1));
        sales.confirm(b,CUP_SALE,items,sales.quote(b,items),true,k());
        after.readOriginal(a,REFUND,CUP_LINE,List.of(),k());
        var refund=new AfterSale.Input(List.of(new AfterSale.Surrender("RET-COUNTER-CUP",CUP_LINE,"REFUND",1,
                false,false,"Unopened cup","Returns desk")),List.of());
        AfterSaleFixture.approve(after,a,manager,REFUND,1,refund);
        return refund;
    }

    @Test public void activeRefundBlocksSaleReversal() {
        approveRefundForReversal();
        String handoff=k();
        after.beginHandoff(a,REFUND,2,handoff,k());
        var reversals=new Reversal(db);
        var blocked=reversals.preview(manager,CUP_SALE);
        assertEquals(List.of(new Reversal.Obstacle("COUNTER_HANDOFF",REFUND,null,null,0)),blocked.obstacles());
        long claimedOrdinal=ordinal();
        refuses(()->reversals.confirm(manager,k(),"REV-BLOCKED",CUP_SALE,blocked.version(),"Check original sale"),
                "Whole reversal blocked");
        assertEquals(claimedOrdinal,ordinal());
        assertEquals(0,count("select count(*) from reversal where target_document_id=?",CUP_SALE));
        assertEquals(1,count("select count(*) from aftersale_counter_quota where original_line_id=? and units=1 and amount=8.00",CUP_LINE));

        after.leaveCounter(a,REFUND,handoff);
        after.releaseHandoff(a,REFUND,handoff,k());
        var released=reversals.preview(manager,CUP_SALE);
        assertTrue(released.obstacles().isEmpty());
        long shelfBefore=shelf("82000003");
        reversals.confirm(manager,k(),"REV-CUP",CUP_SALE,released.version(),"No goods or money handed over");
        assertEquals(1,count("select count(*) from document where document_id=? and status='VOIDED'",CUP_SALE));
        assertEquals(shelfBefore+1,shelf("82000003"));
        assertEquals(1,count("select count(*) from money_entry where document_id='REV-CUP' and amount_signed=-8.00"));
        assertEquals(0,count("select count(*) from money_entry where document_id=?",REFUND));
    }

    @Test public void handoffBlocksPreviouslyPreviewedReversal() {
        var refund=approveRefundForReversal();
        var reversals=new Reversal(db);
        var earlier=reversals.preview(manager,CUP_SALE);
        assertTrue(earlier.obstacles().isEmpty());

        String handoff=k();
        after.beginHandoff(a,REFUND,2,handoff,k());
        long claimedOrdinal=ordinal(), shelfBefore=shelf("82000003");
        refuses(()->reversals.confirm(manager,k(),"REV-STALE",CUP_SALE,earlier.version(),"Earlier preview"),
                "Whole reversal blocked");
        assertEquals(claimedOrdinal,ordinal());
        assertEquals(1,count("select count(*) from document where document_id=? and status='CONFIRMED'",CUP_SALE));
        assertEquals(0,count("select count(*) from reversal where target_document_id=?",CUP_SALE));
        assertEquals(0,count("select count(*) from money_entry where document_id in ('REV-STALE',?)",REFUND));

        var quote=after.counterPreview(a,REFUND);
        String receipt=after.confirm(a,REFUND,2,refund,quote,true,handoff);
        assertEquals(receipt,after.confirm(a,REFUND,2,refund,quote,true,handoff));
        assertEquals(claimedOrdinal+1,ordinal());
        assertEquals(shelfBefore,shelf("82000003"));
        assertEquals(1,count("select count(*) from money_entry where document_id=? and amount_signed=-8.00",REFUND));
        assertEquals(1,count("select count(*) from redemption where original_sale_line_id=? and effect='CONSUME' and amount=8.00",CUP_LINE));
        assertEquals(List.of(new Reversal.Obstacle("AFTERSALE",REFUND,null,null,0)),reversals.preview(manager,CUP_SALE).obstacles());
    }
    @Test public void eligibleOffersCompareBothCandidatesAndFreezeCentAllocation() {
        var basket=boxes();var scope=Set.of("82000301","82000302","82000303");
        sales.savePromotion(manager,reduction("REDUCE-10","30.00","10.00",scope),0,k());
        sales.savePromotion(manager,percent("90",scope),0,k());
        var quote=sales.quote(a,basket);
        assertEquals(List.of(d("27.00"),d("20.00")),quote.candidates().stream().map(Sales.Candidate::paid).toList());
        assertEquals(List.of(d("3.34"),d("3.33"),d("3.33")),quote.lines().stream().map(Sales.SaleLine::discount).toList());
        String key=k();long before=ordinal();
        String original=sales.confirm(a,"SALE-BOX",basket,quote,true,key);
        assertEquals(original,sales.confirm(a,"SALE-BOX",basket,quote,true,key));assertEquals(before+1,ordinal());
        assertEquals(1,count("select count(*) from money_entry where request_key=? and amount_signed=20.00",key));
        assertEquals(2,count("select count(*) from sale_line where paid_amount=6.67"));
        var updated=percent("80",Set.of("82000301"));
        sales.savePromotion(manager,updated,1,k());long latest=ordinal();
        refuses(()->sales.savePromotion(manager,percent("90",Set.of("82000302")),1,k()),"Promotion changed");
        assertEquals(latest,ordinal());assertEquals(updated,sales.promotion(manager,"OFFER-PERCENT").promotion());
        assertEquals(1,count("select count(*) from sale_line where line_id='SL-BOX-1' and discount_amount=3.34 and unit_price_snapshot=10"));
        assertTrue(db.read(manager,(c,actor)->SalesLedger.verify(c,"SALE_CONFIRM","SALE-BOX",key,original)));
        System.out.println("SALE-BOX request="+key+" receipt="+original);
    }
    @Test public void preciseVoucherTracesThenDisclosesOnlyOriginalScopeAndKeepsCancelledEvidence() {
        var basket=boxes();sales.confirm(b,"SALE-THREE",basket,sales.quote(b,basket),true,k());
        String draft="AS-SECOND",key=k();
        var row=after.readOriginal(a,draft,"SL-BOX-2",List.of(),key);
        assertEquals(List.of("SL-BOX-2"),row.stream().map(AfterSale.Original::lineId).toList());
        var version=after.draft(a,draft).version();long seq=ordinal();
        assertEquals(row,after.readOriginal(a,draft,"SL-BOX-2",List.of(),key));assertEquals(seq,ordinal());
        var all=after.readOriginal(a,"AS-ALL","SALE-THREE",List.of(),k());assertEquals(3,all.size());
        after.readOriginal(a,draft,"SL-BOX-1",List.of(),k());assertEquals(version,after.draft(a,draft).version());
        assertEquals(row,after.disclose(a,draft,key));assertEquals(2,after.readKeys(a,draft).size());
        refuses(()->after.disclose(b,draft,key),"Draft unavailable");
        long start=ordinal();
        db.faults(point->{if(point.equals("TRACE"))throw new IllegalStateException("trace unavailable");});
        refuses(()->after.readOriginal(a,"AS-FAIL","SALE-THREE",List.of(),k()),"trace unavailable");
        db.faults(null);assertEquals(start,ordinal());assertEquals(0,count("select count(*) from document where document_id='AS-FAIL'"));
        after.cancelDraft(a,draft,version,k());
        refuses(()->after.disclose(a,draft,key),"Draft unavailable");
        assertEquals(2,count("select count(*) from read_trace where draft_id=?",draft));
        assertEquals(1,count("select count(*) from document where document_id=? and status='CANCELLED'",draft));
        after.saveDraft(a,"AS-UNREAD",0,AfterSale.Input.empty(),k());after.cancelDraft(a,"AS-UNREAD",1,k());
        assertEquals(0,count("select count(*) from document where document_id='AS-UNREAD'"));
        System.out.println("voucher="+key+" draft="+draft+" traced scope="+row.get(0).lineId());
    }
    private static AfterSale.Surrender surrender(String id,String original,String mode,int qty){
        return new AfterSale.Surrender(id,original,mode,qty,false,false,"顾客要求","柜台暂存，待交店长");
    }
    private void mixed(boolean refundFirst){
        product("82000401","4.00",3);product("82000402","3.33",1);
        sales.savePromotion(manager,reduction("OFFER-2","12.00","2.00",Set.of("82000401")),0,k());
        var basket=List.of(new Sales.Item("SL-MIX","82000401",3));sales.confirm(b,"SALE-MIX",basket,sales.quote(b,basket),true,k());
        after.readOriginal(a,"AS-MIX","SL-MIX",List.of(),k());
        var exchange=surrender("SUR-E","SL-MIX","EXCHANGE",1);var refund=surrender("SUR-R","SL-MIX","REFUND",2);
        var lines=refundFirst?List.of(refund,exchange):List.of(exchange,refund);
        var input=new AfterSale.Input(lines,List.of(new AfterSale.Outgoing("OUT-MIX","82000402",1,null)));
        var quote=after.preview(a,"AS-MIX",1,input);
        assertEquals(d("3.33"),quote.credit());assertEquals(d("6.67"),quote.refunds());assertEquals(d("-6.67"),quote.net());
        String key=k();String receipt=AfterSaleFixture.counter(after,a,manager,"AS-MIX",1,input,key).confirm();
        assertTrue(db.read(manager,(c,actor)->SalesLedger.verify(c,"AFTERSALE_CONFIRM","AS-MIX",key,receipt)));
        assertEquals(1,count("select count(*) from money_entry where request_key=? and amount_signed=-6.67",key));
        assertEquals(2,count("select count(*) from loss_record k join doc_line l on k.source_line_id=l.line_id where l.document_id='AS-MIX'"));
        assertEquals(0,shelf("82000402"));var exhausted=after.readOriginal(a,"AS-NEXT","SL-MIX",List.of(),k()).get(0);
        assertEquals(0,exhausted.remaining());assertEquals(d("0.00"),exhausted.remainingAmount());
        long prev=ordinal();
        refuses(()->after.preview(a,"AS-NEXT",1,new AfterSale.Input(List.of(surrender("SUR-NEW","SL-MIX","REFUND",1)),List.of())),"Insufficient original entitlement");
        assertEquals(prev,ordinal());
        System.out.println("mixed refundFirst="+refundFirst+" request="+key+" receipt="+receipt);
    }
    @Test public void exchangeThenRefundExhaustsBothQuotas(){mixed(false);}
    @Test public void refundThenExchangeStillCreditsExchangeFirst(){mixed(true);}
    private AfterSale.Input cup(String id,int qty,boolean refund) {
        return new AfterSale.Input(List.of(surrender(id+"-IN","SL-DEMO-01",refund?"REFUND":"EXCHANGE",qty)),
                refund?List.of():List.of(new AfterSale.Outgoing(id+"-OUT","82000004",qty,null)));
    }
    private void prepared(String draft,AfterSale.Input input){
        after.readOriginal(a,draft,"SL-DEMO-01",List.of(),k());after.saveDraft(a,draft,1,input,k());
    }
    private void interrupted(String fault,boolean posted) throws Exception {
        String target="AS-RECOVER",key=k();var input=cup(target,1,false);prepared(target,input);
        AfterSaleFixture.approve(after,a,manager,target,2,input);long prev=ordinal();
        db.close();
        Path log=path.resolveSibling("abrupt-exit.log");
        var child=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-Dfile.encoding=UTF-8",
                "-cp",System.getProperty("surefire.test.class.path",System.getProperty("java.class.path")),
                SaleCrashProbe.class.getName(),path.toString(),target,key,fault)
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        if(!child.waitFor(60,TimeUnit.SECONDS)){child.destroyForcibly();fail("Timed out at "+fault);}
        assertEquals(Files.readString(log),35,child.exitValue());
        login();
        assertEquals(prev+1+(posted?1:0),ordinal()); // the child first claimed the approved handoff
        assertEquals(posted?2:3,shelf("82000004"));
        assertEquals(1,count("select count(*) from read_trace where draft_id=?",target));
        assertEquals(posted?1:0,count("select count(*) from redemption where request_key=?",key));
        boolean durable=!fault.equals("BEFORE_INTENT_COMMIT");
        assertEquals(durable?1:0,count("select count(*) from op_intent where request_key=?",key));
        db.close();login();
        String use=durable?key:k();
        if(!posted) assertEquals(input,after.application(a,target).input());
        String result=durable?after.retry(a,db.read(a,(c,actor)->(String)Sql.one(c,"select canonical_input from op_intent where request_key=?",key).get("CANONICAL_INPUT")),use)
                :after.recoverUnprepared(a,target,key,after.counterPreview(a,target),true,use);
        assertEquals(prev+2+(durable?0:1),ordinal());
        assertEquals(2,shelf("82000004"));assertEquals(1,count("select count(*) from money_entry where document_id=? and amount_signed=2",target));
        assertTrue(db.read(a,(c,actor)->SalesLedger.verify(c,"AFTERSALE_CONFIRM",target,use,result)));
        var remaining=after.readOriginal(a,"AS-CHECK","SL-DEMO-01",List.of(),k()).get(0);
        assertEquals(1,remaining.remaining());assertEquals(d("8.00"),remaining.remainingAmount());
        var changed=new AfterSale.Input(List.of(new AfterSale.Surrender(target+"-IN","SL-DEMO-01","EXCHANGE",1,false,false,"顾客要求","不同去向")),input.outgoing());
        var originalQuote=after.application(a,target).quote();
        refuses(()->after.confirm(a,target,3,changed,originalQuote,true,use),"match");
        System.out.println("fault="+fault+" target="+target+" original="+key+" posted="+use+" receipt="+result);
    }
    @Test public void partialBusinessWriteRollsBackThenOriginalKeyPostsOnce() throws Exception{interrupted("PARTIAL",false);}
    @Test public void lostResponseReplaysOriginalReceiptWithoutAnotherCharge() throws Exception{interrupted("AFTER_COMMIT",true);}
    @Test public void beforeIntentCommitLeavesOnlySavedDraftAndRequiresFreshKey() throws Exception{interrupted("BEFORE_INTENT_COMMIT",false);}

    @Test public void qualityPairUsesOriginalCreditAndZeroSettlementAtChangedCurrentPrice(){
        var orig=inventory.products(manager,"82000003").get(0);
        inventory.saveProduct(manager,k(),new Inventory.ProductEdit(orig.barcode(),orig.name(),orig.unit(),d("10.00"),null,orig.version()));
        var line=new AfterSale.Surrender("IN-Q","SL-DEMO-01","EXCHANGE",1,true,true,null,"Broken handle retained");
        var input=new AfterSale.Input(List.of(line),List.of(new AfterSale.Outgoing("OUT-Q","82000003",1,"IN-Q")));
        prepared("AS-Q",input);
        var quote=after.preview(a,"AS-Q",2,input);assertEquals(d("0.00"),quote.net());
        String key=k();var receipt=AfterSaleFixture.counter(after,a,manager,"AS-Q",2,input,key).confirm();
        assertEquals(1,count("select count(*) from money_entry where request_key=? and amount_signed=0",key));
        assertTrue(db.read(a,(c,actor)->SalesLedger.verify(c,"AFTERSALE_CONFIRM","AS-Q",key,receipt)));
        assertEquals(1,shelf("82000003"));
    }

    @Test public void qualityExchangeRejectsDifferentReplacementSku(){
        rejectsInvalidQualityPair(List.of(new AfterSale.Outgoing("WRONG-SKU","82000004",1,"RETURN-Q")));
    }
    @Test public void qualityExchangeRejectsDifferentReplacementQuantity(){
        rejectsInvalidQualityPair(List.of(new AfterSale.Outgoing("WRONG-COUNT","82000003",2,"RETURN-Q")));
    }
    @Test public void qualityExchangeRejectsDuplicateReplacementForTheSameReturn(){
        rejectsInvalidQualityPair(List.of(new AfterSale.Outgoing("ISSUE-Q","82000003",1,"RETURN-Q"),
                new AfterSale.Outgoing("DUPLICATE","82000003",1,"RETURN-Q")));
    }
    private void rejectsInvalidQualityPair(List<AfterSale.Outgoing> outgoing){
        var returned=new AfterSale.Surrender("RETURN-Q","SL-DEMO-01","EXCHANGE",1,true,true,"Cracked","Counter tray");
        var valid=new AfterSale.Outgoing("ISSUE-Q","82000003",1,returned.lineId());
        var validInput=new AfterSale.Input(List.of(returned),List.of(valid));
        String id="AS-"+outgoing.get(outgoing.size()-1).lineId();
        var input=new AfterSale.Input(List.of(returned),outgoing);
        prepared(id,input);
        String key=k();
        refuses(()->after.preview(a,id,2,input),"Quality exchange must pair");
        var counter=AfterSaleFixture.counter(after,a,manager,id,2,validInput,key);
        long before=ordinal(),shelfBefore=shelf("82000003"),travelBefore=shelf("82000004");
        refuses(()->after.confirm(a,id,counter.version(),input,counter.quote(),true,key),"approved handover");
        assertEquals(before,ordinal());
        assertEquals(0,count("select count(*) from doc_line where document_id=?",id));
        assertEquals(0,count("select count(*) from money_entry where document_id=?",id));
        assertEquals(0,count("select count(*) from redemption where aftersale_id=?",id));
        assertEquals(0,count("select count(*) from op_result where request_key=?",key));
        assertEquals(shelfBefore,shelf("82000003"));assertEquals(travelBefore,shelf("82000004"));
        System.out.println("Rejected explicit quality pair "+id+" key="+key+" ordinal="+before+" shelf="+shelfBefore+"/"+travelBefore);
    }

    @Test public void ordinaryExchangeCombinesTwoSalesAndOnlyCoveredLinesCanBeSettled() {
        product("82000501","4.00",1);product("82000502","6.00",1);product("82000503","12.00",1);
        for(int i=1;i<=2;i++){
            var items=List.of(new Sales.Item("SL-"+i,"8200050"+i,1));
            sales.confirm(b,"SALE-"+i,items,sales.quote(b,items),true,k());
        }
        String draft="AS-COMBINED";after.readOriginal(a,draft,"SL-1",List.of(),k());
        var input=new AfterSale.Input(List.of(surrender("C1","SL-1","EXCHANGE",1),surrender("C2","SL-2","EXCHANGE",1)),
                List.of(new AfterSale.Outgoing("ONE-OUT","82000503",1,null)));
        long start=ordinal();
        refuses(()->after.preview(a,draft,1,input),"Read this original line");
        assertEquals(start,ordinal());
        after.readOriginal(a,draft,"SL-2",List.of(),k());
        var quote=after.preview(a,draft,1,input);assertEquals(d("10.00"),quote.credit());assertEquals(d("2.00"),quote.net());
        String key=k();AfterSaleFixture.counter(after,a,manager,draft,1,input,key).confirm();
        assertEquals(2,count("select count(*) from redemption where request_key=? and effect='CONSUME'",key));
        assertEquals(1,count("select count(*) from replacement where aftersale_id=? and quality_redemption_id is null",draft));
        assertEquals(1,count("select count(*) from money_entry where request_key=? and amount_signed=2",key));
    }

    @Test public void reconciliationReconstructsReceiptTimeQuotasAndDetectsAnAlteredReceipt() throws Exception {
        String id="AS-ORIGINAL",key=k();var input=cup(id,1,false);prepared(id,input);
        var result=AfterSaleFixture.counter(after,a,manager,id,2,input,key).confirm();
        var second=cup("AS-LATER",1,true);prepared("AS-LATER",second);
        AfterSaleFixture.counter(after,a,manager,"AS-LATER",2,second,k()).confirm();
        assertTrue(db.read(a,(c,actor)->SalesLedger.verify(c,"AFTERSALE_CONFIRM",id,key,result)));
        var changed=Store.JSON.readTree(result);
        ((com.fasterxml.jackson.databind.node.ObjectNode)changed.required("dispositions").get(0)).put("remainingAmount",999);
        db.transaction(java.sql.Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,"update op_result set receipt_snapshot=? where request_key=?",changed.toString(),key));
        assertEquals("PENDING",new Finance(db).reconcile(a,"AFTERSALE_CONFIRM",id,key).state());
    }

    private interface Post { void run(); }
    private static boolean outcome(Post post){try{post.run();return true;}catch(RuntimeException ex){System.out.println("Contender outcome "+ex.getMessage());return false;}}
    private void contest(boolean quota,boolean firstRollsBack) throws Exception {
        try(Store second=Store.open(path)){
            var peer=second.login("clerk.a","DemoClerkA26");Post first,other;
            Post completeWinner=()->{};
            if(quota){
                var previous=cup("AS-PREVIOUS",1,true);prepared("AS-PREVIOUS",previous);
                String previousKey=k();
                AfterSaleFixture.counter(after,a,manager,"AS-PREVIOUS",2,previous,previousKey).confirm();
                assertEquals(1,count("select count(*) from redemption where request_key=? and original_sale_line_id='SL-DEMO-01' and amount=8",previousKey));
                System.out.println("Preexisting redemption AS-PREVIOUS request="+previousKey+" consumed 1 unit / 8.00");
                var left=cup("AS-L",1,true);var right=cup("AS-R",1,true);prepared("AS-L",left);prepared("AS-R",right);
                var alt=new AfterSale(second);
                var q1=after.preview(a,"AS-L",2,left);var q2=alt.preview(peer,"AS-R",2,right);
                for(var q:List.of(q1,q2)){
                    assertEquals(1,q.allocations().get(0).beforeQuantity());assertEquals(d("8.00"),q.allocations().get(0).beforeMoney());
                    assertEquals(d("-8.00"),q.net());
                }
                AfterSaleFixture.approve(after,a,manager,"AS-L",2,left);
                var peerManager=second.login("manager.demo","DemoManager26");
                AfterSaleFixture.approve(alt,peer,peerManager,"AS-R",2,right);
                String leftKey=k(),rightKey=k();
                first=()->after.beginHandoff(a,"AS-L",3,leftKey,k());other=()->alt.beginHandoff(peer,"AS-R",3,rightKey,k());
                completeWinner=firstRollsBack?()->alt.confirm(peer,"AS-R",3,right,alt.counterPreview(peer,"AS-R"),true,rightKey):
                        ()->after.confirm(a,"AS-L",3,left,after.counterPreview(a,"AS-L"),true,leftKey);
            }else{
                product("82000601","1.00",1);var l=List.of(new Sales.Item("SL-L","82000601",1));var r=List.of(new Sales.Item("SL-R","82000601",1));
                var alt=new Sales(second);var q1=sales.quote(a,l);var q2=alt.quote(peer,r);
                first=()->sales.confirm(a,"SALE-L",l,q1,true,k());other=()->alt.confirm(peer,"SALE-R",r,q2,true,k());
            }
            var held=new CountDownLatch(1);var release=new CountDownLatch(1);var peerPreparing=new CountDownLatch(1);
            db.faults(point->{if(point.equals("BEFORE_BUSINESS_COMMIT")){held.countDown();try{
                if(!release.await(15,TimeUnit.SECONDS))throw new IllegalStateException("Release timeout");
            }catch(InterruptedException ex){throw new IllegalStateException(ex);}if(firstRollsBack)throw new IllegalStateException("Deliberate holder rollback");}});
            second.faults(point->{if(point.equals(quota?"BEFORE_COUNTER_CLAIM":"BEFORE_INTENT_COMMIT"))peerPreparing.countDown();});
            ExecutorService pool=Executors.newFixedThreadPool(2);long seq=ordinal();
            try{
                Future<Boolean> f=pool.submit(()->outcome(first));assertTrue(held.await(12,TimeUnit.SECONDS));
                Future<Boolean> g=pool.submit(()->outcome(other));assertTrue(peerPreparing.await(12,TimeUnit.SECONDS));
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);boolean waiting=false;
                while(!waiting && System.nanoTime()<deadline){
                    try(var obs=Startup.connect(path,false)){
                        waiting=Sql.count(obs,"select count(*) from syscs_diag.lock_table where state='WAIT'")>0;
                    }
                    if(!waiting) Thread.sleep(20);
                }
                assertTrue("Derby must observe a blocked JDBC transaction",waiting);release.countDown();
                assertEquals(!firstRollsBack,f.get(12,TimeUnit.SECONDS));assertEquals(firstRollsBack,g.get(12,TimeUnit.SECONDS));
            }finally{release.countDown();pool.shutdownNow();db.faults(null);second.faults(null);}
            assertEquals(seq+1,ordinal());
            if(quota) {
                assertEquals(0,count("select count(*) from redemption where aftersale_id in ('AS-L','AS-R')"));
                assertEquals(1,count("select count(*) from aftersale_counter_quota where document_id in ('AS-L','AS-R')"));
                completeWinner.run();assertEquals(seq+2,ordinal());
                String winner=firstRollsBack?"AS-R":"AS-L",loser=firstRollsBack?"AS-L":"AS-R";
                assertEquals(1,count("select count(*) from redemption where aftersale_id='AS-PREVIOUS' and original_sale_line_id='SL-DEMO-01' and amount=8"));
                assertEquals(1,count("select count(*) from money_entry where document_id='AS-PREVIOUS' and amount_signed=-8"));
                assertEquals(1,count("select count(*) from redemption where aftersale_id=? and original_sale_line_id='SL-DEMO-01' and amount=8",winner));
                assertEquals(0,count("select count(*) from redemption where aftersale_id=?",loser));
                assertEquals(1,count("select count(*) from money_entry where document_id=? and amount_signed=-8",winner));
                assertEquals(0,count("select count(*) from money_entry where document_id=?",loser));
                assertEquals(1,count("select count(*) from op_result r join op_intent i on i.request_key=r.request_key where i.kind='AFTERSALE_CONFIRM' and i.target_id in ('AS-L','AS-R')"));
                var finalEntitlement=db.read(a,(c,actor)->SalesDao.original(c,"SL-DEMO-01"));
                assertEquals(0,finalEntitlement.remaining());assertEquals(d("0.00"),finalEntitlement.remainingAmount());
                System.out.println("Contenders started at 1 unit / 8.00, winner="+winner+" loser="+loser+" final=0 / 0.00");
            }else{
                assertEquals(0,shelf("82000601"));assertEquals(1,count("select count(*) from money_entry where amount_signed=1"));
            }
            System.out.println("JDBC contention quota="+quota+" holderRollback="+firstRollsBack+" ordinal="+seq+" -> "+ordinal());
        }
    }
    @Test public void lastShelfUnitWinnerCommitsAndWaitingConnectionIsRejected()throws Exception{contest(false,false);}
    @Test public void lastShelfUnitRemainsAvailableAfterHolderRollsBack()throws Exception{contest(false,true);}
    @Test public void lastOriginalEntitlementWinnerCommitsAndWaiterIsRejected()throws Exception{contest(true,false);}
    @Test public void lastOriginalEntitlementCanBeUsedAfterHolderRollsBack()throws Exception{contest(true,true);}
}
