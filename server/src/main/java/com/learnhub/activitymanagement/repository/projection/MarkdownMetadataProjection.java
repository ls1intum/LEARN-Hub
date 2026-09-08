package com.learnhub.activitymanagement.repository.projection;

import com.learnhub.activitymanagement.entity.enums.MarkdownType;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Lightweight projection of an {@code ActivityMarkdown} that deliberately omits
 * the (potentially very large) {@code content} column. Used for listings such
 * as the drafts overview, where only markdown metadata and the presence of a
 * board image are needed.
 */
public interface MarkdownMetadataProjection {

	UUID getActivityId();

	UUID getId();

	MarkdownType getType();

	boolean isLandscape();

	LocalDateTime getCreatedAt();

	boolean getHasContent();
}
