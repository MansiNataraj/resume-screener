package com.example.recruitmentplatform.util;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.lang.Nullable;
import org.springframework.web.multipart.MultipartFile;

/**
 * A {@link MultipartFile} backed entirely by an in-memory byte array, with
 * no dependency on the HTTP request that originally carried it.
 *
 * Why this exists: Spring's real MultipartFile implementations are only
 * guaranteed readable for the lifetime of the HTTP request that received
 * them - the servlet container cleans up the underlying temp file/part
 * once that request completes. Bulk resume upload processes files on
 * background worker threads (see BulkUploadService), well after the HTTP
 * request that submitted them has already returned a 202 Accepted - so by
 * the time a worker thread got around to reading the original
 * MultipartFile, its backing storage could already be gone, which is
 * exactly what was causing bulk-uploaded resumes to intermittently fail
 * validation as "empty" even though the files themselves were fine.
 *
 * The fix: BulkUploadService reads every file's bytes into one of these,
 * synchronously, on the request thread, before ever handing work off to
 * the background pool. Everything downstream (validation, storage, text
 * extraction) keeps working against the plain MultipartFile interface
 * unchanged - only the concrete implementation passed in is different.
 */
public class InMemoryMultipartFile implements MultipartFile {

    private final String name;
    private final String originalFilename;
    private final String contentType;
    private final byte[] content;

    public InMemoryMultipartFile(String name, @Nullable String originalFilename, @Nullable String contentType, byte[] content) {
        this.name = name;
        this.originalFilename = originalFilename;
        this.contentType = contentType;
        this.content = content != null ? content : new byte[0];
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    @Nullable
    public String getOriginalFilename() {
        return originalFilename;
    }

    @Override
    @Nullable
    public String getContentType() {
        return contentType;
    }

    @Override
    public boolean isEmpty() {
        return content.length == 0;
    }

    @Override
    public long getSize() {
        return content.length;
    }

    @Override
    public byte[] getBytes() {
        return content;
    }

    @Override
    public InputStream getInputStream() {
        return new ByteArrayInputStream(content);
    }

    @Override
    public void transferTo(File dest) throws IOException {
        try (FileOutputStream out = new FileOutputStream(dest)) {
            out.write(content);
        }
    }

    @Override
    public void transferTo(Path dest) throws IOException {
        Files.write(dest, content);
    }
}
