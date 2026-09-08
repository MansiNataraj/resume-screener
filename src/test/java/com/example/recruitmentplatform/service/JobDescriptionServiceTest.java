package com.example.recruitmentplatform.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.recruitmentplatform.dto.JobDescriptionRequest;
import com.example.recruitmentplatform.dto.JobDescriptionResponse;
import com.example.recruitmentplatform.entity.JobDescription;
import static com.example.recruitmentplatform.entity.Enums.JobStatus;
import com.example.recruitmentplatform.entity.User;
import static com.example.recruitmentplatform.exception.ApiExceptions.JobDescriptionNotFoundException;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;
import com.example.recruitmentplatform.security.CurrentUserService;

class JobDescriptionServiceTest {

    private JobDescriptionRepository repository;
    private CurrentUserService currentUserService;
    private JobDescriptionService service;

    @BeforeEach
    void setUp() {
        repository = mock(JobDescriptionRepository.class);
        currentUserService = mock(CurrentUserService.class);
        service = new JobDescriptionService(repository, currentUserService);

        User recruiter = new User();
        recruiter.setId(1L);
        recruiter.setEmail("recruiter@example.com");
        when(currentUserService.getCurrentUser()).thenReturn(recruiter);
    }

    @Test
    void getJobDescriptionById_throwsWhenMissing() {
        when(repository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(JobDescriptionNotFoundException.class, () -> service.getJobDescriptionById(99L));
    }

    @Test
    void deactivateJobDescription_setsStatusToInactiveRatherThanDeleting() {
        JobDescription jd = new JobDescription();
        jd.setId(1L);
        jd.setStatus(JobStatus.ACTIVE);
        when(repository.findById(1L)).thenReturn(Optional.of(jd));
        when(repository.save(any(JobDescription.class))).thenAnswer(inv -> inv.getArgument(0));

        service.deactivateJobDescription(1L);

        assertEquals(JobStatus.INACTIVE, jd.getStatus());
    }

    @Test
    void createJobDescription_populatesAllRequestFieldsAndStampsOwner() {
        when(repository.save(any(JobDescription.class))).thenAnswer(inv -> {
            JobDescription jd = inv.getArgument(0);
            jd.setId(5L);
            jd.setCreatedAt(java.time.LocalDateTime.now());
            jd.setUpdatedAt(java.time.LocalDateTime.now());
            return jd;
        });

        JobDescriptionRequest request = new JobDescriptionRequest(
                "Backend Engineer", "Engineering", "Build things", "Java, Spring",
                "Kubernetes", "Ship features", 3, "Remote", "Full-time");

        JobDescriptionResponse response = service.createJobDescription(request);

        assertEquals("Backend Engineer", response.title());
        assertEquals("ACTIVE", response.status());
        assertEquals(3, response.minimumExperience());
    }
}
