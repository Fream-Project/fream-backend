package org.fream.plugin.launch;

/**
 * Whether a plugin jar is signed by a key this server trusts
 */
public enum SignatureStatus {
    /**
     * Signed by a trusted key, jar unchanged: loaded
     */
    SIGNED_TRUSTED,
    /**
     * Correctly formed signature, but the key is not trusted here: needs the admin's confirmation
     */
    SIGNED_UNKNOWN_KEY,
    /**
     * No signature: needs the admin's confirmation
     */
    UNSIGNED,
    /**
     * Signature does not match the jar, changed after signing or is unreadable: needs explicit confirmation
     */
    SIGNATURE_INVALID,
    /**
     * Was signed by a trusted key at an earlier start, is not any more: needs explicit confirmation
     */
    SIGNATURE_LOST
}
