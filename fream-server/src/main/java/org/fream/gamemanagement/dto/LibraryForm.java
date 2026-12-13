package org.fream.gamemanagement.dto;

/**
 * DTO for Library Creation
 * @param name: String Name of the Library
 * @param folderPath: String Folder Path of the Library
 * @param defaultPlatformId: String platform, UUID as String the scan gives new games of the library, null or empty for
 * none
 */
public record LibraryForm(String name, String folderPath, String defaultPlatformId) { }