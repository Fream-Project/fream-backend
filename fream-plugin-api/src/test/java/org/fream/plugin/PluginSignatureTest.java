package org.fream.plugin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of signing and verifying plugin jars
 */
class PluginSignatureTest {

    @TempDir
    Path dir;

    /**
     * Helper Method: Jar file with content
     * @param content: byte array of the file
     * @return Path of the jar
     */
    private Path jar(byte[] content) throws IOException {
        Path jar = dir.resolve("p.jar");
        Files.write(jar, content);
        return jar;
    }

    /**
     * Signed jar verifies with its key
     */
    @Test
    void signAndVerify() throws Exception {
        KeyPair keys = PluginSignature.generateKeyPair();
        Path jar = jar(new byte[]{1, 2, 3});
        Path sig = PluginSignature.sign(jar, keys.getPrivate(), keys.getPublic());

        PluginSignature.SignatureFile read = PluginSignature.read(sig);
        assertEquals(PluginSignature.fingerprint(keys.getPublic()), read.keyFingerprint());
        assertTrue(PluginSignature.verify(PluginSignature.sha256Hex(jar), read.signature(), keys.getPublic()));
    }

    /**
     * Changed jar or other key fails
     */
    @Test
    void changedJarOrOtherKeyFails() throws Exception {
        KeyPair keys = PluginSignature.generateKeyPair();
        KeyPair other = PluginSignature.generateKeyPair();
        Path jar = jar(new byte[]{1, 2, 3});
        PluginSignature.SignatureFile sig = PluginSignature.read(PluginSignature.sign(jar, keys.getPrivate(), keys.getPublic()));

        assertFalse(PluginSignature.verify(PluginSignature.sha256Hex(jar), sig.signature(), other.getPublic()));
        // one byte changed
        Files.write(jar, new byte[]{1, 2, 4});
        assertFalse(PluginSignature.verify(PluginSignature.sha256Hex(jar), sig.signature(), keys.getPublic()));
        assertFalse(PluginSignature.verify("not hex", sig.signature(), keys.getPublic()));
        assertFalse(PluginSignature.verify(PluginSignature.sha256Hex(jar), new byte[0], keys.getPublic()));
        assertNotEquals(PluginSignature.fingerprint(keys.getPublic()), PluginSignature.fingerprint(other.getPublic()));
    }

    /**
     * Keys stay the same after base64 encoding
     */
    @Test
    void keysSurviveEncoding() throws Exception {
        KeyPair keys = PluginSignature.generateKeyPair();
        assertEquals(keys.getPublic(), PluginSignature.decodePublicKey(PluginSignature.encode(keys.getPublic()) + "\n"));
        assertEquals(keys.getPrivate(), PluginSignature.decodePrivateKey(" " + PluginSignature.encode(keys.getPrivate())));
    }

    /**
     * Broken keys are refused
     */
    @Test
    void brokenKeysAreRefused() {
        assertThrows(GeneralSecurityException.class, () -> PluginSignature.decodePublicKey("not base64 !!"));
        assertThrows(GeneralSecurityException.class, () -> PluginSignature.decodePublicKey("AAAA"));
        assertThrows(GeneralSecurityException.class, () -> PluginSignature.decodePrivateKey(""));
    }

    /**
     * Broken signature files are refused
     */
    @Test
    void brokenSignatureFilesAreRefused() throws IOException {
        Path sig = dir.resolve("x.sig");
        for (String content : new String[]{"", "format=other\nkey=a\nsignature=AAAA",
                "format=" + PluginSignature.FORMAT + "\nsignature=AAAA",
                "format=" + PluginSignature.FORMAT + "\nkey=abc\nsignature=",
                "format=" + PluginSignature.FORMAT + "\nkey=abc\nsignature=***"}) {
            Files.writeString(sig, content, StandardCharsets.UTF_8);
            assertThrows(IOException.class, () -> PluginSignature.read(sig), content);
        }
        assertThrows(IOException.class, () -> PluginSignature.read(dir.resolve("missing.sig")));
    }

    /**
     * Checksum of file and bytes agree
     */
    @Test
    void checksumOfFileAndBytesAgree() throws IOException {
        Path jar = jar("hello".getBytes(StandardCharsets.UTF_8));
        assertEquals(PluginSignature.sha256Hex("hello".getBytes(StandardCharsets.UTF_8)), PluginSignature.sha256Hex(jar));
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", PluginSignature.sha256Hex(jar));
    }
}
