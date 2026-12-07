package nz.ac.aut.pdc.p2;

import java.io.BufferedWriter;
import java.nio.file.*;
import java.sql.Connection;
import java.util.List;

/** Read the closed GUI fixtures in a separate JVM, including setup and other-counter request identities. */
public final class CounterRequestAudit {
    private CounterRequestAudit() {}

    public static void main(String[] args) throws Exception {
        if(args.length!=2)throw new IllegalArgumentException("DATABASE_ROOT NEW_JSONL_FILE");
        Path root=Path.of(args[0]).toAbsolutePath().normalize();
        List<Path> stores;
        try(var entries=Files.walk(root)) {
            stores=entries.filter(p->p.getFileName().toString().equals("service.properties"))
                    .map(Path::getParent).sorted().toList();
        }
        if(stores.isEmpty())throw new IllegalArgumentException("No file stores at "+root);
        Path output=Path.of(args[1]);
        System.setProperty("derby.stream.error.file",output.toAbsolutePath().resolveSibling("audit-derby.log").toString());
        try(var writer=Files.newBufferedWriter(output,StandardOpenOption.CREATE_NEW)) {
            for(var store:stores) {
                try(var connection=Startup.connect(store,false)) {
                    connection.setReadOnly(true);
                    connection.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
                    connection.setAutoCommit(false);
                    String fixture=root.relativize(store).toString().replace('\\','/');
                    writeRequests(connection,writer,fixture);
                    connection.commit();
                } finally { Startup.shutdown(store); }
            }
        }
        System.out.println("Read "+stores.size()+" closed GUI stores: "+output);
    }

    private static void writeRequests(Connection connection,BufferedWriter writer,String fixture) throws Exception {
        long d2=Sql.count(connection,"select last_ordinal from commit_counter");
        var rows=Sql.rows(connection,"""
                select i.actor_id,i.kind,i.target_id,i.expected_version,i.request_key,i.canonical_input,i.superseded_by,
                       r.document_id,r.receipt_snapshot,r.commit_ordinal
                from op_intent i left join op_result r on i.request_key=r.request_key
                order by i.created_at,i.request_key
                """);
        for(var row:rows) {
            writer.write(Store.JSON.writeValueAsString(java.util.Map.of("fixture",fixture,"finalD2",d2,"request",row)));
            writer.newLine();
        }
    }
}
