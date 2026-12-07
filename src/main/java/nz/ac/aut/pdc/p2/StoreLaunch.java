package nz.ac.aut.pdc.p2;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Resolves portable store profiles. An existing store opened with --db retains its recorded purpose. */
record StoreLaunch(Path directory,String requestedProfile,boolean twoCounters) {
    static StoreLaunch parse(String... args) {
        String profile=null; Path path=null; boolean twoCounters=false;
        for(int i=0;i<args.length;i++) {
            switch(args[i]) {
                case "--demo","--grading" -> {
                    if(profile!=null)throw new IllegalArgumentException("Select only one store profile");
                    profile=args[i].equals("--demo")?"SHOP":"GRADING";
                }
                case "--two-counters" -> twoCounters=true;
                case "--db" -> {
                    if(path!=null || ++i>=args.length || args[i].isBlank())throw new IllegalArgumentException("Provide a database directory");
                    path=Path.of(args[i]);
                }
                default -> throw new IllegalArgumentException("Usage: [--demo | --grading] [--db DIRECTORY] [--two-counters]");
            }
        }
        if(path==null)path=Path.of("data",profile==null?"p2-store":profile.equals("SHOP")?"p2-shop":"p2-grading");
        return new StoreLaunch(path.toAbsolutePath().normalize(),profile,twoCounters);
    }
    static String executable() throws Exception {
        Path file=Path.of(Desktop.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        if(Files.isDirectory(file))return "Development classes: "+file;
        var digest=MessageDigest.getInstance("SHA-256");
        try(var stream=new DigestInputStream(Files.newInputStream(file),digest)){stream.transferTo(OutputStream.nullOutputStream());}
        return file+"  SHA-256 "+HexFormat.of().withUpperCase().formatHex(digest.digest());
    }
}
