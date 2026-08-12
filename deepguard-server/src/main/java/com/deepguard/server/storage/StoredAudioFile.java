package com.deepguard.server.storage;

import java.nio.file.Path;
import java.time.Instant;

/**
 * Spring Boot 本地临时保存的音频文件。
 *
 * 该对象只在 Java 后端内部使用，不直接返回给客户端。
 */
public record StoredAudioFile(
        String fileId,
        Path path,
        String originalFilename,
        String contentType,
        long size, Instant createdAt,
        Instant expiresAt
) {}