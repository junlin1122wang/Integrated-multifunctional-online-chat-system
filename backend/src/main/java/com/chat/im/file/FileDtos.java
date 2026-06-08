package com.chat.im.file;

import com.chat.im.common.enums.ContentType;

public final class FileDtos {

    private FileDtos() {
    }

    public record FileUploadResponse(
        Long id,
        String originalName,
        String accessUrl,
        String mimeType,
        ContentType contentType,
        Long size,
        Integer durationSeconds
    ) {
    }
}
