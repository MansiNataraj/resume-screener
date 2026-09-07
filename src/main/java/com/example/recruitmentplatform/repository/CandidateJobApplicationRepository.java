package com.example.recruitmentplatform.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitmentplatform.entity.CandidateJobApplication;

public interface CandidateJobApplicationRepository extends JpaRepository<CandidateJobApplication, Long> {
    List<CandidateJobApplication> findByJobDescriptionId(Long jobDescriptionId);
    List<CandidateJobApplication> findByCandidateId(Long candidateId);
    Optional<CandidateJobApplication> findByCandidateIdAndJobDescriptionId(Long candidateId, Long jobDescriptionId);
    boolean existsByCandidateIdAndJobDescriptionId(Long candidateId, Long jobDescriptionId);

    /**
     * Used by ResourceOwnershipService: a candidate is visible to a
     * recruiter if that candidate has at least one application against a
     * JD the recruiter owns. Candidates aren't owned directly (they can
     * apply to many JDs from many recruiters), so this is the natural,
     * honest definition of "can this recruiter see this candidate."
     */
    boolean existsByCandidateIdAndJobDescription_Owner_Email(Long candidateId, String ownerEmail);
}
