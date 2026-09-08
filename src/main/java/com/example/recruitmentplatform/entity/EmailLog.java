package com.example.recruitmentplatform.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import static com.example.recruitmentplatform.entity.Enums.EmailStatus;
import static com.example.recruitmentplatform.entity.Enums.EmailType;

/**
 * Records every email the application attempted to send a candidate, so
 * recruiters can see what's already gone out and whether it succeeded.
 */
@Entity
@Table(name = "email_logs")
@Getter
@Setter
@NoArgsConstructor
public class EmailLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "candidate_id", nullable = false)
    private Candidate candidate;

    @Column(name = "recipient_email", nullable = false)
    private String recipientEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "email_type", nullable = false)
    private EmailType emailType;

    // Which job description this email was about - nullable (a handful of
    // very old rows and any future email sent without JD context won't
    // have one), and deliberately NOT nullable=false: this column was
    // added to a table that may already have rows, and Hibernate's
    // ddl-auto=update silently fails to add a NOT NULL column to a
    // populated table (see CandidateJobApplication.recruiterDecision for
    // the same lesson learned the hard way). Used to scope "have we
    // already emailed this candidate about this job" checks so a
    // REJECTION for one job can never block a SELECTED_CANDIDATE email for
    // a different one.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_description_id")
    private JobDescription jobDescription;

    @Column(nullable = false)
    private String subject;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EmailStatus status;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "sent_at", nullable = false, updatable = false)
    private LocalDateTime sentAt;

    @PrePersist
    protected void onCreate() {
        this.sentAt = LocalDateTime.now();
    }
}
