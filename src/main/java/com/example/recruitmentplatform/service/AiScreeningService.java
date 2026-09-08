package com.example.recruitmentplatform.service;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.stereotype.Service;

import com.example.recruitmentplatform.dto.AiScreeningResult;
import com.example.recruitmentplatform.entity.JobDescription;
import static com.example.recruitmentplatform.exception.ApiExceptions.AiScreeningException;

/**
 * Sends a job description and a candidate's resume text to the configured
 * OpenAI chat model and asks it to produce a structured, evidence-backed
 * match evaluation. This is a screening aid for the recruiter - not an
 * automated hiring decision (see CandidateJobApplication#recruiterDecision,
 * which is what recruiters actually act on).
 */
@Service
public class AiScreeningService {

    private static final Logger log = LoggerFactory.getLogger(AiScreeningService.class);

    // Resumes can be long; keep the prompt (and cost) bounded.
    private static final int MAX_RESUME_CHARS = 8000;

    private static final String SCREENING_PROMPT = """
            You are helping a recruiter screen a candidate for a job opening.

            Job Description:
            Title: {jobTitle}
            Department: {jobDepartment}
            Description: {jobDescription}
            Required Skills: {requiredSkills}
            Preferred Skills: {preferredSkills}
            Responsibilities: {responsibilities}
            Minimum Experience (years): {minimumExperience}

            Candidate Resume:
            {resumeText}

            Evaluate how well this candidate matches the job description above.
            Base the evaluation only on job-relevant information: required and
            preferred skills, relevant work experience, technical
            qualifications, and the responsibilities described in the job.
            Do not consider the candidate's name, gender, age, ethnicity,
            nationality, marital status, disability, or any other personal
            characteristic unrelated to job qualifications.

            Only use information that is actually present in the resume text.
            Do not assume or invent skills, employers, degrees, or experience
            that are not stated in the resume. Every entry in "evidence" must
            be a short direct quote or close paraphrase of text that actually
            appears in the resume - if you cannot point to specific resume
            text supporting a conclusion, do not include that conclusion.

            Return:
            - matchPercentage: a whole number from 0 to 100 representing how well
              the candidate satisfies the stated requirements.
            - summary: a short one to two sentence summary of the overall fit.
            - matchingSkills: required/preferred skills the candidate demonstrably has.
            - missingSkills: required skills the candidate does not appear to have.
            - relevantExperience: a short description of the candidate's relevant
              experience for this role.
            - experienceGap: specifically what experience (seniority, domain,
              years) the role calls for that the candidate does not appear to
              have. Empty string if there is no notable gap.
            - educationMatch: whether the candidate's stated education (if any)
              meets, exceeds, or falls short of what the role calls for.
            - strengths: a list of the candidate's strongest, most specific
              points for this role.
            - concerns: a list of gaps or concerns a recruiter should be aware of.
            - evidence: a map from each notable matching or missing skill/topic
              (use the same text as it appears in matchingSkills/missingSkills)
              to a short quote or close paraphrase of the resume text that
              supports that conclusion. For a missing skill, the evidence is a
              short note that it does not appear in the resume.
            - recommendation: one of STRONG_MATCH, GOOD_MATCH, WEAK_MATCH,
              NOT_A_MATCH, reflecting only your assessment above.

            This result is an AI-generated screening aid to assist the recruiter.
            It is not a final hiring decision - the recruiter decides.
            """;

    private final ChatClient chatClient;

    public AiScreeningService(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    public AiScreeningResult screenCandidate(JobDescription jobDescription, String resumeText) {
        Prompt prompt = buildPrompt(jobDescription, resumeText);

        AiScreeningResult result;
        try {
            result = chatClient.prompt(prompt)
                    .call()
                    .entity(AiScreeningResult.class);
        } catch (Exception e) {
            log.error("AI screening call failed for job description id {}: {}",
                    jobDescription.getId(), e.getMessage(), e);
            throw new AiScreeningException("Could not get a screening result from the AI model", e);
        }

        if (result == null) {
            throw new AiScreeningException("The AI model did not return a screening result");
        }

        validateMatchPercentage(result.matchPercentage());

        return result;
    }

    private Prompt buildPrompt(JobDescription jobDescription, String resumeText) {
        PromptTemplate promptTemplate = new PromptTemplate(SCREENING_PROMPT);

        String trimmedResumeText = resumeText.length() > MAX_RESUME_CHARS
                ? resumeText.substring(0, MAX_RESUME_CHARS)
                : resumeText;

        return promptTemplate.create(Map.of(
                "jobTitle", valueOrDefault(jobDescription.getTitle()),
                "jobDepartment", valueOrDefault(jobDescription.getDepartment()),
                "jobDescription", valueOrDefault(jobDescription.getDescription()),
                "requiredSkills", valueOrDefault(jobDescription.getRequiredSkills()),
                "preferredSkills", valueOrDefault(jobDescription.getPreferredSkills()),
                "responsibilities", valueOrDefault(jobDescription.getResponsibilities()),
                "minimumExperience", jobDescription.getMinimumExperience() == null
                        ? "Not specified"
                        : jobDescription.getMinimumExperience().toString(),
                "resumeText", trimmedResumeText
        ));
    }

    private void validateMatchPercentage(Integer matchPercentage) {
        if (matchPercentage == null || matchPercentage < 0 || matchPercentage > 100) {
            throw new AiScreeningException("AI returned an invalid match percentage: " + matchPercentage);
        }
    }

    private String valueOrDefault(String value) {
        return (value == null || value.isBlank()) ? "Not specified" : value;
    }
}
