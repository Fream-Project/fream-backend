package org.fream.api.dto;

/**
 * Result DTO of GIF API Calls
 * @param id: specific ID of the Game at the API Provider
 * @param title: Title of the GIF
 * @param url: Source URL of the GIF
 * @param previewUrl: Preview URL of the GIF
 * @param width: GIF original Width
 * @param height: GIF original Height
 */
public record GifResultForm(
        String id,
        String title,
        String url,
        String previewUrl,
        int width,
        int height
) {}