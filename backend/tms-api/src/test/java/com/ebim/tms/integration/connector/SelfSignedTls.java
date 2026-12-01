package com.ebim.tms.integration.connector;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/**
 * A throw-away self-signed certificate for a local https stub, made with the JDK's own {@code keytool} in a
 * temporary directory at test time - so no private key is ever committed - the way a SAP Business One
 * Service Layer ships one. Its subject names a host the stub is not reached by ({@code b1.invalid}), as real
 * ones often do.
 */
final class SelfSignedTls {

    private static final char[] PASSWORD = "changeit".toCharArray();

    final SSLContext serverContext;
    final String sha256;

    private SelfSignedTls(SSLContext serverContext, String sha256) {
        this.serverContext = serverContext;
        this.sha256 = sha256;
    }

    static SelfSignedTls generate() {
        try {
            Path directory = Files.createTempDirectory("tms-sapb1-tls");
            Path keystore = directory.resolve("b1.p12");
            String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
            Process process = new ProcessBuilder(List.of(keytool, "-genkeypair", "-alias", "b1", "-keyalg", "EC",
                    "-groupname", "secp256r1", "-dname", "CN=b1.invalid, O=SAP Business One Service Layer",
                    "-validity", "3650", "-storetype", "PKCS12", "-keystore", keystore.toString(), "-storepass",
                    new String(PASSWORD), "-keypass", new String(PASSWORD)))
                    .redirectErrorStream(true)
                    .start();
            process.getInputStream().readAllBytes();
            if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0) {
                throw new IllegalStateException("keytool could not create the test certificate");
            }
            KeyStore store = KeyStore.getInstance("PKCS12");
            try (InputStream in = Files.newInputStream(keystore)) {
                store.load(in, PASSWORD);
            }
            X509Certificate certificate = (X509Certificate) store.getCertificate("b1");
            KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(store, PASSWORD);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keys.getKeyManagers(), null, null);
            String fingerprint = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(certificate.getEncoded()));
            Files.deleteIfExists(keystore);
            Files.deleteIfExists(directory);
            return new SelfSignedTls(context, fingerprint);
        } catch (IOException | GeneralSecurityException failed) {
            throw new IllegalStateException("could not prepare the test certificate", failed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
