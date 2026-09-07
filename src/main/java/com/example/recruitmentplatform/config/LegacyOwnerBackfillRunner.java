package com.example.recruitmentplatform.config;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.recruitmentplatform.entity.JobDescription;
import com.example.recruitmentplatform.entity.User;
import com.example.recruitmentplatform.repository.JobDescriptionRepository;
import com.example.recruitmentplatform.repository.UserRepository;

/**
 * One-time data migration for accounts that were using this app before the
 * JobDescription.owner column (and the resource-ownership authorization it
 * backs) was introduced. Those existing rows have owner_id = NULL, which
 * @PreAuthorize's ownership checks correctly treat as "belongs to nobody" -
 * without this, every recruiter would be locked out of their own
 * pre-existing job descriptions after upgrading.
 *
 * This only acts when the situation is unambiguous: exactly one recruiter
 * account exists. In that case every orphaned JobDescription is safely
 * assumed to be theirs, and is backfilled automatically on startup. With
 * zero or multiple accounts there's no way to know who a legacy JD
 * actually belongs to, so this deliberately does nothing and logs a
 * warning instead of guessing - a wrong guess here would silently hand one
 * recruiter's data to another.
 *
 * Idempotent: it only ever touches rows where owner is still null, so on
 * every later startup (once nothing is orphaned) this is a no-op.
 */
@Component
public class LegacyOwnerBackfillRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LegacyOwnerBackfillRunner.class);

    private final JobDescriptionRepository jobDescriptionRepository;
    private final UserRepository userRepository;

    public LegacyOwnerBackfillRunner(JobDescriptionRepository jobDescriptionRepository, UserRepository userRepository) {
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.userRepository = userRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<JobDescription> orphaned = jobDescriptionRepository.findByOwnerIsNull();
        if (orphaned.isEmpty()) {
            return;
        }

        List<User> users = userRepository.findAll();
        if (users.size() != 1) {
            log.warn("Found {} job description(s) with no owner, but there are {} recruiter accounts - "
                    + "cannot safely guess who they belong to. Leaving them as-is; assign ownership manually.",
                    orphaned.size(), users.size());
            return;
        }

        User onlyRecruiter = users.get(0);
        for (JobDescription jd : orphaned) {
            jd.setOwner(onlyRecruiter);
        }
        jobDescriptionRepository.saveAll(orphaned);
        log.info("Backfilled owner={} on {} legacy job description(s) created before ownership was introduced.",
                onlyRecruiter.getEmail(), orphaned.size());
    }
}
