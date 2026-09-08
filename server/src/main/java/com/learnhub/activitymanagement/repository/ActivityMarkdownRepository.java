package com.learnhub.activitymanagement.repository;

import com.learnhub.activitymanagement.entity.ActivityMarkdown;
import com.learnhub.activitymanagement.entity.enums.MarkdownType;
import com.learnhub.activitymanagement.repository.projection.MarkdownMetadataProjection;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ActivityMarkdownRepository extends JpaRepository<ActivityMarkdown, UUID> {

	@EntityGraph(attributePaths = "activity")
	Optional<ActivityMarkdown> findWithActivityById(UUID markdownId);

	List<ActivityMarkdown> findByActivityId(UUID activityId);

	List<ActivityMarkdown> findByActivityIdAndType(UUID activityId, MarkdownType type);

	@Query("SELECT DISTINCT am.activity.id FROM ActivityMarkdown am WHERE am.activity.id IN :ids AND am.type = com.learnhub.activitymanagement.entity.enums.MarkdownType.BOARD_IMAGE")
	Set<UUID> findActivityIdsWithBoardImage(@Param("ids") Collection<UUID> ids);

	/**
	 * Fetch markdown metadata (without the large {@code content} column) for a set
	 * of activities. Used for listings where content is not needed, to avoid
	 * loading every markdown's full TEXT content into memory.
	 */
	@Query("SELECT am.activity.id AS activityId, am.id AS id, am.type AS type, am.landscape AS landscape, "
			+ "am.createdAt AS createdAt, (am.content IS NOT NULL) AS hasContent "
			+ "FROM ActivityMarkdown am WHERE am.activity.id IN :activityIds")
	List<MarkdownMetadataProjection> findMetadataByActivityIdIn(@Param("activityIds") Collection<UUID> activityIds);
}
