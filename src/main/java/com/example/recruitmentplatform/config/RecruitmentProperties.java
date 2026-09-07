package com.example.recruitmentplatform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Business configuration for recruitment/screening rules and the bulk
 * concurrency pipeline, gathered in one place instead of scattered
 * {@code @Value} magic numbers. All of these are meant to be tuned via
 * environment variables (RECRUITMENT_MATCH_THRESHOLD, etc.) without a
 * code change.
 */
@Component
@ConfigurationProperties(prefix = "recruitment")
public class RecruitmentProperties {

    /**
     * A candidate at or above this percentage on the JD they applied to
     * is SELECTED-eligible (still subject to the recruiter's own
     * decision - see RecruiterDecision).
     */
    private int matchThreshold = 65;

    /**
     * How much better a candidate's best score against some OTHER active
     * JD must be, compared to their score on the JD they applied to,
     * before they're routed to OTHER_JOB_MATCH instead of REJECTED. This
     * prevents noisy 1-2 point differences from bouncing a candidate to
     * a different posting.
     */
    private int otherJobMinScoreDifference = 10;

    /** Maximum accepted resume upload size, e.g. "5MB". */
    private String maxFileSize = "5MB";

    /** Fixed number of worker threads consuming the bulk-upload BlockingQueue. */
    private int workerCount = 4;

    /** Bounded capacity of the bulk-upload BlockingQueue. */
    private int queueCapacity = 50;

    public int getMatchThreshold() {
        return matchThreshold;
    }

    public void setMatchThreshold(int matchThreshold) {
        this.matchThreshold = matchThreshold;
    }

    public int getOtherJobMinScoreDifference() {
        return otherJobMinScoreDifference;
    }

    public void setOtherJobMinScoreDifference(int otherJobMinScoreDifference) {
        this.otherJobMinScoreDifference = otherJobMinScoreDifference;
    }

    public String getMaxFileSize() {
        return maxFileSize;
    }

    public void setMaxFileSize(String maxFileSize) {
        this.maxFileSize = maxFileSize;
    }

    public int getWorkerCount() {
        return workerCount;
    }

    public void setWorkerCount(int workerCount) {
        this.workerCount = workerCount;
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }
}
