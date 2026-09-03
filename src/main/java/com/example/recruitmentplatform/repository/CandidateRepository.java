package com.example.recruitmentplatform.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitmentplatform.entity.Candidate;

public interface CandidateRepository extends JpaRepository<Candidate, Long> {

    List<Candidate> findByJobDescriptionId(Long jobDescriptionId);
}
