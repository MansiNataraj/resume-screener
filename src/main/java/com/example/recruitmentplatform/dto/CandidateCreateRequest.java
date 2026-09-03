package com.example.recruitmentplatform.dto;

import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import lombok.Getter;
import lombok.Setter;

/**
 * Multipart form fields submitted when uploading a candidate's resume.
 * A plain class (not a record) because it's populated via @ModelAttribute
 * form binding, which needs a no-args constructor and setters.
 */
@Getter
@Setter
public class CandidateCreateRequest {

    @NotBlank(message = "Name must not be blank")
    private String name;

    @NotBlank(message = "Email must not be blank")
    @Email(message = "Email must be a valid email address")
    private String email;

    private String phone;

    @NotNull(message = "Resume file must be provided")
    private MultipartFile resume;
}
