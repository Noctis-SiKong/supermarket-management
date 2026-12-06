package nz.ac.aut.pdc.p2;

import java.nio.file.Path;

/** Test-only process. Derby must recover after a real abrupt JVM exit at the selected boundary. */
public final class SaleCrashProbe {
    public static void main(String[] args) {
        try(Store store=Store.open(Path.of(args[0]))) {
            var session=store.login("clerk.a","DemoClerkA26");
            var service=new AfterSale(store);
            var draft=service.draft(session,args[1]);
            var quote=service.preview(session,draft.id(),draft.version(),draft.input());
            store.faults(point->{if(point.equals(args[3])) Runtime.getRuntime().halt(35);});
            service.confirm(session,draft.id(),draft.version(),draft.input(),quote,true,args[2]);
            throw new IllegalStateException("Fault boundary was never reached");
        }
    }
}
