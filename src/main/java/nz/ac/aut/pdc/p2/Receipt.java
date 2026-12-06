package nz.ac.aut.pdc.p2;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.util.*;
import static nz.ac.aut.pdc.p2.InventoryDao.*;

/** One receipt number across draft, submitted versions, each recount round and the warehouse posting. */
public final class Receipt {
    public record Line(String id,String barcode,int quantity) {}
    public record Slot(String id,int version,String format,int length,String digest) {
        public static Slot selected(String id,int version,ReceiptImage image) {
            return new Slot(id,version,image.format(),image.length(),image.digest());
        }
    }
    public record Form(List<Line> lines,String note,List<Slot> images) {
        public Form {lines=List.copyOf(lines); images=List.copyOf(images); note=note==null?"":note;}
    }
    public record View(String id,long version,String status,String registrar,String round,String assigned,String opinion,
                       long returnedVersion,Form form,java.time.LocalDate registrationDay,long formVersion) {}
    enum CorrectionState { CURRENT, UPDATED, ENDED }
    public record Saved(String document,long version,String state,String review,List<String> postings) {}
    private final Store store;
    private static final ObjectMapper JSON=new ObjectMapper();
    public Receipt(Store store) {this.store=store;}

    static View load(Connection c,String id) throws Exception {
        var receipt=find(c,id);
        require(receipt!=null,"Receipt unavailable","收货单不可用");
        return receipt;
    }
    private static View find(Connection c,String id) throws Exception {
        var h=Sql.one(c,"SELECT D.*,R.CURRENT_RETURN_REVIEW_ID,V.CORRECTION_ACTOR_ID,V.OPINION,V.REVIEWED_VERSION FROM DOCUMENT D JOIN RECEIPT R ON D.DOCUMENT_ID=R.DOCUMENT_ID LEFT JOIN RECEIPT_REVIEW V ON V.REVIEW_ID=R.CURRENT_RETURN_REVIEW_ID AND V.RECEIPT_ID=R.DOCUMENT_ID AND V.DECISION='RETURN' WHERE D.DOCUMENT_ID=?",id);
        if(h.isEmpty())return null;
        return new View(id,number(h,"VERSION"),str(h,"STATUS"),str(h,"CREATED_BY"),str(h,"CURRENT_RETURN_REVIEW_ID"),str(h,"CORRECTION_ACTOR_ID"),str(h,"OPINION"),
                h.get("REVIEWED_VERSION")==null?0:number(h,"REVIEWED_VERSION"),JSON.readValue(str(h,"DRAFT_INPUT"),Form.class),DocumentChoice.businessDate(h.get("CREATED_AT")),number(h,"VERSION"));
    }
    static boolean corrector(Store.Actor a,View v) {
        if (!"NEEDS_CORRECTION".equals(v.status()) || v.round()==null) return false;
        return v.assigned()==null ? a.role().equals("MANAGER") && a.id().equals(v.registrar()) : a.role().equals("CLERK") && a.id().equals(v.assigned());
    }
    /** Check the original editor grant and version together without disclosing another round's form. */
    CorrectionState checkCorrection(Store.Session session,String id,String round,long version) {
        return store.read(session,(c,actor)->{
            store.hit("RECEIPT_CORRECTION_RECHECK");
            var current=find(c,id);
            if(current==null || !Objects.equals(round,current.round()) || !corrector(actor,current))return CorrectionState.ENDED;
            return current.version()==version ? CorrectionState.CURRENT : CorrectionState.UPDATED;
        });
    }
    static void readAccess(Store.Actor a,View v) {
        boolean initialDraft=v.status().equals("DRAFT");
        if ((initialDraft && !(a.role().equals("MANAGER") && a.id().equals(v.registrar()))) || (a.role().equals("CLERK") && !corrector(a,v)))
            throw new SecurityException("This account cannot view this receipt / 当前账号无权查看该收货单");
    }
    static void editAccess(Store.Actor a,View v,String round) {
        boolean own=v.status().equals("DRAFT") && a.role().equals("MANAGER") && a.id().equals(v.registrar());
        if (!Objects.equals(v.round(),round) || !(own || corrector(a,v)))
            throw new SecurityException("This receipt or correction round is unavailable / 当前账号无权编辑此收货单或补正回合已结束");
    }
    static boolean awaitingAnotherCorrector(Store.Actor actor,View v){
        return "NEEDS_CORRECTION".equals(v.status()) && !corrector(actor,v);
    }
    public View open(Store.Session session,String id) {
        return store.read(session,(c,actor)->{
            var v=load(c,id);readAccess(actor,v);
            if(!awaitingAnotherCorrector(actor,v))return v;
            // The return status and assignment are current. A reviewer still sees the
            // submitted goods and image manifest until the corrector actually resubmits.
            var submitted=Sql.one(c,"SELECT detail_snapshot FROM doc_event WHERE document_id=? AND version=? "
                    +"AND action IN ('SUBMIT','RESUBMIT')",id,v.returnedVersion());
            require(!submitted.isEmpty(),"Submitted receipt version unavailable","无法读取已送审版本");
            var form=JSON.readValue(str(submitted,"DETAIL_SNAPSHOT"),Form.class);
            return new View(id,v.version(),v.status(),v.registrar(),v.round(),v.assigned(),v.opinion(),
                    v.returnedVersion(),form,v.registrationDay(),v.returnedVersion());
        });
    }
    public List<String> list(Store.Session s,String status) {
        return choices(s,status).stream().map(DocumentChoice::id).toList();
    }
    List<DocumentChoice> choices(Store.Session s,String status) {
        return store.read(s,(c,a)->{
            String sql="SELECT D.DOCUMENT_ID,D.CREATED_AT,D.DRAFT_INPUT FROM DOCUMENT D JOIN RECEIPT R ON R.DOCUMENT_ID=D.DOCUMENT_ID LEFT JOIN RECEIPT_REVIEW V ON V.REVIEW_ID=R.CURRENT_RETURN_REVIEW_ID WHERE D.STATUS=?";
            List<Map<String,Object>> rows;
            if(status.equals("DRAFT")) {
                if(!a.role().equals("MANAGER"))return List.of();
                rows=Sql.rows(c,sql+" AND D.CREATED_BY=? ORDER BY D.CREATED_AT DESC",status,a.id());
            } else if(status.equals("NEEDS_CORRECTION")){
                if(a.role().equals("ADMIN"))return List.of();
                String owner=a.role().equals("CLERK")?" AND V.CORRECTION_ACTOR_ID=?":" AND V.CORRECTION_ACTOR_ID IS NULL AND D.CREATED_BY=?";
                rows=Sql.rows(c,sql+owner+" ORDER BY D.CREATED_AT DESC",status,a.id());
            } else {
                if(a.role().equals("CLERK"))return List.of();
                rows=Sql.rows(c,sql+" ORDER BY D.CREATED_AT DESC",status);
            }
            // The draft form retains the submitted line order, even when line IDs sort differently.
            var codesByReceipt=new LinkedHashMap<String,List<String>>();
            var firstCodes=new LinkedHashSet<String>();
            for(var row:rows){
                var form=JSON.readValue(str(row,"DRAFT_INPUT"),Form.class);
                var codes=form.lines().stream().map(Line::barcode).distinct().toList();
                codesByReceipt.put(str(row,"DOCUMENT_ID"),codes);
                if(!codes.isEmpty())firstCodes.add(codes.get(0));
            }
            var products=InventoryDao.productsByBarcode(c,firstCodes);
            var choices=new ArrayList<DocumentChoice>();
            for(var row:rows){
                String id=str(row,"DOCUMENT_ID");
                var codes=codesByReceipt.get(id);
                var first=codes.isEmpty()?null:products.get(codes.get(0));
                int others=codes.size()-1;
                choices.add(new DocumentChoice(id,DocumentKind.RECEIPT,DocumentChoice.businessDate(row.get("CREATED_AT")),status,
                        first==null?"No product recorded":first.displayName(false)+(others>0?" + "+others+" other product"+(others==1?"":"s"):""),
                        first==null?"暂无商品":first.displayName(true)+(others>0?" 等 "+codes.size()+" 种商品":"")));
            }
            return List.copyOf(choices);
        });
    }
    public List<Map<String,Object>> history(Store.Session s,String id) {
        return store.read(s,(c,a)->{
            View v=load(c,id);readAccess(a,v);
            String q="SELECT E.VERSION,E.ACTION,E.ACTOR_ID,E.OCCURRED_AT,E.DETAIL_SNAPSHOT,V.OPINION,V.CORRECTION_ACTOR_ID FROM DOC_EVENT E LEFT JOIN RECEIPT_REVIEW V ON V.RECEIPT_ID=E.DOCUMENT_ID AND V.REVIEWED_VERSION+1=E.VERSION WHERE E.DOCUMENT_ID=?";
            // A saved-only revision belongs to its editor. Reviewed content is available on
            // its own submission/review event, including when it used the same image bytes.
            q+=" AND (E.ACTION NOT IN ('SAVE_DRAFT','SAVE_CORRECTION') OR E.ACTOR_ID=?)";
            if(a.role().equals("CLERK"))return Sql.rows(c,q+" AND E.VERSION>=? ORDER BY E.VERSION",id,a.id(),v.returnedVersion());
            if(awaitingAnotherCorrector(a,v))return Sql.rows(c,q+" AND E.VERSION<=? ORDER BY E.VERSION",id,a.id(),v.returnedVersion()+1);
            return Sql.rows(c,q+" ORDER BY E.VERSION",id,a.id());
        });
    }
    public byte[] readImage(Store.Session s,String id,long version,int slot) {
        return store.read(s,(c,a)->{
            View v=load(c,id);readAccess(a,v);
            if(awaitingAnotherCorrector(a,v) && version>v.returnedVersion()+1)
                throw new SecurityException("This correction has not been resubmitted / 本轮补正尚未重新送审");
            require(!a.role().equals("CLERK") || version>=v.returnedVersion(),"Outside this correction round","无权读取其他回合的原图");
            try(var q=c.prepareStatement("SELECT A.IMAGE_BYTES,A.CONTENT_HASH,A.SIZE_BYTES FROM DOC_EVENT E JOIN RECEIPT_IMAGE_SLOT S ON S.EVENT_ID=E.EVENT_ID JOIN ATTACHMENT A ON A.ATTACHMENT_ID=S.ATTACHMENT_ID AND A.IMAGE_VERSION=S.IMAGE_VERSION WHERE E.DOCUMENT_ID=? AND E.VERSION=? AND S.SLOT_NO=? AND A.RECEIPT_ID=E.DOCUMENT_ID "
                    +"AND (E.ACTION NOT IN ('SAVE_DRAFT','SAVE_CORRECTION') OR E.ACTOR_ID=?)")) {
                q.setString(1,id);q.setLong(2,version);q.setInt(3,slot);q.setString(4,a.id());
                try(var r=q.executeQuery()) {
                    require(r.next(),"Image unavailable in this version","此版本没有该图");byte[] bytes=r.getBytes(1);
                    require(bytes.length==r.getInt(3) && ReceiptImage.hash(bytes).equals(r.getString(2)),"Image integrity check failed","原图校验失败");return bytes;
                }
            }
        });
    }
    /** Buffers are the actual selected originals. The durable intent stores ID/version, length and hash only. */
    public String save(Store.Session s,String key,String id,long version,String round,Form form,Map<String,ReceiptImage> buffers) {
        return save(s,key,id,version,round,form,buffers,null);
    }
    public String save(Store.Session s,String key,String id,long version,String round,Form form,Map<String,ReceiptImage> buffers,String replaces) {
        require(form.images().size()<=3,"Select at most three images","每版最多三张图片");
        Map<String,ReceiptImage> originals=Map.copyOf(buffers);
        var input=new Edit(version,round,form);
        return store.write(s,key,"RECEIPT_SAVE",id,input,replaces,tx->{
            View prior=null;String state="DRAFT";
            if(version==0) {
                role(tx.actor(),"MANAGER");
                require(round==null && Sql.one(tx.c(),"SELECT DOCUMENT_ID FROM DOCUMENT WHERE DOCUMENT_ID=?",id).isEmpty(),"Receipt number already exists","收货号已存在");
                doc(tx.c(),tx.time(),id,"RECEIPT",state,tx.actor().id(),null,Store.json(form),false);
                Sql.update(tx.c(),"INSERT INTO RECEIPT (DOCUMENT_ID) VALUES (?)",id);
            } else {
                prior=load(tx.c(),id);editAccess(tx.actor(),prior,round);version(prior,version);state=prior.status();
                Sql.update(tx.c(),"UPDATE DOCUMENT SET VERSION=VERSION+1,DRAFT_INPUT=? WHERE DOCUMENT_ID=?",Store.json(form),id);
            }
            checkLines(tx.c(),form,false);
            String ev=event(tx.c(),tx.time(),id,version+1,"NEEDS_CORRECTION".equals(state)?"SAVE_CORRECTION":"SAVE_DRAFT",tx.actor().id(),Store.json(form));
            saveImages(tx.c(),ev,id,prior,form,originals);
            return Store.json(new Saved(id,version+1,state,round,List.of()));
        });
    }
    private record Edit(long version,String round,Form form) {}
    static void version(View v,long n) {require(v.version()==n,"Receipt has changed. Reopen current details","收货单已更新，请重新打开");}
    private static void checkLines(Connection c,Form f,boolean submitting) throws Exception {
        if(submitting) require(!f.lines().isEmpty(),"Enter at least one delivery line","请录入至少一条到货明细");
        Set<String> ids=new HashSet<>();
        for(var l:f.lines()){
            text(l.id(),"Missing line number","缺少明细号");require(ids.add(l.id()),"Duplicate line ID","明细号重复");
            if(submitting || (l.barcode()!=null&&!l.barcode().isBlank())) Inventory.product(c,l.barcode());
            if(submitting || l.quantity()!=0) units(l.quantity());
        }
    }
    private static void saveImages(Connection c,String event,String id,View prior,Form f,Map<String,ReceiptImage> bytes) throws Exception {
        Set<String> seen=new HashSet<>();int slot=0;
        List<Slot> previous=prior==null?List.of():prior.form().images();
        for(Slot ref:f.images()) {
            require(seen.add(ref.id()),"Duplicate image ID","图片编号重复");
            ReceiptImage image=bytes.get(ref.id());
            if(image!=null) {
                int prev=previous.stream().filter(p->p.id().equals(ref.id())).mapToInt(Slot::version).findFirst().orElse(0);
                require(ref.equals(Slot.selected(ref.id(),prev+1,image)),"Selected bytes differ from the prepared image: "+image.name(),"所选文件与原请求中的图片不同 "+image.name());
                try(var q=c.prepareStatement("INSERT INTO ATTACHMENT(ATTACHMENT_ID,IMAGE_VERSION,RECEIPT_ID,FORMAT,SIZE_BYTES,CONTENT_HASH,IMAGE_BYTES) VALUES (?,?,?,?,?,?,?)")){
                    q.setString(1,ref.id());q.setInt(2,ref.version());q.setString(3,id);q.setString(4,ref.format());q.setInt(5,ref.length());q.setString(6,ref.digest());q.setBytes(7,image.bytes());q.executeUpdate();
                }
            } else require(previous.contains(ref),"Select the original matching image","请重新选择与原请求匹配的原图");
            slot(c,event,++slot,ref);
        }
        require(seen.containsAll(bytes.keySet()),"Unmatched selected image","有图片未列入本次保存");
    }
    private static void slot(Connection c,String ev,int n,Slot s) throws Exception {
        Sql.update(c,"INSERT INTO RECEIPT_IMAGE_SLOT(EVENT_ID,SLOT_NO,ATTACHMENT_ID,IMAGE_VERSION) VALUES (?,?,?,?)",ev,n,s.id(),s.version());
    }
    private static void manifest(Connection c,String event,Form f) throws Exception {
        int i=0;for(var image:f.images())slot(c,event,++i,image);
    }
    private record ReviewInput(long version,String round,String opinion,String assigned) {}
    public String submit(Store.Session s,String key,String id,long v,String round) {
        return transition(s,key,id,v,round,round==null?"SUBMIT":"RESUBMIT","",null);
    }
    public String returnForCorrection(Store.Session s,String key,String id,long v,String opinion,String assigned) {
        text(opinion,"Enter a return comment","请输入退回意见");return transition(s,key,id,v,null,"RETURN",opinion,assigned);
    }
    public String approve(Store.Session s,String key,String id,long v,String opinion) {
        return transition(s,key,id,v,null,"APPROVE",opinion==null?"":opinion,null);
    }
    private String transition(Store.Session s,String key,String id,long n,String round,String action,String opinion,String assigned) {
        return store.write(s,key,"RECEIPT_"+action,id,new ReviewInput(n,round,opinion,assigned),tx->{
            View v=load(tx.c(),id);
            boolean review=action.equals("RETURN") || action.equals("APPROVE");
            if(review) role(tx.actor(),"MANAGER","ADMIN"); else editAccess(tx.actor(),v,round);
            version(v,n);
            String state,reviewId=null;
            List<String> postings=new ArrayList<>();
            if(review) {
                require(v.status().equals("PENDING_REVIEW"),"Receipt must be pending review","只能审核当前待审版本");
                if(assigned!=null) require(!Sql.one(tx.c(),"SELECT ACCOUNT_ID FROM ACCOUNT WHERE ACCOUNT_ID=? AND ROLE='CLERK'",assigned).isEmpty(),"Choose a current clerk","请选择有效店员");
                reviewId=Store.id("RV");state=action.equals("RETURN")?"NEEDS_CORRECTION":"APPROVED";
                Sql.update(tx.c(),"INSERT INTO RECEIPT_REVIEW(REVIEW_ID,RECEIPT_ID,REVIEWER_ID,REVIEWED_VERSION,REVIEWED_AT,DECISION,OPINION,CORRECTION_ACTOR_ID) VALUES (?,?,?,?,?,?,?,?)",
                        reviewId,id,tx.actor().id(),n,tx.time(),action,opinion,assigned);
                if(state.equals("APPROVED")) {
                    for(var l:v.form().lines())postings.add(movement(tx,l.id(),"W",l.quantity(),"RECEIVE-"+l.id(),reviewId,null,null));
                    Sql.update(tx.c(),"UPDATE DOCUMENT SET CONFIRMED_BY=?,CONFIRMED_AT=? WHERE DOCUMENT_ID=?",tx.actor().id(),tx.time(),id);
                }
            } else {
                checkLines(tx.c(),v.form(),true);
                if(round!=null)text(v.form().note(),"Explain the recount before resubmission","请填写补正说明后重提");
                state="PENDING_REVIEW";
                Sql.update(tx.c(),"DELETE FROM DOC_LINE WHERE DOCUMENT_ID=?",id);
                for(var l:v.form().lines())line(tx.c(),l.id(),id,"RECEIPT",l.barcode(),l.quantity(),null);
            }
            Sql.update(tx.c(),"UPDATE RECEIPT SET CURRENT_RETURN_REVIEW_ID=? WHERE DOCUMENT_ID=?",state.equals("NEEDS_CORRECTION")?reviewId:null,id);
            Sql.update(tx.c(),"UPDATE DOCUMENT SET STATUS=?,VERSION=VERSION+1 WHERE DOCUMENT_ID=?",state,id);
            String ev=event(tx.c(),tx.time(),id,n+1,action,tx.actor().id(),Store.json(v.form()));manifest(tx.c(),ev,v.form());
            return Store.json(new Saved(id,n+1,state,reviewId,postings));
        });
    }
    public String discardDraft(Store.Session s,String key,String id,long n) {
        return store.write(s,key,"RECEIPT_DISCARD",id,n,tx->{
            View v=load(tx.c(),id);editAccess(tx.actor(),v,null);version(v,n);
            require(v.status().equals("DRAFT"),"Only an initial draft can be discarded","仅可放弃首次送审前的草稿");
            Sql.update(tx.c(),"DELETE FROM RECEIPT_IMAGE_SLOT WHERE EVENT_ID IN (SELECT EVENT_ID FROM DOC_EVENT WHERE DOCUMENT_ID=?)",id);
            Sql.update(tx.c(),"DELETE FROM ATTACHMENT WHERE RECEIPT_ID=?",id);
            Sql.update(tx.c(),"DELETE FROM DOC_EVENT WHERE DOCUMENT_ID=?",id);
            Sql.update(tx.c(),"DELETE FROM RECEIPT WHERE DOCUMENT_ID=?",id);
            Sql.update(tx.c(),"UPDATE OP_RESULT SET DOCUMENT_ID=NULL WHERE DOCUMENT_ID=?",id);
            Sql.update(tx.c(),"UPDATE OP_INTENT SET DRAFT_ID=NULL WHERE DRAFT_ID=?",id);
            Sql.update(tx.c(),"DELETE FROM DOCUMENT WHERE DOCUMENT_ID=?",id);
            return Store.json(new Saved(id,n+1,"DISCARDED",null,List.of()));
        });
    }
}

