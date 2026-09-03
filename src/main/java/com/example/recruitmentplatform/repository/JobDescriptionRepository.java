package com.example.recruitmentplatform.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.recruitmentplatform.entity.JobDescription;

public interface JobDescriptionRepository extends JpaRepository<JobDescription, Long> {
}
