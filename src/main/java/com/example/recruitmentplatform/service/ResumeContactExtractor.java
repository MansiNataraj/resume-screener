package com.example.recruitmentplatform.service;

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Best-effort extraction of a candidate's name, email, and phone number
 * directly from their resume text, so recruiters don't have to manually
 * retype contact details that are already in the PDF.
 *
 * This is a heuristic, not a guarantee: resumes are free-form documents,
 * so the name guess in particular can be wrong for unusual layouts. Email
 * extraction is the most reliable (a strict regex match), which is why it
 * is the one piece of contact info this service insists on finding -
 * without an email there is no reliable way to identify or deduplicate a
 * candidate.
 */
class ResumeContactExtractor {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private static final Pattern PHONE_PATTERN =
            Pattern.compile("(\\+?\\d[\\d .()-]{7,}\\d)");

    private static final Pattern NAME_LINE_PATTERN =
            Pattern.compile("^[A-Za-z][A-Za-z.'-]*(?: [A-Za-z][A-Za-z.'-]*){0,4}$");

    record ExtractedContact(String name, String email, String phone) {
    }

    ExtractedContact extract(String resumeText) {
        return new ExtractedContact(guessName(resumeText), firstMatch(EMAIL_PATTERN, resumeText),
                firstMatch(PHONE_PATTERN, resumeText));
    }

    private String firstMatch(Pattern pattern, String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group().trim() : null;
    }

    /**
     * Most resumes open with the candidate's name as the first
     * substantive line. We scan the first few non-blank lines and accept
     * the first one that looks like "First Last" (letters/spaces/periods
     * only, 1-5 words, no email or phone digits in it) rather than
     * something like a section header or an address line.
     */
    private String guessName(String text) {
        if (text == null) {
            return null;
        }
        String[] lines = text.split("\\r?\\n");
        int linesChecked = 0;
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            linesChecked++;
            if (linesChecked > 8) {
                break;
            }
            if (line.length() > 60) {
                continue;
            }
            if (NAME_LINE_PATTERN.matcher(line).matches()) {
                long wordCount = Arrays.stream(line.split("\\s+")).count();
                if (wordCount >= 2 && wordCount <= 5) {
                    return line;
                }
            }
        }
        return null;
    }
}
