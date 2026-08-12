package com.deepguard.server.dto.agent;

import com.deepguard.server.storage.StoredAudioFile;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

/**
 * 音频上传成功后的响应。
 */
public record AudioUploadResponse(

        @JsonProperty("file_id")
        String fileId,

        @JsonProperty("filename")
        String filename,

        @JsonProperty("content_type")
        String contentType,

        @JsonProperty("size")
        long size,

        @JsonProperty("created_at")
        Instant createdAt,

        @JsonProperty("expires_at")
        Instant expiresAt
) {public static AudioUploadResponse from(StoredAudioFile storedFile)
    {
        return new AudioUploadResponse(
                storedFile.fileId(),
                storedFile.originalFilename(),
                storedFile.contentType(),
                storedFile.size(),
                storedFile.createdAt(),
                storedFile.expiresAt()
        );
    }
}