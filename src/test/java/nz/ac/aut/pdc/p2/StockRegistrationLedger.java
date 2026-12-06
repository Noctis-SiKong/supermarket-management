package nz.ac.aut.pdc.p2;

import java.nio.file.Files;
import java.sql.Connection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Read-only observations of the delivered database, independent of the GUI/service connection. */
final class StockRegistrationLedger {
    static final String CODE = "82000001";
    static final String SOURCE = "Morning opening count";
    static final String REASON = "Packaging torn";
    static final String DESTINATION = "Damaged goods bin";

    record Baseline(Map<String,Long> totals, List<String> keys) {}
    record Identity(String target, String key) {}
    record Posted(Identity identity, String line, String movement, String event, long ordinal, String receipt) {}
    private static final List<String> TABLES = List.of("op_intent","document","doc_line","stock_entry",
            "doc_event","loss_record","loss_correction","op_result","money_entry");

    private final GuiDriver g;
    private final boolean opening;
    private final String actor, position;
    private final Baseline baseline;
    private final String kind;

    StockRegistrationLedger(GuiDriver g, boolean opening, String actor, String position, boolean reopen) throws Exception {
        this.g=g; this.opening=opening; this.actor=actor; this.position=position;
        kind=opening?"OPENING":"LOSS_RECORD";
        var path=g.output.resolve("registration-start.json");
        if (reopen) {
            baseline=Store.JSON.readValue(path.toFile(),Baseline.class);
        } else {
            try (var c=connection()) {
                baseline=new Baseline(totals(c),intents(c).stream().map(Identity::key).toList());
                c.commit();
            }
            Files.writeString(path,Store.JSON.writeValueAsString(baseline));
            g.log("JDBC START "+baseline);
            g.check(baseline.totals().get("W")==10 && baseline.totals().get("S")==5,"Fixture starts at W/S 10/5");
        }
    }

    private Connection connection() throws Exception {
        var c=Startup.connect(g.db,false);
        c.setReadOnly(true);
        c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
        c.setAutoCommit(false);
        return c;
    }

    private Map<String,Long> totals(Connection c) throws Exception {
        var counts=new LinkedHashMap<String,Long>();
        for (String table:TABLES) counts.put(table,Sql.count(c,"SELECT COUNT(*) FROM "+table));
        counts.put("D2",Sql.count(c,"SELECT last_ordinal FROM commit_counter WHERE singleton_id=1"));
        for (String p:List.of("W","S")) counts.put(p,Sql.balance(c,CODE,p));
        return counts;
    }

    private List<Identity> intents(Connection c) throws Exception {
        return Sql.rows(c,"SELECT target_id,request_key FROM op_intent WHERE actor_id=? AND kind=? ORDER BY created_at",actor,kind)
                .stream().map(row->new Identity((String)row.get("TARGET_ID"),(String)row.get("REQUEST_KEY"))).toList();
    }

    /** The global increments also catch a retry that silently switched to a new target or key. */
    List<Identity> observe(String label, int successes, int prepared) throws Exception {
        try (var c=connection()) {
            var observed=totals(c);
            var registrations=intents(c).stream().filter(i->!baseline.keys().contains(i.key())).toList();
            g.log("JDBC "+label+" actor="+actor+" totals="+observed+" new targets/keys="+registrations);
            var expected=new LinkedHashMap<>(baseline.totals());
            for (String table:List.of("document","doc_line","doc_event","stock_entry","op_result","D2")) expected.compute(table,(k,n)->n+successes);
            expected.compute("op_intent",(k,n)->n+prepared);
            if (!opening) expected.compute("loss_record",(k,n)->n+successes);
            expected.compute(position,(k,n)->n+successes*(opening?3:-2));
            c.commit();
            g.check(expected.equals(observed),label+" expected "+expected+"; observed "+observed);
            g.check(registrations.size()==prepared,label+" has "+prepared+" original operation(s)");
            return registrations;
        }
    }

    void disposition(Identity original,String destination) throws Exception {
        try (var c=connection()) {
            var observed=totals(c);
            var moves=Sql.rows(c,"SELECT s.quantity_delta,s.position,s.commit_ordinal FROM stock_entry s JOIN doc_line l ON l.line_id=s.source_line_id WHERE l.document_id=?",original.target());
            var loss=Sql.one(c,"SELECT disposition,disposition_state,source_line_id FROM loss_record WHERE loss_id=?",original.target());
            var events=Sql.rows(c,"SELECT action,actor_id FROM doc_event WHERE document_id=? ORDER BY version",original.target());
            var results=Sql.rows(c,"SELECT r.request_key,i.kind,r.commit_ordinal FROM op_result r JOIN op_intent i ON i.request_key=r.request_key WHERE r.document_id=? ORDER BY r.commit_ordinal",original.target());
            c.commit();
            g.log("JDBC additional disposition target="+original+" totals="+observed+" loss="+loss+" stock="+moves+" events="+events+" receipts="+results);
            var expected=new LinkedHashMap<>(baseline.totals());
            for (String t:List.of("op_intent","doc_event","op_result","D2")) expected.compute(t,(k,n)->n+2);
            for (String t:List.of("document","doc_line","stock_entry","loss_record")) expected.compute(t,(k,n)->n+1);
            expected.compute("W",(k,n)->n-2);
            g.check(expected.equals(observed) && moves.size()==1 && ((Number)moves.get(0).get("QUANTITY_DELTA")).intValue()==-2,
                    "Additional disposition posts one event; no second loss, stock movement, correction or money entry");
            g.check("DISPOSED".equals(loss.get("DISPOSITION_STATE")) && destination.equals(loss.get("DISPOSITION"))
                    && events.size()==2 && "DISPOSE".equals(events.get(1).get("ACTION")) && actor.equals(events.get(1).get("ACTOR_ID"))
                    && results.size()==2 && original.key().equals(results.get(0).get("REQUEST_KEY")) && "LOSS_DISPOSE".equals(results.get(1).get("KIND")),"Disposition event and later receipt reference the original loss");
        }
    }

    /** Each query is scoped to this request, document or stable source line. */
    Posted posting(String label, Identity i, int sequence, boolean committed) throws Exception {
        try (var c=connection()) {
            var intent=Sql.one(c,"SELECT kind,actor_id,target_id,canonical_input,content_hash FROM op_intent WHERE request_key=?",i.key());
            var docs=Sql.rows(c,"SELECT document_id,kind,status,created_by,confirmed_by,reason FROM document WHERE document_id=?",i.target());
            var lines=Sql.rows(c,"SELECT line_id,barcode,line_kind,quantity,disposition FROM doc_line WHERE document_id=?",i.target());
            var events=Sql.rows(c,"SELECT event_id,action,actor_id FROM doc_event WHERE document_id=?",i.target());
            var moves=Sql.rows(c,"SELECT s.stock_entry_id,s.source_line_id,s.position,s.quantity_delta,s.commit_ordinal FROM stock_entry s JOIN doc_line l ON s.source_line_id=l.line_id WHERE l.document_id=?",i.target());
            var receipts=Sql.rows(c,"SELECT request_key,document_id,commit_ordinal,receipt_snapshot FROM op_result WHERE request_key=? OR document_id=?",i.key(),i.target());
            var losses=Sql.rows(c,"SELECT loss_id,source_line_id,source_position,disposition,disposition_state FROM loss_record WHERE loss_id=?",i.target());
            var corrections=Sql.rows(c,"SELECT document_id FROM loss_correction WHERE loss_id=?",i.target());
            var payments=Sql.rows(c,"SELECT money_entry_id,amount_signed FROM money_entry WHERE request_key=? OR document_id=?",i.key(),i.target());
            c.commit();
            g.log("JDBC "+label+" target="+i.target()+" key="+i.key()+" intent="+intent+" document="+docs+" lines="+lines+" events="+events+" stock="+moves+" receipts="+receipts+" losses="+losses+" corrections="+corrections+" payments="+payments);
            String reason=opening?SOURCE:REASON;
            String input=String.valueOf(intent.get("CANONICAL_INPUT"));
            g.check(kind.equals(intent.get("KIND")) && actor.equals(intent.get("ACTOR_ID")) && i.target().equals(intent.get("TARGET_ID"))
                    && input.contains(CODE) && input.contains(reason) && (opening || input.contains(DESTINATION)),label+" original request matches confirmed input and operator");
            int n=committed?1:0;
            g.check(docs.size()==n && lines.size()==n && events.size()==n && moves.size()==n && receipts.size()==n
                    && losses.size()==(opening?0:n) && corrections.isEmpty() && payments.isEmpty(),label+" exact targeted counts, zero payments and corrections");
            if (!committed) return null;
            var doc=docs.get(0); var line=lines.get(0); var move=moves.get(0); var event=events.get(0); var receipt=receipts.get(0);
            String lineId=(String)line.get("LINE_ID");
            long ordinal=baseline.totals().get("D2")+sequence;
            g.check((opening?"OPENING":"LOSS").equals(doc.get("KIND")) && "CONFIRMED".equals(doc.get("STATUS"))
                    && actor.equals(doc.get("CREATED_BY")) && actor.equals(doc.get("CONFIRMED_BY")) && reason.equals(doc.get("REASON")),label+" document kind, status, source and operator");
            g.check(CODE.equals(line.get("BARCODE")) && ((Number)line.get("QUANTITY")).intValue()==(opening?3:2)
                    && lineId.equals(move.get("SOURCE_LINE_ID")) && position.equals(move.get("POSITION"))
                    && ((Number)move.get("QUANTITY_DELTA")).intValue()==(opening?3:-2) && ((Number)move.get("COMMIT_ORDINAL")).longValue()==ordinal,label+" signed stock movement linked to original line and D2 "+ordinal);
            g.check((opening?"OPENING":"REGISTER_LOSS").equals(event.get("ACTION")) && actor.equals(event.get("ACTOR_ID"))
                    && i.key().equals(receipt.get("REQUEST_KEY")) && i.target().equals(receipt.get("DOCUMENT_ID"))
                    && ((Number)receipt.get("COMMIT_ORDINAL")).longValue()==ordinal,label+" one confirmation event and original receipt");
            if (!opening) {
                var loss=losses.get(0);
                g.check(lineId.equals(loss.get("SOURCE_LINE_ID")) && position.equals(loss.get("SOURCE_POSITION"))
                        && DESTINATION.equals(loss.get("DISPOSITION")) && DESTINATION.equals(line.get("DISPOSITION")) && "DISPOSED".equals(loss.get("DISPOSITION_STATE")),label+" loss retains affected location and actual destination");
            }
            return new Posted(i,lineId,(String)move.get("STOCK_ENTRY_ID"),(String)event.get("EVENT_ID"),ordinal,(String)receipt.get("RECEIPT_SNAPSHOT"));
        }
    }
}
