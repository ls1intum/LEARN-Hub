package com.learnhub.documentmanagement.controller;

import com.learnhub.activitymanagement.entity.ActivityMarkdown;
import com.learnhub.activitymanagement.entity.enums.MarkdownType;
import com.learnhub.activitymanagement.repository.ActivityMarkdownRepository;
import com.learnhub.documentmanagement.dto.request.MarkdownPreviewRequest;
import com.learnhub.documentmanagement.service.ActivityMetadataMarkdownService;
import com.learnhub.documentmanagement.service.ActivityMetadataMarkdownService.ActivityMetadata;
import com.learnhub.documentmanagement.service.DocxCacheService;
import com.learnhub.documentmanagement.service.MarkdownToDocxService;
import com.learnhub.documentmanagement.service.MarkdownToPdfService;
import com.learnhub.dto.response.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/markdowns")
@Tag(name = "Markdowns", description = "Markdown rendering and export endpoints")
public class MarkdownController {

	private static final Logger logger = LoggerFactory.getLogger(MarkdownController.class);

	@Autowired
	private ActivityMarkdownRepository markdownRepository;

	@Autowired
	private MarkdownToPdfService markdownToPdfService;

	@Autowired
	private MarkdownToDocxService markdownToDocxService;

	@Autowired
	private DocxCacheService docxCacheService;

	@Autowired
	private ActivityMetadataMarkdownService activityMetadataMarkdownService;

	@GetMapping("/capabilities")
	@PreAuthorize("permitAll()")
	@Operation(summary = "Server capabilities", description = "Returns which export features are available based on server configuration")
	public ResponseEntity<Map<String, Boolean>> getCapabilities() {
		return ResponseEntity.ok(Map.of("docxAvailable", markdownToDocxService.isAvailable()));
	}

	@GetMapping("/{markdownId}/pdf")
	@PreAuthorize("permitAll()")
	@Operation(summary = "Get markdown as PDF", description = "Render a stored markdown entry as a PDF document")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Markdown PDF", content = @Content(mediaType = "application/pdf", schema = @Schema(type = "string", format = "binary")))})
	public ResponseEntity<?> getMarkdownPdf(@PathVariable UUID markdownId) {
		logger.info("GET /api/markdowns/{}/pdf - Render markdown as PDF", markdownId);
		try {
			ActivityMarkdown markdown = markdownRepository.findWithActivityById(markdownId).orElse(null);
			if (markdown == null) {
				return ResponseEntity.status(404).body(ErrorResponse.of("Markdown not found"));
			}
			if (markdown.getContent() == null || markdown.getContent().trim().isEmpty()) {
				return ResponseEntity.status(404).body(ErrorResponse.of("Markdown content is empty"));
			}
			String content = activityMetadataMarkdownService.apply(markdown.getContent(), markdown.getType(),
					ActivityMetadata.from(markdown.getActivity()));

			String activityName = markdown.getActivity() != null ? markdown.getActivity().getName() : "";
			String documentTitle = buildDocumentTitle(activityName, markdown.getType().getValue());
			boolean exerciseSheet = markdown.getType() == MarkdownType.EXERCISE;
			boolean isBoardImage = markdown.getType() == MarkdownType.BOARD_IMAGE;
			byte[] pdfBytes = markdownToPdfService.renderMarkdownToPdf(content, markdown.isLandscape(), activityName,
					exerciseSheet, isBoardImage);
			pdfBytes = markdownToPdfService.applyDocumentTitle(pdfBytes, documentTitle);

			String downloadName = sanitizeFilename(documentTitle) + ".pdf";

			HttpHeaders headers = new HttpHeaders();
			headers.setContentType(MediaType.APPLICATION_PDF);
			headers.setContentDisposition(
					ContentDisposition.inline().filename(downloadName, StandardCharsets.UTF_8).build());
			headers.setContentLength(pdfBytes.length);

			return ResponseEntity.ok().headers(headers).body(pdfBytes);
		} catch (Exception e) {
			logger.error("GET /api/markdowns/{}/pdf - Failed: {}", markdownId, e.getMessage());
			return ResponseEntity.status(500).body(ErrorResponse.of("Failed to render PDF: " + e.getMessage()));
		}
	}

	@GetMapping("/{markdownId}/docx")
	@PreAuthorize("isAuthenticated()")
	@SecurityRequirement(name = "BearerAuth")
	@Operation(summary = "Get markdown as DOCX", description = "Render a stored markdown entry as a Word document (authenticated users only)")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Markdown DOCX", content = @Content(mediaType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document", schema = @Schema(type = "string", format = "binary")))})
	public ResponseEntity<?> getMarkdownDocx(@PathVariable UUID markdownId) {
		logger.info("GET /api/markdowns/{}/docx - Render markdown as DOCX", markdownId);
		if (!markdownToDocxService.isAvailable()) {
			return ResponseEntity.status(503).body(ErrorResponse
					.of("DOCX export is not available: Adobe PDF Services credentials are not configured"));
		}
		try {
			ActivityMarkdown markdown = markdownRepository.findWithActivityById(markdownId).orElse(null);
			if (markdown == null) {
				return ResponseEntity.status(404).body(ErrorResponse.of("Markdown not found"));
			}
			if (markdown.getContent() == null || markdown.getContent().trim().isEmpty()) {
				return ResponseEntity.status(404).body(ErrorResponse.of("Markdown content is empty"));
			}
			String content = activityMetadataMarkdownService.apply(markdown.getContent(), markdown.getType(),
					ActivityMetadata.from(markdown.getActivity()));

			boolean exerciseSheet = markdown.getType() == MarkdownType.EXERCISE;
			String activityName = markdown.getActivity() != null ? markdown.getActivity().getName() : "";
			LocalDateTime effectiveTimestamp = markdown.getUpdatedAt() != null
					? markdown.getUpdatedAt()
					: markdown.getCreatedAt();

			byte[] docxBytes = docxCacheService.getOrGenerate(markdownId, effectiveTimestamp,
					() -> markdownToDocxService.renderMarkdownToDocx(content, markdown.isLandscape(), activityName,
							exerciseSheet));

			String downloadName = sanitizeFilename(markdown.getType().getValue()) + ".docx";

			HttpHeaders headers = new HttpHeaders();
			headers.setContentType(MediaType
					.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
			headers.setContentDisposition(
					ContentDisposition.attachment().filename(downloadName, StandardCharsets.UTF_8).build());
			headers.setContentLength(docxBytes.length);

			return ResponseEntity.ok().headers(headers).body(docxBytes);
		} catch (Exception e) {
			logger.error("GET /api/markdowns/{}/docx - Failed: {}", markdownId, e.getMessage());
			return ResponseEntity.status(500).body(ErrorResponse.of("Failed to render DOCX: " + e.getMessage()));
		}
	}

	@PostMapping("/preview-pdf")
	@PreAuthorize("hasRole('ADMIN')")
	@SecurityRequirement(name = "BearerAuth")
	@Operation(summary = "Preview markdown as PDF", description = "Render raw markdown text to a preview PDF (admin only)")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Preview PDF", content = @Content(mediaType = "application/pdf", schema = @Schema(type = "string", format = "binary")))})
	public ResponseEntity<?> previewMarkdownPdf(@RequestBody MarkdownPreviewRequest request) {
		logger.info("POST /api/markdowns/preview-pdf called");
		try {
			String markdown = request.getMarkdown();
			if (markdown == null || markdown.trim().isEmpty()) {
				return ResponseEntity.badRequest().body(ErrorResponse.of("markdown is required"));
			}

			// Preview uses landscape by default; orientation param is optional
			markdown = activityMetadataMarkdownService.apply(markdown, parseMarkdownType(request.getMarkdownType()),
					ActivityMetadata.from(request.getMetadata()));

			String orientation = request.getOrientation();
			boolean landscape = orientation == null || !"portrait".equalsIgnoreCase(orientation);
			String activityName = request.getActivityName();
			byte[] pdfBytes = markdownToPdfService.renderMarkdownToPdf(markdown, landscape,
					activityName != null ? activityName : "", request.isExerciseSheet(), request.isBoardImage());
			String documentTitle = (activityName == null || activityName.isBlank())
					? "Markdown Preview"
					: activityName.trim() + " Preview";
			pdfBytes = markdownToPdfService.applyDocumentTitle(pdfBytes, documentTitle);

			HttpHeaders headers = new HttpHeaders();
			headers.setContentType(MediaType.APPLICATION_PDF);
			headers.setContentDisposition(ContentDisposition.inline()
					.filename(sanitizeFilename(documentTitle) + ".pdf", StandardCharsets.UTF_8).build());
			headers.setContentLength(pdfBytes.length);

			return ResponseEntity.ok().headers(headers).body(pdfBytes);
		} catch (Exception e) {
			logger.error("POST /api/markdowns/preview-pdf - Failed: {}", e.getMessage());
			return ResponseEntity.status(500).body(ErrorResponse.of("Failed to render preview PDF: " + e.getMessage()));
		}
	}

	private MarkdownType parseMarkdownType(String type) {
		if (type == null || type.isBlank()) {
			return null;
		}
		try {
			return MarkdownType.fromValue(type);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private String sanitizeFilename(String name) {
		if (name == null || name.isBlank()) {
			return "markdown";
		}
		String sanitized = name.replaceAll("[^a-zA-Z0-9._\\- ]", "_").trim();
		return sanitized.isEmpty() ? "markdown" : sanitized;
	}

	private String buildDocumentTitle(String activityName, String sectionName) {
		if (activityName == null || activityName.isBlank()) {
			return sectionName;
		}
		return activityName.trim() + " " + sectionName;
	}
}
