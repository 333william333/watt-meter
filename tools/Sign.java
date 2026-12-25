import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;

public class Sign {
    public static void main(String[] a) throws Exception {
        File in = new File(a[0]), out = new File(a[1]);
        char[] pass = System.getenv("KEY_PASS").toCharArray();
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream s = new FileInputStream(a[2])) { ks.load(s, pass); }
        String alias = ks.aliases().nextElement();
        PrivateKey key = (PrivateKey) ks.getKey(alias, pass);
        ApkSigner.SignerConfig c = new ApkSigner.SignerConfig.Builder("wattmatare", key,
                Collections.singletonList((X509Certificate) ks.getCertificate(alias))).build();
        new ApkSigner.Builder(Collections.singletonList(c)).setInputApk(in).setOutputApk(out)
                .setMinSdkVersion(26).setV1SigningEnabled(false).setV2SigningEnabled(true).setV3SigningEnabled(true).build().sign();
        ApkVerifier.Result r = new ApkVerifier.Builder(out).setMinCheckedPlatformVersion(26).build().verify();
        System.out.println("verified=" + r.isVerified() + " v2=" + r.isVerifiedUsingV2Scheme() + " v3=" + r.isVerifiedUsingV3Scheme()
                + " errors=" + r.getErrors() + " warnings=" + r.getWarnings());
        if (!r.isVerified()) System.exit(1);
    }
}
