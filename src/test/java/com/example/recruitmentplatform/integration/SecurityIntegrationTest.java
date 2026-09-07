package com.example.recruitmentplatform.integration;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * End-to-end security tests through the real Spring Security filter
 * chain (MockMvc against the full application context, H2 in place of
 * Postgres - see src/test/resources/application.properties). This is
 * what actually proves the JWT + @PreAuthorize + resource-ownership
 * story works together, as opposed to the unit tests elsewhere that
 * verify each piece (JwtService, ResourceOwnershipService) in isolation.
 *
 * Covers exactly the security test requirements: an unauthenticated
 * request is rejected (401), an authenticated recruiter can act on their
 * own resources (200/201), and a recruiter cannot act on another
 * recruiter's job description (403).
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String registerAndGetToken(String email) throws Exception {
        String body = objectMapper.writeValueAsString(new RegisterPayload("Test Recruiter", email, "password123"));
        String response = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("token").asText();
    }

    private Long createJobDescription(String token) throws Exception {
        String body = """
                {"title":"Backend Engineer","department":"Engineering","description":"Build things",
                 "requiredSkills":"Java","preferredSkills":"Spring","responsibilities":"Ship features",
                 "minimumExperience":2,"location":"Remote","employmentType":"Full-time"}
                """;
        String response = mockMvc.perform(post("/api/job-descriptions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    @Test
    void unauthenticatedRequestToProtectedEndpoint_isRejectedWith401() throws Exception {
        String body = """
                {"title":"Some Role","description":"Some description"}
                """;
        mockMvc.perform(post("/api/job-descriptions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedRecruiter_canCreateAndReadTheirOwnJobDescription() throws Exception {
        String token = registerAndGetToken("owner-" + System.nanoTime() + "@example.com");
        Long jobId = createJobDescription(token);

        mockMvc.perform(get("/api/job-descriptions/" + jobId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(jobId.intValue())));
    }

    @Test
    void recruiter_cannotUpdateAnotherRecruitersJobDescription() throws Exception {
        String ownerToken = registerAndGetToken("owner-" + System.nanoTime() + "@example.com");
        Long jobId = createJobDescription(ownerToken);

        String otherToken = registerAndGetToken("other-" + System.nanoTime() + "@example.com");

        String updateBody = """
                {"title":"Hijacked Title","description":"Should not be allowed"}
                """;
        mockMvc.perform(put("/api/job-descriptions/" + jobId)
                        .header("Authorization", "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isForbidden());
    }

    @Test
    void recruiter_canUpdateTheirOwnJobDescription() throws Exception {
        String token = registerAndGetToken("owner-" + System.nanoTime() + "@example.com");
        Long jobId = createJobDescription(token);

        String updateBody = """
                {"title":"Updated Title","description":"Updated description"}
                """;
        mockMvc.perform(put("/api/job-descriptions/" + jobId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title", is("Updated Title")));
    }

    private record RegisterPayload(String fullName, String email, String password) {
    }
}
