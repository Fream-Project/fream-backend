package org.fream.gamemanagement.dto;

import org.fream.features.savegamesynchro.entry.SaveEntry;

import java.util.List;
import java.util.Set;

/**
 * DTO for Game edit, null fields stay unchanged
 * @param uuid: String UUID of the targeted Game
 * @param title: String new Title
 * @param description: String new Description
 * @param releaseYear: String new release Year
 * @param saveEntries: List of new save entries, replaces all, empty list for none
 * @param execPath: String new Execution Path
 * @param genres: Set of genre UUIDs as String
 * @param platformId: String new platform UUID, empty for none
 */
public record OverrideGameDataForm(String uuid, String title, String description, String releaseYear,
                                   List<SaveEntry> saveEntries, String execPath, Set<String> genres,
                                   String platformId) {
}
