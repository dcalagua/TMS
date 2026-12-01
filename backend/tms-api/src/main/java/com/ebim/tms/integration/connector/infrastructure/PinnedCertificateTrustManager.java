package com.ebim.tms.integration.connector.infrastructure;

import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.HexFormat;
import java.util.Locale;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;

/**
 * Trusts exactly one server certificate - the one whose SHA-256 an administrator pinned on a SAP Business One
 * connector (V92) - and nothing else.
 *
 * <p>B1 Service Layer ships with a self-signed certificate, and the usual "fix" is to switch TLS verification
 * off. This is the opposite: verification stays on and gets <b>narrower</b>. The connection succeeds only if
 * the server presents the pinned certificate (and it is within its validity dates); a public CA's certificate
 * for the same host is refused too. Because the pin names one certificate, it replaces both the chain check
 * and the host-name check (a self-signed B1 certificate rarely names the host it is reached by); this is a
 * full {@link X509ExtendedTrustManager}, so the JDK adds no host-name check of its own on top.
 *
 * <p>Used only by the connector that pinned it: the JDK trust store and every other outbound call are untouched.
 */
final class PinnedCertificateTrustManager extends X509ExtendedTrustManager {

    private final byte[] pinned;

    PinnedCertificateTrustManager(String sha256Hex) {
        this.pinned = HexFormat.of().parseHex(sha256Hex.strip().toLowerCase(Locale.ROOT));
    }

    /** An {@link SSLContext} that trusts only {@code sha256Hex}. */
    static SSLContext sslContext(String sha256Hex) {
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[] {new PinnedCertificateTrustManager(sha256Hex)}, null);
            return context;
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("TLS is not available", impossible);
        }
    }

    /** Lower-case hex SHA-256 of a certificate's DER encoding: what the administrator pins. */
    static String fingerprint(X509Certificate certificate) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
        } catch (NoSuchAlgorithmException | CertificateEncodingException impossible) {
            throw new IllegalStateException("cannot fingerprint the certificate", impossible);
        }
    }

    private void check(X509Certificate[] chain) throws CertificateException {
        if (chain == null || chain.length == 0) {
            throw new CertificateException("The server presented no certificate.");
        }
        X509Certificate leaf = chain[0];
        byte[] presented;
        try {
            presented = MessageDigest.getInstance("SHA-256").digest(leaf.getEncoded());
        } catch (NoSuchAlgorithmException impossible) {
            throw new CertificateException("SHA-256 is not available", impossible);
        }
        if (!MessageDigest.isEqual(pinned, presented)) {
            throw new CertificateException("The server's certificate is not the pinned one (SHA-256 "
                    + HexFormat.of().formatHex(presented) + ").");
        }
        leaf.checkValidity();
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        check(chain);
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
        check(chain);
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
            throws CertificateException {
        check(chain);
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        throw new CertificateException("Client certificates are not accepted here.");
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
            throws CertificateException {
        throw new CertificateException("Client certificates are not accepted here.");
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
            throws CertificateException {
        throw new CertificateException("Client certificates are not accepted here.");
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        return new X509Certificate[0];
    }
}
