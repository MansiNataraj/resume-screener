package com.example.recruitmentplatform.dto;

import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;

import lombok.Getter;
import lombok.Setter;

/**
 * Multipart form fields submitted when uploading a candidate's resume.
 * A plain class (not a record) because it's populated via @ModelAttribute
 * form binding, which needs a no-args constructor and setters.
 *
 * Name/email/phone are all optional here: by default they are read
 * automatically from the resume PDF itself (see
 * CandidateService#resolveContact). They only exist on this DTO so a
 * caller (e.g. a future admin correction flow) can explicitly override
 * what was auto-detected - the Thymeleaf UI does not collect them.
 */
@Getter
@Setter
public class CandidateCreateRequest {

    private String name;

    @Email(message = "Email must be a valid email address")
    private String email;

    private String phone;

    @NotNull(message = "Resume file must be provided")
    private MultipartFile resume;
}
