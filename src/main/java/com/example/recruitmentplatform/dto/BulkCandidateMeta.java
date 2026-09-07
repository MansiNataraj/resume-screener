package com.example.recruitmentplatform.dto;

/**
 * Metadata for one resume file in a bulk upload request, matched to its
 * MultipartFile by original filename.
 */
public class BulkCandidateMeta {

    private String fileName;
    private String name;
    private String email;
    private String phone;

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }
}
