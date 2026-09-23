package com.learnhub.documentmanagement.dto.request;

import java.util.Map;
import lombok.Data;

@Data
public class MarkdownPreviewRequest {
	private String markdown;
	private String orientation;
	private String activityName;
	private boolean exerciseSheet;
	private boolean boardImage;
	// Optional: markdown type (e.g. "cover_sheet") and activity metadata used to
	// fill in the metadata parts of the document
	private String markdownType;
	private Map<String, Object> metadata;
}
