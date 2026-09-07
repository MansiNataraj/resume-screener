package com.example.recruitmentplatform.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/**
 * Enables Spring's caching abstraction. spring.cache.type=simple
 * (application.properties) backs it with a plain in-memory
 * ConcurrentMapCacheManager - no Redis needed for this project's scale.
 *
 * Used for:
 *  - "jobDescriptions": individual JD lookups, since JDs are read far more
 *    often (every screening, every ranking) than they're written.
 *  - "screeningResults": the latest screening result per candidate/JD pair,
 *    so re-viewing a candidate doesn't repeatedly call the paid AI API.
 * Both caches are evicted explicitly when the underlying data changes -
 * see JobDescriptionService (on update/delete) and ScreeningService (on
 * a fresh screening or a candidate's resume being re-uploaded).
 */
@Configuration
@EnableCaching
public class CacheConfig {
}
