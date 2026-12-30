package io.github.cidstech.gingerpipe.net;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.security.KeyStore;
import java.security.Provider;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

import io.github.cidstech.gingerpipe.App;
import io.github.cidstech.gingerpipe.R;

/**
 * Android before 7.0 has some mix of missing TLS 1.2, dead ciphers and expired root certificates.
 * There we bring our own TLS stack (Conscrypt) and a small current set of roots. Certificates are
 * always verified: if none of this works, connections fail rather than going unauthenticated.
 */
public final class Tls {
    public static String description = "system";
    private Tls() {}

    public static void install(Context c) {
        if (Build.VERSION.SDK_INT >= 24) return;
        try {
            KeyStore roots = KeyStore.getInstance(KeyStore.getDefaultType());
            roots.load(null, null);
            InputStream in = c.getResources().openRawResource(R.raw.roots);
            try {
                int i = 0;
                CertificateFactory cf = CertificateFactory.getInstance("X.509");
                for (byte[] der : pem(in)) {
                    Certificate cert = cf.generateCertificate(new java.io.ByteArrayInputStream(der));
                    roots.setCertificateEntry("root" + i++, cert);
                }
            } finally { in.close(); }
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(roots);

            SSLContext ctx;
            try {
                Provider p = org.conscrypt.Conscrypt.newProvider();
                // Last in line, so it only fills gaps: Android 2.3 can't check newer (ECDSA) certificate signatures.
                java.security.Security.addProvider(p);
                ctx = SSLContext.getInstance("TLS", p);
                ctx.init(null, tmf.getTrustManagers(), null);
                description = "Conscrypt";
            } catch (Throwable t) {
                Log.w(App.TAG, "Conscrypt unavailable, using platform TLS", t);
                ctx = SSLContext.getInstance("TLS");
                ctx.init(null, tmf.getTrustManagers(), null);
                description = "platform + bundled roots";
            }
            HttpsURLConnection.setDefaultSSLSocketFactory(new Factory(ctx.getSocketFactory()));
        } catch (Exception e) {
            Log.e(App.TAG, "TLS setup failed", e);
        }
    }

    private static List<byte[]> pem(InputStream in) throws IOException {
        String all = new String(Http.readAll(in), "US-ASCII");
        List<byte[]> out = new ArrayList<>();
        int at = 0;
        while (true) {
            int b = all.indexOf("-----BEGIN CERTIFICATE-----", at);
            if (b < 0) return out;
            int e = all.indexOf("-----END CERTIFICATE-----", b);
            out.add(android.util.Base64.decode(all.substring(b + 27, e), android.util.Base64.DEFAULT));
            at = e + 25;
        }
    }

    /** Turns on every modern protocol version; Android 4.1 - 4.4 ship TLS 1.2 switched off. */
    private static final class Factory extends SSLSocketFactory {
        private final SSLSocketFactory d;
        Factory(SSLSocketFactory d) { this.d = d; }

        private Socket tune(Socket s) {
            if (s instanceof SSLSocket) {
                SSLSocket ssl = (SSLSocket) s;
                List<String> want = new ArrayList<>();
                List<String> have = Arrays.asList(ssl.getSupportedProtocols());
                for (String p : new String[]{"TLSv1.3", "TLSv1.2", "TLSv1.1", "TLSv1"})
                    if (have.contains(p)) want.add(p);
                if (want.contains("TLSv1.2")) { want.remove("TLSv1.1"); want.remove("TLSv1"); }
                if (want.size() > 0) ssl.setEnabledProtocols(want.toArray(new String[0]));
            }
            return s;
        }
        @Override public String[] getDefaultCipherSuites() { return d.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return d.getSupportedCipherSuites(); }
        @Override public Socket createSocket() throws IOException { return tune(d.createSocket()); }
        @Override public Socket createSocket(Socket s, String h, int p, boolean c) throws IOException { return tune(d.createSocket(s, h, p, c)); }
        @Override public Socket createSocket(String h, int p) throws IOException { return tune(d.createSocket(h, p)); }
        @Override public Socket createSocket(String h, int p, InetAddress l, int lp) throws IOException { return tune(d.createSocket(h, p, l, lp)); }
        @Override public Socket createSocket(InetAddress h, int p) throws IOException { return tune(d.createSocket(h, p)); }
        @Override public Socket createSocket(InetAddress h, int p, InetAddress l, int lp) throws IOException { return tune(d.createSocket(h, p, l, lp)); }
    }
}
