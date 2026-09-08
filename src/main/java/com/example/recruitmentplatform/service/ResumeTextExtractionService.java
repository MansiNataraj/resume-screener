package com.example.recruitmentplatform.service;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

import static com.example.recruitmentplatform.exception.ApiExceptions.ResumeTextExtractionException;

/**
 * Extracts plain text from a stored resume PDF using Apache PDFBox.
 * Only handles text-based PDFs - scanned/image-only resumes have no
 * extractable text and will fail with ResumeTextExtractionException.
 */
@Service
public class ResumeTextExtractionService {

    public String extractText(Path resumeFilePath) {
        try (PDDocument document = Loader.loadPDF(resumeFilePath.toFile())) {
            String text = new PDFTextStripper().getText(document);

            if (text == null || text.isBlank()) {
                throw new ResumeTextExtractionException(
                        "No extractable text found in the resume PDF. Scanned/image-only PDFs are not supported yet.");
            }

            return text;
        } catch (IOException e) {
            throw new ResumeTextExtractionException("Failed to read resume PDF: " + e.getMessage());
        }
    }
}
