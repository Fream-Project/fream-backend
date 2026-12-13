package org.fream.api.dto;

/**
 * Result DTO of Game API Calls
 * @param name: Name of the Game
 * @param id: specific ID of the Game at the API Provider
 * @param coverID: Cover ID at the API Provider
 * @param releaseYear: release Year of the Game
 * @param confidence: Confidence: how similar is the Game Name to the search Query
 */
public record GameResultForm(
        String name,
        long id,
        String coverID,
        int releaseYear,
        int confidence
) {}