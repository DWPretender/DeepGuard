package com.deepguard.server.storage;

import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

/**
 * 将已经保存在磁盘中的临时音频文件适配为 MultipartFile。
 *
 * 这样现有的 InferenceClient 不需要修改，
 * 仍然可以通过 MultipartFile 将音频发送给 FastAPI。
 */
public final class StoredAudioMultipartFile implements MultipartFile {

    private static final String FORM_FIELD_NAME = "file";

    private final StoredAudioFile storedFile;

    public StoredAudioMultipartFile(StoredAudioFile storedFile)
    {
        this.storedFile = Objects.requireNonNull(storedFile, "storedFile must not be null.");

        if (!Files.isRegularFile(storedFile.path()))
        {
            throw new IllegalArgumentException("Stored audio file does not exist: " + storedFile.fileId());
        }
    }

    /**
     * multipart 表单中的字段名称。
     */
    @Override
    public String getName() {
        return FORM_FIELD_NAME;
    }

    /**
     * 返回用户上传时的原始文件名。
     */
    @Override
    public String getOriginalFilename() {
        return storedFile.originalFilename();
    }

    @Override
    public String getContentType() {
        return storedFile.contentType();
    }

    @Override
    public boolean isEmpty() {
        return storedFile.size() <= 0;
    }

    @Override
    public long getSize() {
        return storedFile.size();
    }

    /**
     * 该方法会一次性读取整个文件。
     *
     * 当前 InferenceClient 主要使用 getResource()，
     * 通常不会直接调用这里。
     */
    @Override
    public byte[] getBytes()
            throws IOException {
        return Files.readAllBytes(
                storedFile.path()
        );
    }

    /**
     * InferenceClient 调用 getResource() 后，
     * 最终会通过该输入流读取音频内容。
     */
    @Override
    public InputStream getInputStream()
            throws IOException {
        return Files.newInputStream(
                storedFile.path()
        );
    }

    @Override
    public void transferTo(
            File destination
    ) throws IOException, IllegalStateException {
        Objects.requireNonNull(
                destination,
                "destination must not be null."
        );

        Files.copy(
                storedFile.path(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING
        );
    }
}