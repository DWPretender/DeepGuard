package com.deepguard.server.service;

import com.deepguard.server.storage.StoredAudioFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


/**
 * 音频临时存储服务。
 *
 * 当前阶段使用本机文件系统和内存索引：
 * 1. 音频内容保存到配置的目录；
 * 2. Java 内存中保存 file_id 与文件路径的映射；
 * 3. 文件超过 TTL 后自动清理；
 * 4. Spring Boot 重启后，内存中的 file_id 映射不会保留。
 */
@Service
public class TemporaryAudioStorageService {

    private static final Logger log = LoggerFactory.getLogger(TemporaryAudioStorageService.class);
    private static final long MAX_FILE_SIZE = 50L * 1024L * 1024L; // 50 MB
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".wav", ".mp3", ".flac");

    private final Path storageDirectory;
    private final Duration fileTtl;
    private final Map<String, StoredAudioFile> storedFiles = new ConcurrentHashMap<>();


    public TemporaryAudioStorageService(
            @Value("${deepguard.storage.audio-directory:./data/uploads}") String audioDirectory,
            @Value("${deepguard.storage.audio-ttl-minutes:30}") long ttlMinutes
    ) {
        if (ttlMinutes <= 0) {
            throw new IllegalArgumentException("Audio file TTL must be greater than zero.");
        }

        this.storageDirectory = Path.of(audioDirectory).toAbsolutePath().normalize();
        this.fileTtl = Duration.ofMinutes(ttlMinutes);

        initializeStorageDirectory();

        log.info("Temporary audio storage initialized: directory={}, ttlMinutes={}", storageDirectory, ttlMinutes);
    }

    /**
     * 保存客户端上传的音频，并生成 file_id。
     */
    public StoredAudioFile store(MultipartFile file) {
        validateUpload(file);

        // 保留原有的惰性清理（如果不想开启定时任务，这个调用很有必要）
        cleanupExpiredFiles();

        initializeStorageDirectory();

        String originalFilename = resolveFilename(file);
        String extension = resolveExtension(originalFilename);
        String fileId = UUID.randomUUID().toString();

        Path targetPath = storageDirectory.resolve(fileId + extension).normalize();

        // 防路径穿越安全校验
        if (!targetPath.startsWith(storageDirectory)) {
            throw new IllegalStateException("Resolved upload path is outside the storage directory.");
        }

        Instant createdAt = Instant.now();
        Instant expiresAt = createdAt.plus(fileTtl);
        String contentType = resolveContentType(file, extension);

        try (InputStream inputStream = file.getInputStream()) {
            Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException error) {
            log.error("Failed to store uploaded audio: filename={}, targetPath={}", originalFilename, targetPath, error);
            throw new IllegalStateException("Unable to store uploaded audio file.", error);
        }

        StoredAudioFile storedFile = new StoredAudioFile(
                fileId, targetPath, originalFilename, contentType, file.getSize(), createdAt, expiresAt
        );

        storedFiles.put(fileId, storedFile);

        log.info("Audio file stored: fileId={}, filename={}, size={}, contentType={}, expiresAt={}",
                fileId, originalFilename, file.getSize(), contentType, expiresAt);

        return storedFile;
    }

    /**
     * 根据 file_id 获取音频。
     */
    public StoredAudioFile getRequired(String fileId) {
        String normalizedFileId = normalizeFileId(fileId);
        StoredAudioFile storedFile = storedFiles.get(normalizedFileId);

        if (storedFile == null) {
            throw new IllegalArgumentException("Audio file was not found for file_id: " + normalizedFileId);
        }

        if (Instant.now().isAfter(storedFile.expiresAt())) {
            deleteInternal(storedFile);
            throw new IllegalArgumentException("Audio file has expired for file_id: " + normalizedFileId);
        }

        if (!Files.isRegularFile(storedFile.path())) {
            storedFiles.remove(normalizedFileId);
            throw new IllegalStateException("Stored audio file is missing on disk: " + normalizedFileId);
        }

        return storedFile;
    }

    public void delete(String fileId) {
        String normalizedFileId = normalizeFileId(fileId);
        StoredAudioFile storedFile = storedFiles.remove(normalizedFileId);

        if (storedFile == null) {
            throw new IllegalArgumentException("Audio file was not found for file_id: " + normalizedFileId);
        }

        deleteFileIfExists(storedFile.path());
        log.info("Audio file deleted: fileId={}, filename={}", storedFile.fileId(), storedFile.originalFilename());
    }

    /**
     * 清除已经过期的文件。
     * 可选优化：使用 @Scheduled 注解实现后台自动定时清理 (每5分钟执行一次)。
     * 提示：需要在主类添加 @EnableScheduling 才能生效。
     */
    @Scheduled(fixedDelayString = "${deepguard.storage.cleanup-interval-ms:300000}")
    public int cleanupExpiredFiles() {
        Instant now = Instant.now();
        int removedCount = 0;

        for (StoredAudioFile storedFile : storedFiles.values()) {
            if (now.isAfter(storedFile.expiresAt())) {
                if (storedFiles.remove(storedFile.fileId(), storedFile)) {
                    deleteFileIfExists(storedFile.path());
                    removedCount++;
                }
            }
        }

        if (removedCount > 0) {
            log.info("Expired audio files cleaned: count={}", removedCount);
        }

        return removedCount;
    }

    private void validateUpload(MultipartFile file) {
        if (file == null) {
            throw new IllegalArgumentException("Uploaded audio file is required.");
        }
        if (file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded audio file must not be empty.");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("Uploaded audio file must not exceed 50 MB.");
        }

        String filename = resolveFilename(file);
        String extension = resolveExtension(filename);

        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("Unsupported audio extension: " + extension +
                    ". Supported extensions are .wav, .mp3 and .flac.");
        }
    }

    private String resolveFilename(MultipartFile file) {
        String filename = file.getOriginalFilename();

        if (filename == null || filename.isBlank()) {
            throw new IllegalArgumentException("Uploaded audio filename is required.");
        }

        filename = filename.replace('\\', '/');
        int separatorIndex = filename.lastIndexOf('/');
        if (separatorIndex >= 0) {
            filename = filename.substring(separatorIndex + 1);
        }

        filename = filename.trim();
        if (filename.isEmpty()) {
            throw new IllegalArgumentException("Uploaded audio filename is invalid.");
        }

        return filename;
    }

    private String resolveExtension(String filename) {
        String lowercaseFilename = filename.toLowerCase(Locale.ROOT);
        int extensionIndex = lowercaseFilename.lastIndexOf('.');

        if (extensionIndex < 0) {
            throw new IllegalArgumentException("Uploaded audio file must have an extension.");
        }

        return lowercaseFilename.substring(extensionIndex);
    }

    private String resolveContentType(MultipartFile file, String extension) {
        String contentType = file.getContentType();

        if (contentType != null && !contentType.isBlank() &&
                !contentType.equalsIgnoreCase("application/octet-stream")) {
            return contentType;
        }

        return switch (extension) {
            case ".wav" -> "audio/wav";
            case ".mp3" -> "audio/mpeg";
            case ".flac" -> "audio/flac";
            default -> "application/octet-stream";
        };
    }

    private String normalizeFileId(String fileId) {
        if (fileId == null || fileId.isBlank()) {
            throw new IllegalArgumentException("file_id must not be blank.");
        }

        String normalized = fileId.trim();
        try {
            UUID.fromString(normalized);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("file_id is not a valid UUID.", error);
        }

        return normalized;
    }

    private void initializeStorageDirectory() {
        try {
            Files.createDirectories(storageDirectory);
            // 新增写权限校验
            if (!Files.isWritable(storageDirectory)) {
                throw new IllegalStateException("Storage directory is not writable: " + storageDirectory);
            }
        } catch (IOException error) {
            throw new IllegalStateException("Unable to initialize audio storage directory: " + storageDirectory, error);
        }
    }

    private void deleteInternal(StoredAudioFile storedFile) {
        storedFiles.remove(storedFile.fileId(), storedFile);
        deleteFileIfExists(storedFile.path());
    }

    private void deleteFileIfExists(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException error) {
            log.warn("Unable to delete temporary audio file: {}", path, error);
        }
    }
}