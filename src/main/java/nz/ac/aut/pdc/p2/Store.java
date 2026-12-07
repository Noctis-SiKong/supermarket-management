package nz.ac.aut.pdc.p2;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/** Application transaction owner. Sessions contain only opaque, revocable references. */
public final class Store implements AutoCloseable {
    public record Session(String token) {}
    public record Actor(String id,String role) {}
    record Tx(Connection c,Actor actor,String key,String target,long ordinal,Timestamp time) {}
    @FunctionalInterface interface Read<T> { T apply(Connection c,Actor a) throws Exception; }
    @FunctionalInterface interface Work { String apply(Tx tx) throws Exception; }
    @FunctionalInterface interface Jdbc<T> { T apply(Connection c) throws Exception; }

    static final ObjectMapper JSON;
    static {
        SimpleModule dates=new SimpleModule();
        dates.addSerializer(LocalDate.class,new JsonSerializer<LocalDate>() {
            @Override public void serialize(LocalDate value, JsonGenerator out,SerializerProvider provider) throws IOException {
                out.writeString(value.toString());
            }
        });
        dates.addDeserializer(LocalDate.class,new JsonDeserializer<LocalDate>() {
            @Override public LocalDate deserialize(com.fasterxml.jackson.core.JsonParser p, DeserializationContext ctxt) throws IOException {
                return LocalDate.parse(p.getText());
            }
        });
        JSON=JsonMapper.builder().addModule(dates).enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();
    }

    private static final Map<Path,Integer> openStores=new HashMap<>();
    private static final Map<Path,Map<String,Guard>> guardSets=new HashMap<>();
    private final Map<String,String> sessions=new ConcurrentHashMap<>();
    private final Map<String,String> issuedNumbers=new ConcurrentHashMap<>();
    final Path path;
    private volatile boolean closed;
    private volatile Consumer<String> faults=point->{};
    private final Clock clock;
    private final Connection shopSeedTransaction;
    private Store(Path path, Clock clock) { this(path,clock,null); }
    private Store(Path path, Clock clock, Connection shopSeedTransaction) {
        this.path=path; this.clock=clock; this.shopSeedTransaction=shopSeedTransaction;
    }
    /** The startup caller owns the transaction for the entire sample, including every ledger posting. */
    static void addShopPaymentSample(Path path, Connection c) throws Exception {
        ShopDemo.addManagerPayment(new Store(path,Clock.systemUTC(),c),c);
    }
    Instant now() { return clock.instant(); }
    boolean activeSession(Session session) { return session!=null && sessions.containsKey(session.token()); }
    static synchronized Store privateSeedStore(Path path, LocalDate day) throws Exception {
        Path real=path.toRealPath();
        try (var c=Startup.connect(real,false)) { Startup.validatePublished(c); }
        openStores.merge(real,1,Integer::sum);
        return new Store(real,Clock.fixed(day.atTime(12,0).atZone(Startup.BUSINESS_ZONE).toInstant(),Startup.BUSINESS_ZONE));
    }

    public static Store open(Path location) { return open(location,null); }
    static synchronized Store open(Path location, String profile) {
        try {
            Path path=Startup.open(location,profile);
            openStores.merge(path,1,Integer::sum);
            return new Store(path,Clock.systemUTC());
        } catch (Exception e) {
            throw new IllegalStateException("Cannot open store. Database preserved / 无法打开，原库保存在 "
                    +location.toAbsolutePath()+" ("+e.getMessage()+")",e);
        }
    }

    String purpose() {
        return transaction(Connection.TRANSACTION_READ_COMMITTED,c->
                (String)Sql.one(c,"SELECT purpose FROM store_profile WHERE singleton_id=1").get("PURPOSE"));
    }
    public static String key() { return UUID.randomUUID().toString(); }
    public static String id(String prefix) { return prefix+"-"+key(); }
    public String number(String prefix) {
        // Reserving a readable label never implies that a customer has paid or that a document exists.
        return transaction(Connection.TRANSACTION_READ_COMMITTED,c->DocumentNumbers.isDocumentPrefix(prefix)
                ?DocumentNumbers.allocate(c,prefix,now().atZone(Startup.BUSINESS_ZONE).toLocalDate()):BusinessNumbers.available(c,prefix));
    }
    public String publicNumber(String internal) {
        if(internal==null||internal.isEmpty())return internal;
        String reference=issuedNumbers.get(internal);
        if(reference==null){
            reference=transaction(Connection.TRANSACTION_READ_COMMITTED,c->(String)Sql.one(c,
                    "SELECT reference_id FROM document_number WHERE internal_id=?",internal).get("REFERENCE_ID"));
            if(reference!=null)issuedNumbers.put(internal,reference);
        }
        if(reference!=null)return reference;
        String issued=DocumentNumbers.canonical(internal);
        return issued!=null?issued:originalNumber(internal);
    }
    /** Compatibility for callers passing a UI language. Public references are identical in both. */
    public String publicNumber(String internal,boolean chinese) {
        return publicNumber(internal);
    }
    public String originalNumber(String internal) {
        if(!BusinessNumbers.legacy(internal))return internal;
        return transaction(Connection.TRANSACTION_READ_COMMITTED,c->{
            var row=Sql.one(c,"SELECT public_id FROM number_alias WHERE internal_id=?",internal);
            return (String)row.getOrDefault("PUBLIC_ID","—");
        });
    }
    public String internalNumber(String displayed) {
        String reference=DocumentNumbers.canonical(displayed);
        if(reference!=null)return transaction(Connection.TRANSACTION_READ_COMMITTED,c->(String)Sql.one(c,
                "SELECT internal_id FROM document_number WHERE reference_id=?",reference).getOrDefault("INTERNAL_ID",reference));
        if(displayed==null || !displayed.matches("[A-Z]{1,12}-[0-9]{6,}"))return displayed;
        return transaction(Connection.TRANSACTION_READ_COMMITTED,c->{
            var row=Sql.one(c,"SELECT internal_id FROM number_alias WHERE public_id=?",displayed);
            return (String)row.getOrDefault("INTERNAL_ID",displayed);
        });
    }
    public static String json(Object input) {
        try {return JSON.writeValueAsString(input);}
        catch(Exception e) {throw new IllegalArgumentException("Invalid operation input / 输入无法编码",e);}
    }
    static String digest(String input) {
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception e) {throw new IllegalStateException(e);}
    }

    public Session login(String username,String password) {
        return transaction(Connection.TRANSACTION_READ_COMMITTED,c->{
            var row=Sql.one(c,"SELECT account_id,password_hash FROM account WHERE username=?",username);
            if(row.isEmpty() || !Passwords.matches(password,(String)row.get("PASSWORD_HASH")))
                throw new SecurityException("Incorrect username or password. Try again / 账号或密码不正确，请重新输入");
            var s=new Session(key()); sessions.put(s.token(),(String)row.get("ACCOUNT_ID")); return s;
        });
    }

    public Actor resolve(Session session) {return read(session,(c,a)->a);}
    public void logout(Session session) {
        if(session!=null){sessions.remove(session.token());AfterSaleReview.endSession(this,session);}
    }
    private Actor actor(Connection c,Session s) throws SQLException {
        String id=s==null?null:sessions.get(s.token());
        if(id==null) throw new SecurityException("Please sign in / 请先登录");
        var row=Sql.one(c,"SELECT role FROM account WHERE account_id=?",id);
        if(row.isEmpty()) throw new SecurityException("Session expired / 登录已失效");
        return new Actor(id,(String)row.get("ROLE"));
    }

    <T> T read(Session session,Read<T> action) {
        return transaction(Connection.TRANSACTION_SERIALIZABLE,c->action.apply(c,actor(c,session)));
    }
    <T> T transaction(int isolation,Jdbc<T> action) {
        return transaction(isolation,action,null);
    }
    private <T> T transaction(int isolation,Jdbc<T> action,Jdbc<?> afterKnownRollback) {
        if(closed) throw new IllegalStateException("Store is closed / 数据库已关闭");
        if(shopSeedTransaction!=null) {
            try { return action.apply(shopSeedTransaction); }
            catch(RuntimeException e) { throw e; }
            catch(Exception e) { throw new IllegalStateException("Cannot initialize the shop payment sample",e); }
        }
        try(Connection c=Startup.connect(path,false)) {
            c.setTransactionIsolation(isolation); c.setAutoCommit(false);
            boolean commitAttempted=false;
            try {
                T value=action.apply(c);commitAttempted=true;c.commit();return value;
            } catch(Exception | Error e) {
                try {
                    c.rollback();
                    if(!commitAttempted && afterKnownRollback!=null) {
                        afterKnownRollback.apply(c);
                        c.commit();
                    }
                } catch(Exception recordFailure){
                    e.addSuppressed(recordFailure);
                    try {c.rollback();} catch(SQLException cleanup){e.addSuppressed(cleanup);}
                }
                throw e;
            }
        } catch(RuntimeException e) {throw e;}
        catch(Exception e) {throw new IllegalStateException("Database operation failed / 数据库操作失败 ("+e.getMessage()+")",e);}
    }

    String write(Session s,String key,String kind,String target,Object input,Work action) {
        return write(s,key,kind,target,input,null,action);
    }
    String write(Session s,String key,String kind,String target,Object input,String replaces,Work action) {
        if(key==null || !UUID.fromString(key).toString().equals(key) || target==null || target.isBlank() || target.length()>64)
            throw new IllegalArgumentException("Invalid request or target / 请求键或目标无效");
        String envelope=json(Map.of("version",1,"target",target,"input",input));
        var registration=StockRegistrations.kindOf(kind);
        Guard guard=reserve(target);
        if(registration!=null) {
            if(guard.lock.isHeldByCurrentThread() || !guard.lock.tryLock()) {
                release(target,guard);
                throw StockRegistrations.checkOriginal();
            }
        } else if("AFTERSALE_CANCEL".equals(kind)) {
            if(!exclusive(guard) || !guard.lock.tryLock()) {
                release(target,guard);
                throw new IllegalStateException("Operation in progress. Check the original payment / 原操作办理中，请核对原收退款");
            }
        } else guard.lock.lock();
        try {
            prepare(s,key,kind,target,envelope,replaces);
            hit("AFTER_PREPARE");
            String result=transaction(Connection.TRANSACTION_READ_COMMITTED,c->{
                Actor a=actor(c,s);
                if(registration!=null)StockRegistrations.authorize(a,registration);
                Sql.update(c,"UPDATE commit_counter SET last_ordinal=last_ordinal WHERE singleton_id=1");
                hit("COUNTER_LOCKED");
                var intent=Sql.one(c,"SELECT * FROM op_intent WHERE request_key=?",key);
                match(intent,kind,target,a,envelope);
                var prior=Sql.one(c,"SELECT receipt_snapshot FROM op_result WHERE request_key=?",key);
                if(!prior.isEmpty()) return (String)prior.get("RECEIPT_SNAPSHOT");
                long next=Math.addExact(1L,Sql.count(c,"SELECT last_ordinal FROM commit_counter WHERE singleton_id=1"));
                Timestamp time=Timestamp.from(now());
                Sql.update(c,"INSERT INTO op_result(request_key,commit_ordinal,completed_at,receipt_snapshot) VALUES (?,?,?,'')",key,next,time);
                String snapshot=Objects.requireNonNull(action.apply(new Tx(c,a,key,target,next,time)));
                var document=Sql.one(c,"SELECT kind,created_at FROM document WHERE document_id=?",target);
                String pointer=document.isEmpty()?null:target;
                if(pointer!=null){
                    DocumentNumbers.register(c,target,(String)document.get("KIND"),(Timestamp)document.get("CREATED_AT"));
                    BusinessNumbers.registerSourceLines(c,target);
                }
                Sql.update(c,"UPDATE op_result SET receipt_snapshot=?,document_id=? WHERE request_key=?",snapshot,pointer,key);
                Sql.update(c,"UPDATE commit_counter SET last_ordinal=? WHERE singleton_id=1",next);
                hit("BEFORE_BUSINESS_COMMIT");
                return snapshot;
            },"TRANSFER".equals(kind) || registration!=null?c->{
                Actor original=actor(c,s);
                // Schema v3 introduced this per-request rollback proof for transfers.
                return Sql.update(c,"UPDATE op_intent SET transfer_rolled_back_at=CURRENT_TIMESTAMP "+
                        "WHERE request_key=? AND kind=? AND actor_id=? AND target_id=? "+
                        "AND NOT EXISTS (SELECT 1 FROM op_result WHERE request_key=?)",key,kind,original.id(),target,key);
            }:null);
            hit("AFTER_COMMIT");
            return result;
        } finally {guard.lock.unlock(); release(target,guard);}
    }

    private void prepare(Session s,String key,String kind,String target,String envelope,String replaces) {
        transaction(Connection.TRANSACTION_READ_COMMITTED,c->{
            Actor a=actor(c,s);
            var registration=StockRegistrations.kindOf(kind);
            if(registration!=null)StockRegistrations.authorize(a,registration);
            var existing=Sql.one(c,"SELECT * FROM op_intent WHERE request_key=?",key);
            if(!existing.isEmpty()) {
                match(existing,kind,target,a,envelope);
                if(registration!=null) {
                    var state=StockRegistrations.inspect(c,a,registration,target,null).state();
                    if(state==StockRegistrations.State.ROLLED_BACK)
                        Sql.update(c,"UPDATE op_intent SET transfer_rolled_back_at=NULL WHERE request_key=?",key);
                    else if(state!=StockRegistrations.State.POSTED) throw StockRegistrations.checkOriginal();
                }
                if("TRANSFER".equals(kind)) {
                    var state=Transfers.inspect(c,a,target,null).state();
                    if(state!=Transfers.State.POSTED && state!=Transfers.State.ROLLED_BACK)
                        throw new IllegalStateException("Check the original shelf entry / 请先核对原上架操作");
                    if(state==Transfers.State.ROLLED_BACK)Sql.update(c,
                            "UPDATE op_intent SET transfer_rolled_back_at=NULL WHERE request_key=?",key);
                }
                if(Finance.financial(kind)) {
                    var evidence=Finance.inspect(c,a,kind,target,key);
                    if(!"POSTED".equals(evidence.state()) && !"UNPOSTED".equals(evidence.state()))
                        throw new IllegalStateException("Posting result awaiting confirmation / 入账结果待确认");
                }
                return null;
            }
            var h=Sql.one(c,"SELECT document_id,version,kind,status,created_by FROM document WHERE document_id=?",target);
            String predecessor=replaces;
            if(registration!=null && (!h.isEmpty() || replaces!=null ||
                    Sql.count(c,"SELECT COUNT(*) FROM op_intent WHERE target_id=?",target)!=0))
                throw StockRegistrations.checkOriginal();
            if("TRANSFER".equals(kind)) {
                InventoryDao.role(a,"MANAGER","CLERK");
                if(!h.isEmpty() || Sql.count(c,"SELECT COUNT(*) FROM op_intent WHERE kind='TRANSFER' AND target_id=?",target)!=0)
                    throw new IllegalStateException("Check the original shelf entry / 请先核对原上架操作");
            }
            if(Finance.financial(kind)) {
                boolean clerk=a.role().equals("CLERK");
                if(kind.equals("AFTERSALE_CONFIRM")) {
                    if(!clerk || !a.id().equals(h.get("CREATED_BY")) || !"AFTERSALE".equals(h.get("KIND")) ||
                            !"HANDOFF".equals(h.get("STATUS")))
                        throw new SecurityException("Only the original clerk may settle an approved counter handover / 仅原经办人可结算已获准的柜台交接");
                    var claim=Sql.one(c,"select handoff_key,input_snapshot from aftersale_application where document_id=? and application_version=? and decision='APPROVED'",target,h.get("VERSION"));
                    var request=JSON.treeToValue(JSON.readTree(envelope).required("input"),AfterSale.ConfirmInput.class);
                    if(!AfterSaleReview.ownsCounter(this,s,target,key) || !key.equals(claim.get("HANDOFF_KEY")) || !request.cashConfirmed() ||
                            request.version()!=((Number)h.get("VERSION")).longValue() ||
                            !request.input().equals(nz.ac.aut.pdc.shared.JsonCodec.read((String)claim.get("INPUT_SNAPSHOT"),AfterSale.Input.class)))
                        throw new IllegalStateException("Check the original approved handover / 请核对原批准版及接办窗口");
                    var retired=Sql.one(c,"select r.request_key from aftersale_retired_request r join op_intent i on i.request_key=r.request_key "
                            +"where r.document_id=? and i.superseded_by is null",target);
                    if(!retired.isEmpty())predecessor=(String)retired.get("REQUEST_KEY");
                } else if(!(clerk || a.role().equals("MANAGER")) || !h.isEmpty()) {
                    throw new SecurityException("Sale unavailable for this account or target / 当前账号或单号不可办理该销售");
                }
                var prior=Sql.rows(c,"SELECT i.request_key,i.actor_id,r.commit_ordinal FROM op_intent i LEFT JOIN op_result r "
                        +"ON r.request_key=i.request_key WHERE i.kind=? AND i.target_id=? AND i.superseded_by IS NULL",kind,target);
                if(!prior.isEmpty()) {
                    if(prior.size()!=1 || !a.id().equals(prior.get(0).get("ACTOR_ID"))
                            || !Objects.equals(predecessor,prior.get(0).get("REQUEST_KEY")) || prior.get(0).get("COMMIT_ORDINAL")!=null)
                        throw new IllegalStateException("Query the original operation / 请先核对原操作");
                    var decision=Finance.inspect(c,a,kind,target,predecessor);
                    if(!decision.state().equals("AFTERSALE_CONFIRM".equals(kind)?"REAPPLICATION":"UNPOSTED"))
                        throw new IllegalStateException("Query the original operation / 请核对原操作");
                } else if(replaces!=null) throw new IllegalArgumentException("Unknown original request / 未找到原请求");
            } else if(replaces!=null) {
                var old=Sql.one(c,"SELECT i.actor_id,i.kind,i.target_id,i.superseded_by,r.commit_ordinal FROM op_intent i "
                        +"LEFT JOIN op_result r ON r.request_key=i.request_key WHERE i.request_key=?",replaces);
                if(!a.id().equals(old.get("ACTOR_ID")) || !kind.equals(old.get("KIND")) || !target.equals(old.get("TARGET_ID"))
                        || old.get("SUPERSEDED_BY")!=null || old.get("COMMIT_ORDINAL")!=null)
                    throw new IllegalArgumentException("Original request cannot be replaced / 此原请求不可替代");
            }
            var node=JSON.readTree(envelope).path("input");
            Long version=null;
            for(String field:List.of("version","expectedVersion","draftVersion")) if(node.hasNonNull(field)) {version=node.get(field).asLong();break;}
            Timestamp accepted=Timestamp.from(now());
            Sql.update(c,"INSERT INTO op_intent(request_key,kind,actor_id,canonical_input,content_hash,target_id,draft_id,expected_version,created_at) VALUES (?,?,?,?,?,?,?,?,?)",
                    key,kind,a.id(),envelope,digest(envelope),target,h.get("DOCUMENT_ID"),version,accepted);
            DocumentNumbers.registerIntent(c,target,kind,accepted);
            BusinessNumbers.register(c,target);
            if(predecessor!=null && Sql.update(c,"UPDATE op_intent SET superseded_by=? WHERE request_key=? AND superseded_by IS NULL",key,predecessor)!=1)
                throw new IllegalStateException("Original request changed / 原请求已更新");
            hit("BEFORE_INTENT_COMMIT"); return null;
        });
    }

    private static void match(Map<String,Object> row,String kind,String target,Actor actor,String input) {
        if(!actor.id().equals(row.get("ACTOR_ID")) || !kind.equals(row.get("KIND")) || !target.equals(row.get("TARGET_ID"))
                || !input.equals(row.get("CANONICAL_INPUT")) || !digest(input).equals(row.get("CONTENT_HASH")))
            throw new IllegalArgumentException("Request does not match its original input / 请求内容与原记录不一致");
        if(row.get("SUPERSEDED_BY")!=null) throw new IllegalStateException("Original operation superseded / 原操作已由后续操作替代");
    }

    /** Reserve before queueing. All Store handles for the same file use the same target guard. */
    static final class Guard { final ReentrantLock lock=new ReentrantLock(true); int users; }
    Guard reserve(String target) {
        synchronized(guardSets) {
            var g=guardSets.computeIfAbsent(path,k->new HashMap<>()).computeIfAbsent(target,k->new Guard());
            g.users++; return g;
        }
    }
    void release(String target,Guard g) {
        synchronized(guardSets) {
            if(--g.users==0) {
                var guards=guardSets.get(path); guards.remove(target);
                if(guards.isEmpty()) guardSets.remove(path);
            }
        }
    }
    boolean exclusive(Guard g) {synchronized(guardSets){return g.users==1;}}
    void faults(Consumer<String> hook) {faults=hook==null?point->{}:hook;}
    void hit(String point) {faults.accept(point);}
    @Override public void close() {
        synchronized(Store.class) {
            if(closed) return;
            closed=true; sessions.clear();AfterSaleReview.endSession(this,null);
            if(openStores.merge(path,-1,Integer::sum)==0) {
                openStores.remove(path); Startup.shutdown(path);
            }
        }
    }
}
