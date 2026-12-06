package nz.ac.aut.pdc.p2;

import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class Passwords {
    private static final int ITERATIONS=120000;
    private Passwords() {}
    static String encode(String password) throws GeneralSecurityException {
        byte[] salt=new byte[16]; new SecureRandom().nextBytes(salt);
        return "pbkdf2-sha256$"+ITERATIONS+"$"+HexFormat.of().formatHex(salt)+"$"
                +HexFormat.of().formatHex(derive(password,salt,ITERATIONS));
    }
    static boolean matches(String password,String hash) throws GeneralSecurityException {
        if(password==null) return false;
        String[] parts=hash.split("\\$");
        if(parts.length!=4 || !parts[0].equals("pbkdf2-sha256")) return false;
        byte[] candidate=derive(password,HexFormat.of().parseHex(parts[2]),Integer.parseInt(parts[1]));
        return MessageDigest.isEqual(candidate,HexFormat.of().parseHex(parts[3]));
    }
    private static byte[] derive(String password,byte[] salt,int count) throws GeneralSecurityException {
        var spec=new PBEKeySpec(password.toCharArray(),salt,count,256);
        try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}
        finally{spec.clearPassword();}
    }
}
