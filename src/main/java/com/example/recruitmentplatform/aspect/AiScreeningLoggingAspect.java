package com.example.recruitmentplatform.aspect;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Cross-cutting concern: every AI screening call costs money and adds
 * latency, so it's worth monitoring in one place rather than sprinkling
 * timing/logging code through AiScreeningService itself.
 *
 * Logs how long each call to AiScreeningService.screenCandidate took and
 * whether it succeeded or failed, which is exactly the kind of thing
 * you'd want in application logs to track AI cost/performance over time.
 */
@Aspect
@Component
public class AiScreeningLoggingAspect {

    private static final Logger log = LoggerFactory.getLogger(AiScreeningLoggingAspect.class);

    @Around("execution(* com.example.recruitmentplatform.service.AiScreeningService.screenCandidate(..))")
    public Object logAiScreeningCall(ProceedingJoinPoint joinPoint) throws Throwable {
        long start = System.currentTimeMillis();
        try {
            Object result = joinPoint.proceed();
            long durationMs = System.currentTimeMillis() - start;
            log.info("AI screening call succeeded in {} ms", durationMs);
            return result;
        } catch (Throwable ex) {
            long durationMs = System.currentTimeMillis() - start;
            log.warn("AI screening call failed after {} ms: {}", durationMs, ex.getMessage());
            throw ex;
        }
    }
}
