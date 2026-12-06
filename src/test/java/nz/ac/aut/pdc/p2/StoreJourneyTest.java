package nz.ac.aut.pdc.p2;

import org.junit.Test;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Launches a fresh JVM for each phase. The parent never boots the Derby database. */
public class StoreJourneyTest {
    private static Path database(String label) throws Exception {
        Path parent=Path.of("target","p2-runs").toAbsolutePath();
        Files.createDirectories(parent);
        return Files.createTempDirectory(parent,label+"-").resolve("store");
    }
    static void run(Path db,String mode,int expected) throws Exception {
        String java=Path.of(System.getProperty("java.home"),"bin","java").toString();
        var log=db.resolveSibling(mode+".log");
        var p=new ProcessBuilder(java,"-Dfile.encoding=UTF-8","-cp",
                System.getProperty("surefire.test.class.path",System.getProperty("java.class.path")),
                StoreJourneyProbe.class.getName(),db.toString(),mode)
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        if(!p.waitFor(90,TimeUnit.SECONDS)){p.destroyForcibly();fail("Timed out: "+log);}
        String output=Files.readString(log);
        System.out.print(output);
        assertEquals(output,expected,p.exitValue());
    }

    @Test public void independentBarcodeFlowsThroughRealServicesAndReopensInNewJvm() throws Exception {
        var db=database("independent");run(db,"workday",0);run(db,"reopen",0);
    }
    @Test public void interruptedCatalogSeedResumesWithoutRefreshingBusinessDateOrDuplicatingSources() throws Exception {
        var db=database("bootstrap");run(db,"crashCatalog",23);assertFalse(Files.exists(db));
        assertTrue(Files.isDirectory(db.resolveSibling("store.bootstrap")));run(db,"validate",0);run(db,"validate",0);
    }
    @Test public void unknownDatabaseIsPreservedAtTheReportedPath() throws Exception {
        var db=database("unrecognized");Files.createDirectory(db);
        var original=db.resolve("original.txt");Files.writeString(original,"preserve original");
        IllegalStateException ex=assertThrows(IllegalStateException.class,()->Store.open(db));
        assertTrue(ex.getMessage(),ex.getMessage().contains(db.toString()));
        assertEquals("preserve original",Files.readString(original));
        System.out.println("Preserved abnormal copy: "+db);
    }

    @Test public void publishedDatabaseWithMissingBusinessTableIsPreservedAndWritesAreBlocked() throws Exception {
        var db=database("missing-table");
        try(var store=Store.open(db)) {
            store.transaction(java.sql.Connection.TRANSACTION_SERIALIZABLE,c->Sql.update(c,"DROP TABLE replacement"));
        }
        IllegalStateException ex=assertThrows(IllegalStateException.class,()->Store.open(db));
        assertTrue(ex.getMessage(),ex.getMessage().contains("Missing table REPLACEMENT"));
        assertTrue(Files.isRegularFile(db.resolve("service.properties")));
        System.out.println("Preserved damaged Derby copy: "+db);
    }
}
