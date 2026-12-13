package org.fream.plugin.tools;

import org.fream.plugin.PluginSignature;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;

/**
 * Command line tool for plugin authors, needs only the plugin API jar
 * <pre>
 * java -cp fream-plugin-api.jar org.fream.plugin.tools.PluginSigner keygen &lt;dir&gt, &lt;name&gt;
 *     writes &lt;name&gt;.key, private and secret, and &lt;name&gt;.pub for server admins
 * java -cp fream-plugin-api.jar org.fream.plugin.tools.PluginSigner sign &lt;plugin.jar&gt, &lt;name&gt;.key &lt;name&gt;.pub
 *     writes &lt;plugin.jar&gt;.sig
 * java -cp fream-plugin-api.jar org.fream.plugin.tools.PluginSigner fingerprint &lt;name&gt;.pub
 * </pre>
 */
public final class PluginSigner {

    private PluginSigner() {
    }

    /**
     * Runs keygen, sign or fingerprint
     * @param args: String array command and its arguments
     */
    public static void main(String[] args) throws Exception {
        if (args.length == 3 && args[0].equals("keygen")) {
            Path dir = Path.of(args[1]);
            Files.createDirectories(dir);
            KeyPair pair = PluginSignature.generateKeyPair();
            Path privateFile = dir.resolve(args[2] + ".key");
            if (Files.exists(privateFile)) {
                throw new IllegalStateException(privateFile + " exists already; not overwritten");
            }
            Files.writeString(privateFile, PluginSignature.encode(pair.getPrivate()) + "\n", StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(privateFile, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException ignored) {
                // no POSIX file system
            }
            Files.writeString(dir.resolve(args[2] + ".pub"), PluginSignature.encode(pair.getPublic()) + "\n", StandardCharsets.UTF_8);
            System.out.println("Key pair written: " + privateFile + " (secret), " + dir.resolve(args[2] + ".pub"));
            System.out.println("Fingerprint: " + PluginSignature.fingerprint(pair.getPublic()));
        } else if (args.length == 4 && args[0].equals("sign")) {
            PrivateKey privateKey = PluginSignature.decodePrivateKey(Files.readString(Path.of(args[2])));
            PublicKey publicKey = PluginSignature.decodePublicKey(Files.readString(Path.of(args[3])));
            System.out.println("Signed: " + PluginSignature.sign(Path.of(args[1]), privateKey, publicKey));
        } else if (args.length == 2 && args[0].equals("fingerprint")) {
            System.out.println(PluginSignature.fingerprint(PluginSignature.decodePublicKey(Files.readString(Path.of(args[1])))));
        } else {
            System.err.println("Usage: keygen <dir> <name> | sign <plugin.jar> <name>.key <name>.pub | fingerprint <name>.pub");
            System.exit(2);
        }
    }
}
