package org.fream.plugin.launch;

import java.util.List;

/**
 * What a start decided about one installed plugin, kept in state.json
 *
 * @param id: String plugin id, from its fream-plugin.properties, the folder name if that is unreadable
 * @param name: String display name
 * @param version: String version
 * @param jar: String jar path relative to the plugin folder
 * @param sha256: String checksum of the jar
 * @param signature: SignatureStatus signature status
 * @param signedBy: String fingerprint of the key named in the signature, null if unsigned
 * @param trustedKeyName: String name of the trusted key that verified it, file name, null if not trusted
 * @param lastTrustedKey: String fingerprint of the trusted key of the last trusted start, to notice a lost signature
 * @param acceptedSha256: String checksum the admin confirmed to load although not trusted, null: not confirmed
 * @param loaded: boolean put on the classpath by this start
 * @param problems: List<String> why it was not loaded
 * @param warnings: List<String> loaded, but something to look at, e.g. unsigned, confirmed by the admin
 * @param installedNow: boolean taken over from staging by this start, new or updated: the database is backed up first
 */
public record LaunchRecord(String id, String name, String version, String jar, String sha256,
                           SignatureStatus signature, String signedBy, String trustedKeyName, String lastTrustedKey,
                           String acceptedSha256, boolean loaded, List<String> problems, List<String> warnings,
                           boolean installedNow) {

    public LaunchRecord {
        problems = problems == null ? List.of() : List.copyOf(problems);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    /**
     * Copy with load result
     * @param loaded: boolean loaded
     * @param problems: List of problems
     * @return LaunchRecord copy
     */
    public LaunchRecord loaded(boolean loaded, List<String> problems) {
        return new LaunchRecord(id, name, version, jar, sha256, signature, signedBy, trustedKeyName, lastTrustedKey,
                acceptedSha256, loaded, problems, warnings, installedNow);
    }

    /**
     * Copy with the admin accepted jar hash
     * @param sha: String SHA-256
     * @return LaunchRecord copy
     */
    public LaunchRecord withAccepted(String sha) {
        return new LaunchRecord(id, name, version, jar, sha256, signature, signedBy, trustedKeyName, lastTrustedKey,
                sha, loaded, problems, warnings, installedNow);
    }
}
