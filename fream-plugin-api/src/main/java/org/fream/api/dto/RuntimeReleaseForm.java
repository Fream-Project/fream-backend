package org.fream.api.dto;

import java.time.LocalDateTime;

/**
 * Result DTO for Runtime and Emulator API Calls
 * @param repository: String repository name, e.g. GloriousEggroll/proton-ge-custom
 * @param versionTag: String version tag of the release, e.g. GE-Proton9-1
 * @param releaseName: String title of the release
 * @param downloadUrl: String direct URL of the release archive
 * @param archiveFilename: String file name of the archive, e.g. GE-Proton9-1.tar.gz
 * @param sizeBytes: long size of the archive in bytes
 * @param publishedAt: LocalDateTime release publication timestamp
 */
public record RuntimeReleaseForm(
        String repository,
        String versionTag,
        String releaseName,
        String downloadUrl,
        String archiveFilename,
        long sizeBytes,
        LocalDateTime publishedAt
) {}