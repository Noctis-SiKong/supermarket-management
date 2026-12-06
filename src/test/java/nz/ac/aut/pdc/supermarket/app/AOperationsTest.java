package nz.ac.aut.pdc.supermarket.app;

import nz.ac.aut.pdc.fixture.FictionalDependencies;
import nz.ac.aut.pdc.fixture.WindowsMoveHold;
import nz.ac.aut.pdc.infrastructure.*;
import nz.ac.aut.pdc.shared.*;
import nz.ac.aut.pdc.shared.JsonCodec.BusinessRequest;
import nz.ac.aut.pdc.shared.StockEntry.Position;
import nz.ac.aut.pdc.shared.SubmissionPort.CommitReceipt;
import nz.ac.aut.pdc.supermarket.catalog.Product;
import nz.ac.aut.pdc.supermarket.app.AOperations.*;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;
import nz.ac.aut.pdc.supermarket.sales.Pricing;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.nio.file.*;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Real A services and JSON, fictional identity/stock; NOT real IF-07 integration or AC acceptance. */
public class AOperationsTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    FictionalDependencies deps; AOperations a; JsonStore store; IdClock ids; DataRoot root;
    private int acceptedTimes, preparedFiles;
    private JsonStore openStore() throws java.io.IOException {
        return new JsonStore(root, deps, a.validators(), a::validateRecovered, file -> preparedFiles++,
            JsonStore.RecoveryMode.CURRENT, List.of(), () -> { acceptedTimes++; return ids.now(); });
    }
    @Before public void start() throws Exception {
        deps = new FictionalDependencies(); ids = new IdClock(Clock.fixed(Instant.parse("2026-10-20T12:00:00Z"),ZoneOffset.UTC));
        a = new AOperations(ids,deps,deps);
        Path project = temp.newFolder().toPath(); Files.writeString(project.resolve("README.md"), "fixture"); Files.writeString(project.resolve("pom.xml"), "fixture"); Files.createDirectory(project.resolve("docs"));
        root = DataRoot.forProject(project); store = openStore();
    }
    @After public void stop() throws Exception { if (store != null) store.close(); }
    OperationContext op(String kind,Object identity) { return new OperationContext(identity,ids.newRequestKey(),kind,null); }
    Result<SubmissionPort.CommitReceipt> execute(OperationContext op,Object value) {
        BusinessRequest request = BusinessRequest.of(value);
        var prepared = a.prepare(store,op,request);
        if (!prepared.hasValue()) return prepared.failure();
        return store.submit(op,request,prepared.value().workingCopy(),prepared.value().changes());
    }
    void product() {
        var saved = execute(op("PRODUCT_PUT",deps.manager),new ProductPut(new Product("00123456","虚构品牌牛奶","盒",new BigDecimal("3.33"),null),0));
        assertEquals("Product save: " + saved, Result.Status.SUCCESS, saved.status());
    }
    WorkingCopy state() { return store.open(op("INTERNAL_TEST",deps.manager)).value(); }
    @Test public void productMaintenanceAndOpeningRespectRolesAndAlwaysHaveSourceDocument() {
        assertEquals("FORBIDDEN",execute(op("PRODUCT_PUT",deps.clerk),new ProductPut(new Product("00123456","虚构牛奶","盒",new BigDecimal("1.00"),null),0)).code());
        product();
        assertEquals("EVENT_CONFLICT",execute(op("PRODUCT_PUT",deps.manager),new ProductPut(new Product("00123456","重复","盒",new BigDecimal("1.00"),null),0)).code());
        Opening opening = new Opening(new Item("00123456",10),Position.S,"虚构期初来源");
        assertEquals("FORBIDDEN",execute(op("OPENING",deps.clerk),opening).code());
        assertEquals(Result.Status.SUCCESS,execute(op("OPENING",deps.admin),opening).status());
        WorkingCopy state = state(); StockEntry entry = state.records("STOCK_ENTRY").get(0).as(StockEntry.class);
        assertEquals(2,entry.commitOrdinal()); assertEquals(10,entry.quantityDelta());
        DocumentLine line = state.find("DOC_LINE",entry.sourceLineId()).orElseThrow().as(DocumentLine.class);
        assertEquals("OPENING",state.find("DOCUMENT",line.documentId()).orElseThrow().as(DocumentHeader.class).kind());
        assertSame(deps.seenCopy.find("PRODUCT","00123456").orElseThrow().as(Product.class).getClass(),Product.class);
    }
    @Test public void receiptNeedsCorrectionThenSelfReviewApprovesOnlyOnceWithMatchingOrdinal() throws Exception {
        checkReceiptRoute(false);
    }
    @Test public void windowsReceiptCreationCompletesTheSameCallAfterTheCurrentSnapshotIsReleased() throws Exception {
        checkReceiptRoute(true);
    }
    private void checkReceiptRoute(boolean holdCurrent) throws Exception {
        product(); OperationContext create = op("RECEIPT_CREATE",deps.manager);
        ReceiptCreate input = new ReceiptCreate(List.of(new Item("00123456",4)),List.of());
        Prepared prepared = prepareChecked(create,input);
        CommitReceipt created = firstConfirmation(create,prepared,holdCurrent);
        assertEquals(2,created.commitOrdinal());
        String receiptId = ids.entityId(create.requestKey(),"document"), lineId = ids.entityId(create.requestKey(),"line:0");
        assertEquals(1,state().records("DOCUMENT").size());
        assertEquals(1,state().records("RECEIPT").size());
        assertEquals(4,state().find("DOC_LINE",lineId).orElseThrow().as(DocumentLine.class).quantity());
        assertTrue(state().records("STOCK_ENTRY").isEmpty());
        assertEquals(Result.Status.SUCCESS,execute(op("RECEIPT_REVIEW",deps.manager),new ReceiptReview(receiptId,1,false,"修正实收数量",List.of())).status());
        assertTrue(state().records("STOCK_ENTRY").isEmpty());
        assertEquals(Result.Status.SUCCESS,execute(op("RECEIPT_CORRECT",deps.manager),new ReceiptCorrect(receiptId,2,Map.of(lineId,new Item("00123456",3)),"更正为三盒")).status());
        assertEquals(3,state().find("DOC_LINE",lineId).orElseThrow().as(DocumentLine.class).quantity());
        assertTrue(state().records("STOCK_ENTRY").isEmpty());
        OperationContext approve = op("RECEIPT_REVIEW",deps.manager);
        ReceiptReview approval = new ReceiptReview(receiptId,3,true,"无图自审通过",List.of());
        Prepared review = prepareChecked(approve,approval);
        var approved = submit(approve,review);
        assertEquals(approved.toString(),Result.Status.SUCCESS,approved.status());
        assertEquals(5,approved.value().commitOrdinal());
        reopen();
        assertReplay(create,prepared,created);
        assertReplay(approve,review,approved.value());
        assertEquals("INVALID_RECEIPT_STATE",execute(op("RECEIPT_REVIEW",deps.manager),new ReceiptReview(receiptId,4,true,"重复审核",List.of())).code());
        assertEquals(1,state().records("STOCK_ENTRY").size());
        assertEquals(1,state().records("RECEIPT").size());
        assertTrue(state().records("MONEY_ENTRY").isEmpty());
        assertEquals(5,state().baseLast());
        StockEntry entry = state().records("STOCK_ENTRY").get(0).as(StockEntry.class);
        assertEquals(lineId,entry.sourceLineId());
        assertEquals(3,entry.quantityDelta()); assertEquals(Position.W,entry.position()); assertEquals(5,entry.commitOrdinal());
        assertEquals(ids.entityId(approve.requestKey(),"review"),entry.receiptReviewId());
        System.out.printf("receipt route: document=%s line=%s createKey=%s approvalKey=%s "
            + "first=SUCCESS approve=%s code=%s W:0/0/0/+3 stockRows=1 moneyRows=0 reopenedOrdinal=%d%n",
            receiptId,lineId,create.requestKey(),approve.requestKey(),approved.status(),approved.code(),state().baseLast());
    }
    @Test public void saleUsesLegalOpeningMergesLinesAndKeepsSnapshotAfterPriceChangeAndRestart() throws Exception {
        product(); assertEquals(Result.Status.SUCCESS,execute(op("OPENING",deps.manager),new Opening(new Item("00123456",10),Position.S,"虚构期初")).status());
        OperationContext sale = op("SALE",deps.clerk); Sale input = new Sale(List.of(new Item("00123456",1),new Item("00123456",2)),true);
        assertEquals(Result.Status.SUCCESS,execute(sale,input).status());
        assertEquals(1,state().records("SALE_LINE").size());
        Pricing.SaleLineSnapshot line = state().records("SALE_LINE").get(0).as(Pricing.SaleLineSnapshot.class);
        assertEquals(new BigDecimal("9.99"),line.paidAmount());
        assertEquals(Result.Status.SUCCESS,execute(op("PRODUCT_PUT",deps.manager),new ProductPut(new Product("00123456","虚构新名称","盒",new BigDecimal("4.00"),null),1)).status());
        assertEquals(line,state().records("SALE_LINE").get(0).as(Pricing.SaleLineSnapshot.class));
        store.close(); store = new JsonStore(root,deps,a.validators(),a::validateRecovered,ids::now);
        assertEquals(line,state().records("SALE_LINE").get(0).as(Pricing.SaleLineSnapshot.class));
        assertEquals(4,state().baseLast());
    }
    @Test public void paymentAndStockRejectionLeaveNoSaleAndCommitRechecksStock() {
        product(); execute(op("OPENING",deps.manager),new Opening(new Item("00123456",10),Position.S,"虚构期初"));
        assertEquals("PAYMENT_INCOMPLETE",execute(op("SALE",deps.clerk),new Sale(List.of(new Item("00123456",1)),false)).code());
        OperationContext sale = op("SALE",deps.clerk); BusinessRequest request = BusinessRequest.of(new Sale(List.of(new Item("00123456",1)),true));
        var prepared = a.prepare(store,sale,request); assertEquals(Result.Status.PREPARED,prepared.status());
        deps.rejectStock = true;
        assertEquals("INSUFFICIENT_STOCK",store.submit(sale,request,prepared.value().workingCopy(),prepared.value().changes()).code());
        assertEquals(2,state().baseLast()); assertTrue(state().records("SALE").isEmpty()); assertEquals(2,deps.reviews);
    }
    @Test public void alteredCandidateCannotUseUnchangedOriginalRequest() {
        product(); OperationContext sale = op("SALE",deps.clerk); BusinessRequest request = BusinessRequest.of(new Sale(List.of(new Item("00123456",1)),true));
        var prepared = a.prepare(store,sale,request); ChangeSet original = prepared.value().changes();
        ChangeSet tampered = new ChangeSet(original.inserts().stream().filter(r -> !r.table().equals("MONEY_ENTRY")).toList(),original.patches());
        assertEquals("REFERENCE_INVALID",store.submit(sale,request,prepared.value().workingCopy(),tampered).code());
        assertEquals(1,state().baseLast()); assertTrue(state().records("SALE").isEmpty());
    }
    @Test public void fractionalQuantityNeverCoercesToIntegerAndOriginalSaleReadsRemainRestricted() {
        OperationContext bad = op("OPENING",deps.manager);
        assertEquals("INVALID_INPUT",a.prepare(store,bad,new BusinessRequest("{\"item\":{\"barcode\":\"00123456\",\"quantity\":1.5},\"position\":\"S\",\"source\":\"fixture\"}")).code());
        product(); execute(op("OPENING",deps.manager),new Opening(new Item("00123456",5),Position.S,"虚构期初"));
        OperationContext sale = op("SALE",deps.manager); execute(sale,new Sale(List.of(new Item("00123456",1)),true));
        String lineId = ids.entityId(sale.requestKey(),"line:0");
        assertEquals("FORBIDDEN",a.readSaleLine(op("READ",deps.clerk),state(),lineId).code());
        var line = a.readSaleLine(op("READ",deps.admin),state(),lineId);
        assertEquals(Result.Status.VALUE,line.status()); assertEquals(new BigDecimal("3.33"),line.value().paidAmount());
        assertEquals(1,line.value().originalQuantity());
    }
    @Test public void correctionCanAddAndRemoveUnpostedLinesWithoutAlteringPostedFacts() {
        product(); OperationContext create = op("RECEIPT_CREATE",deps.manager);
        execute(create,new ReceiptCreate(List.of(new Item("00123456",4)),List.of()));
        String receiptId = ids.entityId(create.requestKey(),"document"), oldLine = ids.entityId(create.requestKey(),"line:0");
        execute(op("RECEIPT_REVIEW",deps.manager),new ReceiptReview(receiptId,1,false,"重新列明",List.of()));
        String newLine = ids.entityId(ids.newRequestKey(),"corrected-line");
        assertEquals(Result.Status.SUCCESS,execute(op("RECEIPT_CORRECT",deps.manager),new ReceiptCorrect(receiptId,2,Map.of(newLine,new Item("00123456",2)),"替换明细")).status());
        assertTrue(state().find("DOC_LINE",oldLine).isEmpty()); assertTrue(state().find("DOC_LINE",newLine).isPresent());
        assertEquals(3,state().records("DOC_EVENT").size()); assertTrue(state().records("STOCK_ENTRY").isEmpty());
    }
    @Test public void activityExpiryAtCommitRequiresRepricingButKeepsOriginalIntentAndStableIds() throws Exception {
        class MutableClock extends Clock {
            Instant instant = Instant.parse("2026-10-20T15:59:59Z");
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return this; }
            public Instant instant() { return instant; }
        }
        MutableClock clock = new MutableClock();
        store.close(); ids = new IdClock(clock); a = new AOperations(ids,deps,deps); store = new JsonStore(root,deps,a.validators(),a::validateRecovered,ids::now);
        product(); execute(op("OPENING",deps.manager),new Opening(new Item("00123456",5),Position.S,"虚构期初"));
        var promotion = new nz.ac.aut.pdc.supermarket.promotion.Promotion("p",nz.ac.aut.pdc.supermarket.promotion.Promotion.Kind.PERCENT,
            new BigDecimal("50"),null,null,null,"2026-10-20","2026-10-20",Set.of("00123456"));
        assertEquals(Result.Status.SUCCESS,execute(op("PROMOTION_PUT",deps.manager),new PromotionPut(promotion,0)).status());
        OperationContext sale = op("SALE",deps.clerk); BusinessRequest intent = BusinessRequest.of(new Sale(List.of(new Item("00123456",1)),true));
        var prepared = a.prepare(store,sale,intent); String stable = ids.entityId(sale.requestKey(),"line:0");
        clock.instant = Instant.parse("2026-10-20T16:00:00Z");
        assertEquals("STALE_PRICE",store.submit(sale,intent,prepared.value().workingCopy(),prepared.value().changes()).code());
        assertTrue(state().records("SALE").isEmpty());
        var rebuilt = a.prepare(store,sale,intent);
        assertEquals(Result.Status.SUCCESS,store.submit(sale,intent,rebuilt.value().workingCopy(),rebuilt.value().changes()).status());
        assertEquals(new BigDecimal("3.33"),state().find("SALE_LINE",stable).orElseThrow().as(Pricing.SaleLineSnapshot.class).paidAmount());
    }
    @Test public void persistedReceiptAttachmentHashAndOrdinalCorruptionBlockStartup() throws Exception {
        product(); OperationContext create = op("RECEIPT_CREATE",deps.manager); String doc = ids.entityId(create.requestKey(),"document");
        Path image = temp.newFile("fictional.png").toPath();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",image.toFile());
        var attachment = new AttachmentStore(root).importImage(image,doc,0).value();
        assertEquals(Result.Status.SUCCESS,execute(create,new ReceiptCreate(List.of(new Item("00123456",1)),List.of(attachment))).status());
        assertEquals(Result.Status.SUCCESS,execute(op("RECEIPT_REVIEW",deps.manager),new ReceiptReview(doc,1,true,"虚构文件",List.of())).status());
        store.close(); byte[] saved = Files.readAllBytes(root.resolve(attachment.relativePath()));
        Path current = root.resolve("snapshot.json");
        byte[] committed = Files.readAllBytes(current);
        byte[] corrupted = saved.clone(); corrupted[corrupted.length-1] ^= 1; Files.write(root.resolve(attachment.relativePath()),corrupted);
        try { new JsonStore(root,deps,a.validators(),a::validateRecovered,ids::now).close(); fail(); }
        catch (java.io.IOException expected) { assertTrue(expected.getMessage().contains("RECOVERY_WRITE_BLOCKED")); }
        assertRecoveryBlockedByAttachment(committed);
        Files.delete(root.resolve(attachment.relativePath()));
        assertRecoveryBlockedByAttachment(committed);
        Files.write(root.resolve(attachment.relativePath()),saved);
        String snapshot = Files.readString(root.resolve("snapshot.json"));
        assertTrue(snapshot.contains("\"last_commit_ordinal\":3"));
        Files.writeString(root.resolve("snapshot.json"),snapshot.replace("\"last_commit_ordinal\":3","\"last_commit_ordinal\":2"));
        try { new JsonStore(root,deps,a.validators(),a::validateRecovered,ids::now).close(); fail(); }
        catch (java.io.IOException expected) { assertTrue(expected.getMessage().contains("RECOVERY_WRITE_BLOCKED")); }
        Files.writeString(root.resolve("snapshot.json"),snapshot);
        store = new JsonStore(root,deps,a.validators(),a::validateRecovered,ids::now); assertEquals(3,state().baseLast());
    }
    private void assertRecoveryBlockedByAttachment(byte[] committed) throws Exception {
        var failure = assertThrows(java.io.IOException.class, () -> {
            try (var ignored = new JsonStore(root,deps,a.validators(),a::validateRecovered,
                    p -> {},JsonStore.RecoveryMode.PREVIOUS,List.of())) { }
        });
        assertTrue(failure.toString(),failure.getMessage().contains("RECOVERY_WRITE_BLOCKED"));
        assertArrayEquals(committed,Files.readAllBytes(root.resolve("snapshot.json")));
    }

    @Test public void promotedSaleKeepsOriginalActivityAndAllocationAfterActivityEditAndRestart() throws Exception {
        checkPromotedSaleRoute(false);
    }
    @Test public void windowsPromotedSaleCompletesTheSameCallAfterTheCurrentSnapshotIsReleased() throws Exception {
        checkPromotedSaleRoute(true);
    }
    private void checkPromotedSaleRoute(boolean holdCurrent) throws Exception {
        stockFiveWithNinetyPercentOffer();
        OperationContext sale = op("SALE",deps.clerk);
        Prepared prepared = prepareChecked(sale,new Sale(List.of(new Item("00123456",3)),true));
        CommitReceipt receipt = firstConfirmation(sale,prepared,holdCurrent);
        assertEquals(4,receipt.commitOrdinal());
        var snapshot = assertSaleLedger(sale,4);
        var edit = execute(op("PROMOTION_PUT",deps.manager),new PromotionPut(percentOffer("50"),1));
        assertEquals(edit.toString(),Result.Status.SUCCESS,edit.status());
        reopen();
        assertEquals(0,new BigDecimal("50").compareTo(state().find("PROMOTION","p").orElseThrow().as(Promotion.class).payPercent()));
        assertReplay(sale,prepared,receipt);
        assertEquals(snapshot,assertSaleLedger(sale,5));
    }

    @Test public void windowsPersistentSaleReplacementDenialKeepsOldAccountsUntilAnExplicitSameKeyRetry() throws Exception {
        stockFiveWithNinetyPercentOffer();
        var sale = op("SALE",deps.clerk);
        var input = new Sale(List.of(new Item("00123456",3)),true);
        Path current = root.resolve("snapshot.json");
        byte[] before = Files.readAllBytes(current);
        var old = state();
        Prepared prepared = prepareChecked(sale,input);
        try (var hold = WindowsMoveHold.untilClosed(current,"CURRENT")) {
            long start = System.nanoTime();
            var failed = submit(sale,prepared);
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            assertEquals(failed.toString(),Result.Status.FAILED,failed.status());
            assertEquals("PERSISTENCE_FAILED",failed.code());
            hold.assertRefused();
            assertTrue("Attempts: " + hold.refusedAttempts(),hold.refusedAttempts() > 1);
            assertTrue("One-second replacement deadline; returned after " + elapsedMs + " ms",
                elapsedMs >= 950 && elapsedMs < 6000);
            assertArrayEquals(before,Files.readAllBytes(current));
            System.out.printf("held sale: request=%s step=CURRENT refusals=%d elapsedMs=%d status=%s code=%s "
                    + "beforeSha=%s currentSha=%s ordinal=%d%n",
                sale.requestKey(),hold.refusedAttempts(),elapsedMs,failed.status(),failed.code(),
                JsonCodec.hash(before),JsonCodec.hash(Files.readAllBytes(current)),state().baseLast());
            assertEquals(Result.Status.NOT_FOUND,store.lookupResult(sale,prepared.request()).status());
            assertEquals(old.allRecords(),state().allRecords());
        }
        reopen();
        assertEquals(old.allRecords(),state().allRecords());
        assertEquals(3,state().baseLast());
        assertTrue(state().records("SALE").isEmpty());
        assertTrue(state().records("MONEY_ENTRY").isEmpty());
        assertEquals(Result.Status.NOT_FOUND,store.lookupResult(sale,prepared.request()).status());
        System.out.printf("reopened before explicit retry: request=%s result=NOT_FOUND ordinal=%d saleDocs=0 moneyRows=0 shelf=5%n",
            sale.requestKey(),state().baseLast());
        Prepared retry = prepareChecked(sale,input);
        CommitReceipt receipt = firstConfirmation(sale,retry,false);
        assertArrayEquals(before,Files.readAllBytes(root.resolve("previous.json")));
        reopen();
        assertReplay(sale,retry,receipt);
        assertSaleLedger(sale,4);
    }

    private void stockFiveWithNinetyPercentOffer() {
        product();
        var opening = execute(op("OPENING",deps.manager),new Opening(new Item("00123456",5),Position.S,"虚构期初"));
        assertEquals("Shelf opening: " + opening,Result.Status.SUCCESS,opening.status());
        var offer = execute(op("PROMOTION_PUT",deps.manager),new PromotionPut(percentOffer("90"),0));
        assertEquals("Promotion save: " + offer,Result.Status.SUCCESS,offer.status());
        assertEquals(3,state().baseLast());
        assertEquals(1,state().records("STOCK_ENTRY").size());
        StockEntry entry = state().records("STOCK_ENTRY").get(0).as(StockEntry.class);
        assertEquals(Position.S,entry.position());
        assertEquals(5,entry.quantityDelta());
    }
    private Promotion percentOffer(String percent) {
        return new Promotion("p",Promotion.Kind.PERCENT,new BigDecimal(percent),null,null,1,
            "2026-10-20","2026-10-20",Set.of("00123456"));
    }
    private Pricing.SaleLineSnapshot assertSaleLedger(OperationContext sale,long expectedLast) {
        WorkingCopy current = state();
        assertEquals(expectedLast,current.baseLast());
        String document = ids.entityId(sale.requestKey(),"document"), line = ids.entityId(sale.requestKey(),"line:0");
        assertEquals(1,current.records("SALE").size());
        assertEquals(1,current.records("SALE_LINE").size());
        assertEquals("SALE",current.find("DOCUMENT",document).orElseThrow().as(DocumentHeader.class).kind());
        assertEquals(new DocumentLine(line,document,"SALE","00123456",3),
            current.find("DOC_LINE",line).orElseThrow().as(DocumentLine.class));
        var snapshot = current.find("SALE_LINE",line).orElseThrow().as(Pricing.SaleLineSnapshot.class);
        assertTrue(snapshot.promotionApplicable());
        assertEquals("p",snapshot.promotionSnapshot().promotionId());
        assertEquals(0,new BigDecimal("90").compareTo(snapshot.promotionSnapshot().payPercent()));
        assertEquals(new BigDecimal("9.99"),snapshot.grossAmount());
        assertEquals(new BigDecimal("1.00"),snapshot.discountAmount());
        assertEquals(new BigDecimal("8.99"),snapshot.paidAmount());
        assertEquals(1,current.records("MONEY_ENTRY").size());
        MoneyEntry payment = current.records("MONEY_ENTRY").get(0).as(MoneyEntry.class);
        assertEquals(document,payment.documentId()); assertEquals(sale.requestKey(),payment.requestKey());
        assertEquals(snapshot.paidAmount(),payment.amountSigned());
        var stock = current.records("STOCK_ENTRY").stream().map(r -> r.as(StockEntry.class)).toList();
        assertEquals(2,stock.size());
        assertTrue(stock.stream().allMatch(e -> e.position() == Position.S));
        assertEquals(2,stock.stream().mapToInt(StockEntry::quantityDelta).sum());
        assertEquals(1L,stock.stream().filter(e -> e.quantityDelta() == -3 && e.sourceLineId().equals(line)
            && e.commitOrdinal() == 4).count());
        System.out.printf("sale ledger: document=%s line=%s request=%s saleDocs=1 "
            + "shelfIssue=-3 remaining=2 moneyRows=1 paid=%s discount=%s ordinal=%d%n",
            document,line,sale.requestKey(),payment.amountSigned(),snapshot.discountAmount(),current.baseLast());
        return snapshot;
    }
    private void reopen() throws java.io.IOException {
        store.close();
        store = openStore();
    }
    private Prepared prepareChecked(OperationContext op,Object input) {
        var result = a.prepare(store,op,BusinessRequest.of(input));
        assertEquals(result.toString(),Result.Status.PREPARED,result.status());
        return result.value();
    }
    private Result<CommitReceipt> submit(OperationContext op,Prepared prepared) {
        return store.submit(op,prepared.request(),prepared.workingCopy(),prepared.changes());
    }
    private CommitReceipt firstConfirmation(OperationContext op,Prepared prepared,boolean holdCurrent) throws Exception {
        int times = acceptedTimes, files = preparedFiles;
        Result<CommitReceipt> result;
        if (holdCurrent) {
            Path current = root.resolve("snapshot.json");
            byte[] old = Files.readAllBytes(current);
            try (var hold = WindowsMoveHold.untilRefused(current,"CURRENT")) {
                result = submit(op,prepared);
                hold.assertRefused();
            }
            byte[] previous = Files.readAllBytes(root.resolve("previous.json"));
            assertArrayEquals(old,previous);
            System.out.printf("replacement: operation=%s request=%s beforeSha=%s previousSha=%s currentSha=%s%n",
                op.operation(),op.requestKey(),JsonCodec.hash(old),JsonCodec.hash(previous),JsonCodec.hash(Files.readAllBytes(current)));
        } else {
            result = submit(op,prepared);
        }
        System.out.printf("first confirmation: operation=%s held=%s request=%s status=%s code=%s ordinal=%s%n",
            op.operation(),holdCurrent,op.requestKey(),result.status(),result.code(),
            result.hasValue() ? result.value().commitOrdinal() : "none");
        assertEquals(result.toString(),Result.Status.SUCCESS,result.status());
        assertFalse(result.value().replayed());
        assertEquals(op.requestKey(),result.value().requestKey());
        assertEquals(times+1,acceptedTimes);
        assertEquals(files+1,preparedFiles);
        if (holdCurrent) {
            System.out.printf("one accepted time and one prepared snapshot for %s request=%s ordinal=%d%n",
                op.operation(),op.requestKey(),result.value().commitOrdinal());
        }
        return result.value();
    }
    private void assertReplay(OperationContext op,Prepared prepared,CommitReceipt original) throws Exception {
        Path current = root.resolve("snapshot.json");
        byte[] before = Files.readAllBytes(current);
        assertEquals(original.replay(),store.lookupResult(op,prepared.request()).value());
        var repeated = submit(op,prepared);
        assertEquals(repeated.toString(),Result.Status.SUCCESS,repeated.status());
        assertEquals(original.replay(),repeated.value());
        assertArrayEquals(before,Files.readAllBytes(current));
        System.out.printf("replay: operation=%s request=%s status=%s commitOrdinal=%d persistedOrdinal=%d sameSnapshot=true%n",
            op.operation(),op.requestKey(),repeated.status(),repeated.value().commitOrdinal(),state().baseLast());
    }
}
