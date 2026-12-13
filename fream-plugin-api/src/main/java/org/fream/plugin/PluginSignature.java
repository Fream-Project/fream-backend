package org.fream.plugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Properties;

/**
 * Signatures of plugin jars, Ed25519 over the SHA-256 of the jar
 * Signature lies next to the jar as <jar>.sig, properties format, key fingerprint and base64 signature
 * Keys stored base64, public X.509, private PKCS#8, only the JDK needed
 */
public final class PluginSignature {

    /**
     * Format of the signature file
     */
    public static final String FORMAT = "fream-plugin-signature-v1";
    /**
     * Suffix of the signature file next to the jar
     */
    public static final String SUFFIX = ".sig";
    private static final String ALGORITHM = "Ed25519";

    private PluginSignature() {
    }

    /**
     * Signature file as read from disk
     * @param keyFingerprint: String fingerprint of the signing key
     * @param signature: byte array of the signature
     */
    public record SignatureFile(String keyFingerprint, byte[] signature) {
    }

    /**
     * New Ed25519 key pair
     * @return KeyPair generated
     */
    public static KeyPair generateKeyPair() throws GeneralSecurityException {
        return KeyPairGenerator.getInstance(ALGORITHM).generateKeyPair();
    }

    /**
     * Public key as base64 X.509
     * @param key: PublicKey to encode
     * @return String base64
     */
    public static String encode(PublicKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    /**
     * Private key as base64 PKCS#8
     * @param key: PrivateKey to encode
     * @return String base64
     */
    public static String encode(PrivateKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    /**
     * Reads a base64 public key
     * @param base64: String X.509 key
     * @return PublicKey decoded
     * @throws GeneralSecurityException text is no Ed25519 public key
     */
    public static PublicKey decodePublicKey(String base64) throws GeneralSecurityException {
        try {
            return KeyFactory.getInstance(ALGORITHM).generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64.trim())));
        } catch (IllegalArgumentException e) {
            throw new GeneralSecurityException("Not base64: " + e.getMessage(), e);
        }
    }

    /**
     * Reads a base64 private key
     * @param base64: String PKCS#8 key
     * @return PrivateKey decoded
     * @throws GeneralSecurityException text is no Ed25519 private key
     */
    public static PrivateKey decodePrivateKey(String base64) throws GeneralSecurityException {
        try {
            return KeyFactory.getInstance(ALGORITHM).generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64.trim())));
        } catch (IllegalArgumentException e) {
            throw new GeneralSecurityException("Not base64: " + e.getMessage(), e);
        }
    }

    /**
     * Fingerprint of a public key, how a signature names its key
     * @param key: PublicKey
     * @return String SHA-256 hex
     */
    public static String fingerprint(PublicKey key) {
        return sha256Hex(key.getEncoded());
    }

    /**
     * SHA-256 of bytes
     * @param data: byte array
     * @return String hex
     */
    public static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * SHA-256 of a file
     * @param file: Path of the file
     * @return String hex
     */
    public static String sha256Hex(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Signs a jar and writes <jar>.sig
     * @param jar: Path of the jar
     * @param privateKey: PrivateKey to sign with
     * @param publicKey: PublicKey whose fingerprint goes into the file
     * @return Path of the signature file
     */
    public static Path sign(Path jar, PrivateKey privateKey, PublicKey publicKey) throws IOException, GeneralSecurityException {
        Signature signer = Signature.getInstance(ALGORITHM);
        signer.initSign(privateKey);
        signer.update(HexFormat.of().parseHex(sha256Hex(jar)));
        Properties p = new Properties();
        p.setProperty("format", FORMAT);
        p.setProperty("key", fingerprint(publicKey));
        p.setProperty("signature", Base64.getEncoder().encodeToString(signer.sign()));
        Path sigFile = jar.resolveSibling(jar.getFileName() + SUFFIX);
        try (var out = Files.newBufferedWriter(sigFile, StandardCharsets.UTF_8)) {
            p.store(out, "Signature of " + jar.getFileName());
        }
        return sigFile;
    }

    /**
     * Reads a signature file
     * @param sigFile: Path of the .sig file
     * @return SignatureFile with fingerprint and signature
     * @throws IOException missing or not of this format
     */
    public static SignatureFile read(Path sigFile) throws IOException {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(sigFile)) {
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        if (!FORMAT.equals(p.getProperty("format"))) {
            throw new IOException("Unknown signature format in " + sigFile.getFileName());
        }
        String key = p.getProperty("key");
        String signature = p.getProperty("signature");
        if (key == null || key.isBlank() || signature == null || signature.isBlank()) {
            throw new IOException("Incomplete signature file " + sigFile.getFileName());
        }
        try {
            return new SignatureFile(key.trim(), Base64.getDecoder().decode(signature.trim()));
        } catch (IllegalArgumentException e) {
            throw new IOException("Signature is not base64 in " + sigFile.getFileName());
        }
    }

    /**
     * Signature over the jar SHA-256 made with the private key of publicKey
     * @param jarSha256Hex: String SHA-256 of the jar
     * @param signature: byte array of the signature
     * @param publicKey: PublicKey to check against
     * @return true if valid
     */
    public static boolean verify(String jarSha256Hex, byte[] signature, PublicKey publicKey) {
        try {
            Signature verifier = Signature.getInstance(ALGORITHM);
            verifier.initVerify(publicKey);
            verifier.update(HexFormat.of().parseHex(jarSha256Hex));
            return verifier.verify(signature);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }
}
