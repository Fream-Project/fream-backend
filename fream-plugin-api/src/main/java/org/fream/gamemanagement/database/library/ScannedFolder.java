package org.fream.gamemanagement.database.library;

/**
 * Folder of a library that was scanned already
 * Stored by the server as embeddable value, see META-INF/orm.xml of the server
 * @param uuid: String ID of the game created for the folder, null if removed or ignored
 * @param folderName: String name of the folder inside the library folder
 */
public record ScannedFolder(String uuid, String folderName) {
}
