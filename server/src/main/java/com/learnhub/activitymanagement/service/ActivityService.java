package com.learnhub.activitymanagement.service;

import com.learnhub.activitymanagement.dto.response.ActivitiesListResponse;
import com.learnhub.activitymanagement.dto.response.ActivityResponse;
import com.learnhub.activitymanagement.dto.response.DocumentResponse;
import com.learnhub.activitymanagement.dto.response.MarkdownResponse;
import com.learnhub.activitymanagement.entity.Activity;
import com.learnhub.activitymanagement.entity.ActivityMarkdown;
import com.learnhub.activitymanagement.entity.enums.*;
import com.learnhub.activitymanagement.repository.ActivityMarkdownRepository;
import com.learnhub.activitymanagement.repository.ActivityQueryResult;
import com.learnhub.activitymanagement.repository.ActivityRepository;
import com.learnhub.activitymanagement.repository.projection.MarkdownMetadataProjection;
import com.learnhub.documentmanagement.entity.PDFDocument;
import com.learnhub.documentmanagement.repository.PDFDocumentRepository;
import com.learnhub.documentmanagement.service.DocxCacheService;
import com.learnhub.documentmanagement.service.PDFService;
import com.learnhub.exception.ResourceNotFoundException;
import com.learnhub.service.SanitizationService;
import com.learnhub.usermanagement.entity.UserFavourites;
import com.learnhub.usermanagement.repository.UserFavouritesRepository;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ActivityService {

	private static final Logger logger = LoggerFactory.getLogger(ActivityService.class);

	@Autowired
	private ActivityRepository activityRepository;

	@Autowired
	private PDFDocumentRepository pdfDocumentRepository;

	@Autowired
	private PDFService pdfService;

	@Autowired
	private DocxCacheService docxCacheService;

	@Autowired
	private ActivityExtractionService extractionService;

	@Autowired
	private SanitizationService sanitizationService;

	@Autowired
	private ActivityMarkdownRepository activityMarkdownRepository;

	@Autowired
	private UserFavouritesRepository userFavouritesRepository;

	public record ThumbnailData(String mimeType, byte[] bytes) {
	}

	public long countActivitiesWithFilters(String name, Integer ageMin, Integer ageMax, Integer durationMin,
			Integer durationMax, List<String> formats, List<String> bloomLevels, String mentalLoad,
			String physicalEnergy, List<String> resourcesNeeded, List<String> topics) {
		return activityRepository.findPublishedActivitiesWithFilters(name, ageMin, ageMax, durationMin, durationMax,
				formats, bloomLevels, toSingleValueList(mentalLoad), toSingleValueList(physicalEnergy), resourcesNeeded,
				topics, 1, 0).total();
	}

	@Transactional(readOnly = true)
	public ActivitiesListResponse getActivitiesPage(String name, Integer ageMin, Integer ageMax, Integer durationMin,
			Integer durationMax, List<String> formats, List<String> bloomLevels, String mentalLoad,
			String physicalEnergy, List<String> resourcesNeeded, List<String> topics, Integer limit, Integer offset,
			boolean includeSourcePdf, UUID userId) {
		ActivityQueryResult page = activityRepository.findPublishedActivitiesWithFilters(name, ageMin, ageMax,
				durationMin, durationMax, formats, bloomLevels, toSingleValueList(mentalLoad),
				toSingleValueList(physicalEnergy), resourcesNeeded, topics, limit, offset);
		Set<UUID> favouritedActivityIds = findFavouritedActivityIds(userId, page.activities());
		List<UUID> activityIds = page.activities().stream().map(Activity::getId).collect(Collectors.toList());
		Set<UUID> boardImageActivityIds = activityIds.isEmpty()
				? Set.of()
				: activityMarkdownRepository.findActivityIdsWithBoardImage(activityIds);
		List<ActivityResponse> activities = page.activities().stream()
				.map(activity -> mapToSummaryResponse(activity, boardImageActivityIds, favouritedActivityIds))
				.collect(Collectors.toList());
		return new ActivitiesListResponse(page.total(), activities, defaultLimit(limit), defaultOffset(offset));
	}

	@Transactional(readOnly = true)
	public List<ActivityResponse> getActivitiesWithFilters(String name, Integer ageMin, Integer ageMax,
			Integer durationMin, Integer durationMax, List<String> formats, List<String> bloomLevels, String mentalLoad,
			String physicalEnergy, List<String> resourcesNeeded, List<String> topics, Integer limit, Integer offset) {
		return getActivitiesWithFilters(name, ageMin, ageMax, durationMin, durationMax, formats, bloomLevels,
				mentalLoad, physicalEnergy, resourcesNeeded, topics, limit, offset, false);
	}

	public List<ActivityResponse> getActivitiesWithFilters(String name, Integer ageMin, Integer ageMax,
			Integer durationMin, Integer durationMax, List<String> formats, List<String> bloomLevels, String mentalLoad,
			String physicalEnergy, List<String> resourcesNeeded, List<String> topics, Integer limit, Integer offset,
			boolean includeSourcePdf) {
		return getActivitiesWithFilters(name, ageMin, ageMax, durationMin, durationMax, formats, bloomLevels,
				mentalLoad, physicalEnergy, resourcesNeeded, topics, limit, offset, includeSourcePdf, null);
	}

	@Transactional(readOnly = true)
	public List<ActivityResponse> getActivitiesWithFilters(String name, Integer ageMin, Integer ageMax,
			Integer durationMin, Integer durationMax, List<String> formats, List<String> bloomLevels, String mentalLoad,
			String physicalEnergy, List<String> resourcesNeeded, List<String> topics, Integer limit, Integer offset,
			boolean includeSourcePdf, UUID userId) {
		ActivityQueryResult page = activityRepository.findPublishedActivitiesWithFilters(name, ageMin, ageMax,
				durationMin, durationMax, formats, bloomLevels, toSingleValueList(mentalLoad),
				toSingleValueList(physicalEnergy), resourcesNeeded, topics, limit, offset);
		Set<UUID> favouritedActivityIds = findFavouritedActivityIds(userId, page.activities());
		List<UUID> activityIds = page.activities().stream().map(Activity::getId).collect(Collectors.toList());
		Set<UUID> boardImageActivityIds = activityIds.isEmpty()
				? Set.of()
				: activityMarkdownRepository.findActivityIdsWithBoardImage(activityIds);
		return page.activities().stream()
				.map(activity -> mapToSummaryResponse(activity, boardImageActivityIds, favouritedActivityIds))
				.collect(Collectors.toList());
	}

	private Set<UUID> findFavouritedActivityIds(UUID userId, List<Activity> activities) {
		if (userId == null || activities.isEmpty()) {
			return Set.of();
		}

		List<UUID> activityIds = activities.stream().map(Activity::getId).filter(Objects::nonNull)
				.collect(Collectors.toList());
		if (activityIds.isEmpty()) {
			return Set.of();
		}

		return userFavouritesRepository.findByUserIdAndFavouriteTypeAndActivityIdIn(userId, "activity", activityIds)
				.stream().map(UserFavourites::getActivityId).filter(Objects::nonNull).collect(Collectors.toSet());
	}

	@Transactional(readOnly = true)
	public List<ActivityResponse> getActivitiesByIdList(List<UUID> ids, UUID userId) {
		if (ids == null || ids.isEmpty())
			return List.of();
		List<Activity> activities = activityRepository.findAllById(ids).stream()
				.filter(a -> a.getStatus() == ActivityStatus.PUBLISHED).collect(Collectors.toList());
		Map<UUID, Activity> activityMap = activities.stream().collect(Collectors.toMap(Activity::getId, a -> a));
		Set<UUID> favouritedIds = findFavouritedActivityIds(userId, activities);
		Set<UUID> boardImageActivityIds = ids.isEmpty()
				? Set.of()
				: activityMarkdownRepository.findActivityIdsWithBoardImage(ids);
		return ids.stream().map(activityMap::get).filter(Objects::nonNull)
				.map(a -> mapToSummaryResponse(a, boardImageActivityIds, favouritedIds)).collect(Collectors.toList());
	}

	public Set<UUID> findActivityIdsByNameFilter(List<UUID> activityIds, String name) {
		return findActivityIdsByFilters(activityIds, name, null, null, null, null, null, null, null, null, null, null);
	}

	public Set<UUID> findActivityIdsByFilters(List<UUID> activityIds, String name, Integer ageMin, Integer ageMax,
			Integer durationMin, Integer durationMax, List<String> formats, List<String> bloomLevels,
			List<String> mentalLoads, List<String> physicalEnergies, List<String> resourcesNeeded,
			List<String> topics) {
		if (activityIds == null || activityIds.isEmpty())
			return Set.of();
		return activityRepository
				.findPublishedActivityIdsByFilters(name, ageMin, ageMax, durationMin, durationMax, formats, bloomLevels,
						mentalLoads, physicalEnergies, resourcesNeeded, topics, activityIds)
				.stream().collect(Collectors.toSet());
	}

	private List<String> toSingleValueList(String value) {
		if (value == null || value.isEmpty()) {
			return List.of();
		}
		return List.of(value);
	}

	private EnergyLevel convertStringToEnergyLevel(String value) {
		switch (value.toLowerCase()) {
			case "low" :
				return EnergyLevel.LOW;
			case "medium" :
				return EnergyLevel.MEDIUM;
			case "high" :
				return EnergyLevel.HIGH;
			default :
				throw new IllegalArgumentException(
						"Invalid energy level: " + value + ". Must be 'low', 'medium', or 'high'");
		}
	}

	@Transactional(readOnly = true)
	public ActivityResponse getActivityById(UUID id) {
		return getActivityById(id, false);
	}

	@Transactional(readOnly = true)
	public ActivityResponse getActivityById(UUID id, boolean includeSourcePdf) {
		return getActivityById(id, includeSourcePdf, false);
	}

	@Transactional(readOnly = true)
	public ActivityResponse getActivityById(UUID id, boolean includeSourcePdf, boolean includeMarkdownContent) {
		return getActivityById(id, includeSourcePdf, includeMarkdownContent, null);
	}

	@Transactional(readOnly = true)
	public ActivityResponse getActivityById(UUID id, boolean includeSourcePdf, boolean includeMarkdownContent,
			UUID userId) {
		logger.debug("Fetching activity by id={}", id);
		Activity activity = activityRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Activity not found"));
		ActivityResponse response = mapToResponse(activity, includeSourcePdf, includeMarkdownContent);
		if (userId != null) {
			response.setFavourited(isActivityFavourited(userId, activity.getId()));
		}
		return response;
	}

	@Transactional(readOnly = true)
	public List<MarkdownResponse> getActivityMarkdowns(UUID id) {
		logger.debug("Fetching markdowns for activity id={}", id);
		Activity activity = activityRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Activity not found"));
		return mapLatestMarkdowns(activity, true);
	}

	private static final Pattern TAFELBILD_IMAGE_PATTERN = Pattern
			.compile("!\\[[^\\]]*\\]\\((data:image/(?:png|jpeg|jpg|gif|webp);base64,[A-Za-z0-9+/=\\r\\n]+)\\)");

	private String extractBoardImage(Activity activity) {
		return activity.getMarkdowns().stream()
				.filter(m -> m.getType() == MarkdownType.BOARD_IMAGE && m.getContent() != null).max(Comparator
						.comparing(ActivityMarkdown::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
				.map(m -> {
					Matcher matcher = TAFELBILD_IMAGE_PATTERN.matcher(m.getContent());
					return matcher.find() ? matcher.group(1).replaceAll("[\\r\\n]", "") : null;
				}).orElse(null);
	}

	private boolean hasBoardImage(Activity activity) {
		return activity.getMarkdowns().stream().anyMatch(m -> m.getType() == MarkdownType.BOARD_IMAGE
				&& m.getContent() != null && m.getContent().contains("data:image/"));
	}

	@Transactional(readOnly = true)
	public ThumbnailData getThumbnailData(UUID id) {
		Activity activity = activityRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Activity not found"));
		String dataUri = extractBoardImage(activity);
		if (dataUri == null)
			return null;
		int semicolonIdx = dataUri.indexOf(';');
		int commaIdx = dataUri.indexOf(',');
		if (semicolonIdx == -1 || commaIdx == -1)
			return null;
		String mimeType = dataUri.substring(5, semicolonIdx); // skip "data:"
		byte[] bytes = Base64.getDecoder().decode(dataUri.substring(commaIdx + 1));
		return new ThumbnailData(mimeType, bytes);
	}

	public ActivityResponse createActivity(Activity activity) {
		logger.debug("Saving new activity: name={}", activity.getName());
		sanitizeActivity(activity);
		Activity saved = activityRepository.save(activity);
		logger.debug("Activity saved with id={}", saved.getId());
		return mapToResponse(saved, false);
	}

	@Transactional
	public ActivityResponse updateActivity(UUID id, Activity activityUpdate) {
		Activity activity = activityRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Activity not found"));

		// Update fields
		activity.setName(activityUpdate.getName());
		activity.setDescription(activityUpdate.getDescription());
		activity.setSource(activityUpdate.getSource());
		activity.setAgeMin(activityUpdate.getAgeMin());
		activity.setAgeMax(activityUpdate.getAgeMax());
		activity.setFormat(activityUpdate.getFormat());
		activity.setBloomLevel(activityUpdate.getBloomLevel());
		activity.setDurationMinMinutes(activityUpdate.getDurationMinMinutes());
		activity.setDurationMaxMinutes(activityUpdate.getDurationMaxMinutes());
		activity.setMentalLoad(activityUpdate.getMentalLoad());
		activity.setPhysicalEnergy(activityUpdate.getPhysicalEnergy());
		activity.setPrepTimeMinutes(activityUpdate.getPrepTimeMinutes());
		activity.setCleanupTimeMinutes(activityUpdate.getCleanupTimeMinutes());
		activity.setResourcesNeeded(activityUpdate.getResourcesNeeded());
		activity.setTopics(activityUpdate.getTopics());

		// Update markdowns if provided
		for (MarkdownType type : MarkdownType.values()) {
			updateMarkdownByType(activity, activityUpdate, type);
		}

		sanitizeActivityMetadata(activity);
		Activity saved = activityRepository.save(activity);
		// Rendered documents embed the activity metadata, so cached DOCX files are
		// stale even when the markdown content itself did not change.
		docxCacheService.evictForActivity(id,
				saved.getMarkdowns().stream().map(ActivityMarkdown::getId).filter(Objects::nonNull).toList());
		return mapToResponse(saved, false);
	}

	private void updateMarkdownByType(Activity activity, Activity activityUpdate, MarkdownType type) {
		Optional<ActivityMarkdown> newMarkdown = activityUpdate.getMarkdowns().stream().filter(m -> m.getType() == type)
				.findFirst();
		if (newMarkdown.isPresent()) {
			String newContent = sanitizationService.sanitize(newMarkdown.get().getContent());
			boolean newLandscape = newMarkdown.get().isLandscape();
			Optional<ActivityMarkdown> existing = activity.getMarkdowns().stream().filter(m -> m.getType() == type)
					.findFirst();
			if (existing.isPresent()) {
				if (Objects.equals(existing.get().getContent(), newContent)
						&& existing.get().isLandscape() == newLandscape) {
					return;
				}
				existing.get().setContent(newContent);
				existing.get().setLandscape(newLandscape);
			} else {
				ActivityMarkdown md = new ActivityMarkdown();
				md.setActivity(activity);
				md.setType(type);
				md.setContent(newContent);
				md.setLandscape(newLandscape);
				md.setCreatedAt(LocalDateTime.now());
				activity.getMarkdowns().add(md);
			}
		}
	}

	private void sanitizeActivity(Activity activity) {
		if (activity == null) {
			return;
		}

		sanitizeActivityMetadata(activity);

		for (ActivityMarkdown markdown : activity.getMarkdowns()) {
			markdown.setContent(sanitizationService.sanitize(markdown.getContent()));
		}
	}

	private void sanitizeActivityMetadata(Activity activity) {
		if (activity == null) {
			return;
		}

		activity.setName(sanitizationService.sanitize(activity.getName()));
		activity.setDescription(sanitizationService.sanitize(activity.getDescription()));
		activity.setSource(sanitizationService.sanitize(activity.getSource()));
		activity.setResourcesNeeded(sanitizationService.sanitizeList(activity.getResourcesNeeded()));
		activity.setTopics(sanitizationService.sanitizeList(activity.getTopics()));
	}

	/**
	 * Update activity from a Map payload (used by the PUT endpoint). Re-uses
	 * createActivityFromMap to parse the request, then applies to the existing
	 * entity.
	 */
	@Transactional
	public ActivityResponse updateActivityFromMap(UUID id, Map<String, Object> request) {
		Activity activityUpdate = createActivityFromMap(request);
		return updateActivity(id, activityUpdate);
	}

	@Transactional
	public void deleteActivity(UUID id) {
		logger.debug("Deleting activity with id={}", id);
		activityRepository.findByIdWithDocuments(id)
				.ifPresent(activity -> pdfService.deleteDocumentFiles(activity.getDocuments()));
		List<UUID> markdownIds = activityRepository.findMarkdownIdsByActivityId(id);
		docxCacheService.evictForActivity(id, markdownIds);
		// Remove favourites referencing this activity first to avoid orphaned rows
		// (and FK violations) once the activity itself is gone.
		userFavouritesRepository.deleteByActivityId(id);
		activityRepository.deleteById(id);
	}

	public Activity createActivityFromMap(Map<String, Object> data) {
		Activity activity = new Activity();

		if (data.get("name") != null)
			activity.setName(data.get("name").toString());
		if (data.get("description") != null)
			activity.setDescription(data.get("description").toString());
		if (data.get("source") != null)
			activity.setSource(data.get("source").toString());

		if (data.get("ageMin") != null) {
			activity.setAgeMin(Integer.parseInt(data.get("ageMin").toString()));
		}
		if (data.get("ageMax") != null) {
			activity.setAgeMax(Integer.parseInt(data.get("ageMax").toString()));
		}

		if (data.get("format") != null) {
			activity.setFormat(ActivityFormat.fromValue(data.get("format").toString()));
		}
		if (data.get("bloomLevel") != null) {
			activity.setBloomLevel(BloomLevel.fromValue(data.get("bloomLevel").toString()));
		}

		if (data.get("durationMinMinutes") != null) {
			activity.setDurationMinMinutes(Integer.parseInt(data.get("durationMinMinutes").toString()));
		}
		if (data.get("durationMaxMinutes") != null) {
			activity.setDurationMaxMinutes(Integer.parseInt(data.get("durationMaxMinutes").toString()));
		}

		if (data.get("mentalLoad") != null) {
			activity.setMentalLoad(EnergyLevel.fromValue(data.get("mentalLoad").toString()));
		}
		if (data.get("physicalEnergy") != null) {
			activity.setPhysicalEnergy(EnergyLevel.fromValue(data.get("physicalEnergy").toString()));
		}

		if (data.get("prepTimeMinutes") != null) {
			activity.setPrepTimeMinutes(Integer.parseInt(data.get("prepTimeMinutes").toString()));
		}
		if (data.get("cleanupTimeMinutes") != null) {
			activity.setCleanupTimeMinutes(Integer.parseInt(data.get("cleanupTimeMinutes").toString()));
		}

		if (data.get("resourcesNeeded") != null) {
			activity.setResourcesNeeded((List<String>) data.get("resourcesNeeded"));
		}
		if (data.get("topics") != null) {
			activity.setTopics((List<String>) data.get("topics"));
		}

		if (data.get("documentId") != null) {
			try {
				UUID docId = UUID.fromString(data.get("documentId").toString());
				PDFDocument doc = pdfDocumentRepository.findById(docId).orElse(null);
				if (doc != null) {
					doc.setType(DocumentType.SOURCE_PDF);
					pdfDocumentRepository.save(doc);
					activity.getDocuments().add(doc);
				}
			} catch (IllegalArgumentException e) {
				throw new IllegalArgumentException("Invalid documentId format: must be a valid UUID");
			}
		}

		if (data.get("lessonPlanMarkdown") != null) {
			ActivityMarkdown actMd = new ActivityMarkdown();
			actMd.setActivity(activity);
			actMd.setType(MarkdownType.LESSON_PLAN);
			actMd.setContent(data.get("lessonPlanMarkdown").toString());
			actMd.setLandscape(true);
			actMd.setCreatedAt(LocalDateTime.now());
			activity.getMarkdowns().add(actMd);
		}

		if (data.get("coverSheetMarkdown") != null) {
			ActivityMarkdown coverSheetMd = new ActivityMarkdown();
			coverSheetMd.setActivity(activity);
			coverSheetMd.setType(MarkdownType.COVER_SHEET);
			coverSheetMd.setContent(data.get("coverSheetMarkdown").toString());
			coverSheetMd.setLandscape(false);
			coverSheetMd.setCreatedAt(LocalDateTime.now());
			activity.getMarkdowns().add(coverSheetMd);
		}

		if (data.get("backgroundKnowledgeMarkdown") != null) {
			ActivityMarkdown backgroundKnowledgeMd = new ActivityMarkdown();
			backgroundKnowledgeMd.setActivity(activity);
			backgroundKnowledgeMd.setType(MarkdownType.BACKGROUND_KNOWLEDGE);
			backgroundKnowledgeMd.setContent(data.get("backgroundKnowledgeMarkdown").toString());
			backgroundKnowledgeMd.setLandscape(false);
			backgroundKnowledgeMd.setCreatedAt(LocalDateTime.now());
			activity.getMarkdowns().add(backgroundKnowledgeMd);
		}

		if (data.get("boardImageMarkdown") != null) {
			ActivityMarkdown boardImageMd = new ActivityMarkdown();
			boardImageMd.setActivity(activity);
			boardImageMd.setType(MarkdownType.BOARD_IMAGE);
			boardImageMd.setContent(data.get("boardImageMarkdown").toString());
			boardImageMd.setLandscape(false);
			boardImageMd.setCreatedAt(LocalDateTime.now());
			activity.getMarkdowns().add(boardImageMd);
		}

		if (data.get("exerciseMarkdown") != null) {
			ActivityMarkdown exerciseMd = new ActivityMarkdown();
			exerciseMd.setActivity(activity);
			exerciseMd.setType(MarkdownType.EXERCISE);
			exerciseMd.setContent(data.get("exerciseMarkdown").toString());
			exerciseMd.setLandscape(false);
			exerciseMd.setCreatedAt(LocalDateTime.now());
			activity.getMarkdowns().add(exerciseMd);
		}

		if (data.get("exerciseSolutionMarkdown") != null) {
			ActivityMarkdown exerciseSolutionMd = new ActivityMarkdown();
			exerciseSolutionMd.setActivity(activity);
			exerciseSolutionMd.setType(MarkdownType.EXERCISE_SOLUTION);
			exerciseSolutionMd.setContent(data.get("exerciseSolutionMarkdown").toString());
			exerciseSolutionMd.setLandscape(false);
			exerciseSolutionMd.setCreatedAt(LocalDateTime.now());
			activity.getMarkdowns().add(exerciseSolutionMd);
		}

		return activity;
	}

	public ActivityResponse convertToResponse(Activity activity) {
		return convertToResponse(activity, false);
	}

	public ActivityResponse convertToResponse(Activity activity, boolean includeSourcePdf) {
		return mapToResponse(activity, includeSourcePdf, false);
	}

	public ActivityResponse convertToResponse(Activity activity, boolean includeSourcePdf,
			boolean includeMarkdownContent) {
		return mapToResponse(activity, includeSourcePdf, includeMarkdownContent);
	}

	private ActivityResponse mapToResponse(Activity activity, boolean includeSourcePdf) {
		return mapToResponse(activity, includeSourcePdf, false);
	}

	private ActivityResponse mapToResponse(Activity activity, boolean includeSourcePdf,
			boolean includeMarkdownContent) {
		ActivityResponse response = mapCommonFields(activity, includeSourcePdf);
		response.setMarkdowns(mapLatestMarkdowns(activity, includeMarkdownContent));
		if (hasBoardImage(activity)) {
			response.setThumbnailUrl("/api/activities/" + activity.getId() + "/thumbnail");
		}
		return response;
	}

	/**
	 * Map all response fields that do not require navigating the (potentially
	 * large) markdown collection. Callers set markdowns and the thumbnail URL
	 * separately, either from the entity graph or from a lightweight projection.
	 */
	private ActivityResponse mapCommonFields(Activity activity, boolean includeSourcePdf) {
		ActivityResponse response = new ActivityResponse();
		response.setId(activity.getId());
		response.setName(activity.getName());
		response.setDescription(activity.getDescription());
		response.setSource(activity.getSource());
		response.setAgeMin(activity.getAgeMin());
		response.setAgeMax(activity.getAgeMax());
		response.setFormat(activity.getFormat() != null ? activity.getFormat().getValue() : null);
		response.setBloomLevel(activity.getBloomLevel() != null ? activity.getBloomLevel().getValue() : null);
		response.setDurationMinMinutes(activity.getDurationMinMinutes());
		response.setDurationMaxMinutes(activity.getDurationMaxMinutes());
		response.setMentalLoad(activity.getMentalLoad() != null ? activity.getMentalLoad().getValue() : null);
		response.setPhysicalEnergy(
				activity.getPhysicalEnergy() != null ? activity.getPhysicalEnergy().getValue() : null);
		response.setPrepTimeMinutes(activity.getPrepTimeMinutes());
		response.setCleanupTimeMinutes(activity.getCleanupTimeMinutes());
		response.setResourcesNeeded(activity.getResourcesNeeded());
		response.setTopics(activity.getTopics());

		List<DocumentResponse> docResponses = activity.getDocuments().stream()
				.filter(document -> includeSourcePdf || document.getType() != DocumentType.SOURCE_PDF)
				.map(d -> new DocumentResponse(d.getId(), d.getFilename(), d.getFileSize(),
						d.getType() != null ? d.getType().getValue() : null))
				.collect(Collectors.toList());
		response.setDocuments(docResponses);

		response.setStatus(
				activity.getStatus() != null ? activity.getStatus().name() : ActivityStatus.PUBLISHED.name());
		response.setGenerationError(activity.getGenerationError());

		return response;
	}

	/**
	 * Map an activity for the drafts listing using markdown metadata from a
	 * projection instead of the entity's lazy {@code markdowns} collection. This
	 * avoids loading every markdown's full {@code content} (e.g. base64 board
	 * images) into memory, which could otherwise exhaust heap when many drafts
	 * exist.
	 */
	private ActivityResponse mapToDraftResponse(Activity activity, List<MarkdownMetadataProjection> markdowns) {
		ActivityResponse response = mapCommonFields(activity, true);
		response.setMarkdowns(mapLatestMarkdownMetadata(markdowns));
		boolean hasBoardImage = markdowns.stream()
				.anyMatch(m -> m.getType() == MarkdownType.BOARD_IMAGE && m.getHasContent());
		if (hasBoardImage) {
			response.setThumbnailUrl("/api/activities/" + activity.getId() + "/thumbnail");
		}
		return response;
	}

	private List<MarkdownResponse> mapLatestMarkdownMetadata(List<MarkdownMetadataProjection> markdowns) {
		Map<String, MarkdownMetadataProjection> latestByType = markdowns.stream().filter(m -> m.getType() != null)
				.sorted(Comparator.comparing(MarkdownMetadataProjection::getCreatedAt,
						Comparator.nullsLast(Comparator.naturalOrder())).reversed())
				.collect(Collectors.toMap(m -> m.getType().getValue(), m -> m, (existing, ignored) -> existing,
						LinkedHashMap::new));
		return latestByType.values().stream()
				.map(m -> new MarkdownResponse(m.getId(), m.getType().getValue(), null, m.isLandscape()))
				.collect(Collectors.toList());
	}

	private ActivityResponse mapToSummaryResponse(Activity activity, Set<UUID> boardImageActivityIds,
			Set<UUID> favouritedActivityIds) {
		ActivityResponse response = new ActivityResponse();
		response.setId(activity.getId());
		response.setName(activity.getName());
		response.setDescription(activity.getDescription());
		response.setSource(activity.getSource());
		response.setAgeMin(activity.getAgeMin());
		response.setAgeMax(activity.getAgeMax());
		response.setFormat(activity.getFormat() != null ? activity.getFormat().getValue() : null);
		response.setBloomLevel(activity.getBloomLevel() != null ? activity.getBloomLevel().getValue() : null);
		response.setDurationMinMinutes(activity.getDurationMinMinutes());
		response.setDurationMaxMinutes(activity.getDurationMaxMinutes());
		response.setMentalLoad(activity.getMentalLoad() != null ? activity.getMentalLoad().getValue() : null);
		response.setPhysicalEnergy(
				activity.getPhysicalEnergy() != null ? activity.getPhysicalEnergy().getValue() : null);
		response.setPrepTimeMinutes(activity.getPrepTimeMinutes());
		response.setCleanupTimeMinutes(activity.getCleanupTimeMinutes());
		response.setResourcesNeeded(activity.getResourcesNeeded());
		response.setTopics(activity.getTopics());
		if (boardImageActivityIds.contains(activity.getId())) {
			response.setThumbnailUrl("/api/activities/" + activity.getId() + "/thumbnail");
		}
		response.setStatus(
				activity.getStatus() != null ? activity.getStatus().name() : ActivityStatus.PUBLISHED.name());
		response.setGenerationError(activity.getGenerationError());
		response.setFavourited(favouritedActivityIds.contains(activity.getId()));
		return response;
	}

	private boolean isActivityFavourited(UUID userId, UUID activityId) {
		return userFavouritesRepository.existsByUserIdAndFavouriteTypeAndActivityId(userId, "activity", activityId);
	}

	private int defaultLimit(Integer limit) {
		return limit == null ? 10 : limit;
	}

	private int defaultOffset(Integer offset) {
		return offset == null ? 0 : Math.max(offset, 0);
	}

	private List<MarkdownResponse> mapLatestMarkdowns(Activity activity, boolean includeContent) {
		Map<String, ActivityMarkdown> latestMarkdownByType = activity.getMarkdowns().stream()
				.filter(m -> m.getType() != null)
				.sorted(Comparator
						.comparing(ActivityMarkdown::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
						.reversed())
				.collect(Collectors.toMap(m -> m.getType().getValue(), m -> m, (existing, ignored) -> existing,
						LinkedHashMap::new));
		return latestMarkdownByType.values().stream().map(m -> new MarkdownResponse(m.getId(), m.getType().getValue(),
				includeContent ? m.getContent() : null, m.isLandscape())).collect(Collectors.toList());
	}

	/**
	 * Extract metadata from a cached or persisted PDF. Delegates to
	 * {@link ActivityExtractionService}.
	 */
	public Map<String, Object> extractMetadataFromDocument(UUID documentIdOrCacheKey) {
		return extractionService.extractMetadataFromDocument(documentIdOrCacheKey);
	}

	/**
	 * Build recommendation criteria from request parameters
	 */
	public Map<String, Object> buildRecommendationCriteria(String name, Integer targetAge, List<String> format,
			List<String> bloomLevels, Integer targetDuration, List<String> availableResources,
			List<String> preferredTopics, List<String> priorityCategories) {
		Map<String, Object> criteria = new HashMap<>();
		if (name != null)
			criteria.put("name", name);
		if (targetAge != null)
			criteria.put("targetAge", targetAge);
		if (format != null)
			criteria.put("format", format);
		if (bloomLevels != null)
			criteria.put("bloomLevels", bloomLevels);
		if (targetDuration != null)
			criteria.put("targetDuration", targetDuration);
		if (availableResources != null)
			criteria.put("availableResources", availableResources);
		if (preferredTopics != null)
			criteria.put("preferredTopics", preferredTopics);
		if (priorityCategories != null)
			criteria.put("priorityCategories", priorityCategories);
		return criteria;
	}

	// ---- Draft / Publish workflow ----

	@Transactional(readOnly = true)
	public List<ActivityResponse> getDraftActivities() {
		List<Activity> drafts = activityRepository
				.findByStatusInOrderByCreatedAtDesc(List.of(ActivityStatus.PENDING, ActivityStatus.DRAFT));
		List<UUID> draftIds = drafts.stream().map(Activity::getId).collect(Collectors.toList());
		Map<UUID, List<MarkdownMetadataProjection>> markdownsByActivity = draftIds.isEmpty()
				? Map.of()
				: activityMarkdownRepository.findMetadataByActivityIdIn(draftIds).stream()
						.collect(Collectors.groupingBy(MarkdownMetadataProjection::getActivityId));
		return drafts.stream().map(a -> mapToDraftResponse(a, markdownsByActivity.getOrDefault(a.getId(), List.of())))
				.collect(Collectors.toList());
	}

	@Transactional
	public ActivityResponse publishActivity(UUID id) {
		Activity activity = activityRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Activity not found"));
		if (activity.getStatus() != ActivityStatus.DRAFT) {
			throw new IllegalStateException("Only DRAFT activities can be published");
		}
		activity.setStatus(ActivityStatus.PUBLISHED);
		return mapToResponse(activityRepository.save(activity), false);
	}

	@Transactional
	public void updateActivityWithMetadata(UUID id, Map<String, Object> extractedData) {
		Activity activity = activityRepository.findById(id).orElse(null);
		if (activity == null)
			return;

		if (extractedData.get("name") != null)
			activity.setName(extractedData.get("name").toString());
		if (extractedData.get("description") != null)
			activity.setDescription(extractedData.get("description").toString());
		if (extractedData.get("source") != null)
			activity.setSource(extractedData.get("source").toString());
		if (extractedData.get("ageMin") != null)
			activity.setAgeMin(Integer.parseInt(extractedData.get("ageMin").toString()));
		if (extractedData.get("ageMax") != null)
			activity.setAgeMax(Integer.parseInt(extractedData.get("ageMax").toString()));
		if (extractedData.get("format") != null) {
			try {
				activity.setFormat(ActivityFormat.fromValue(extractedData.get("format").toString()));
			} catch (Exception ignored) {
			}
		}
		if (extractedData.get("bloomLevel") != null) {
			try {
				activity.setBloomLevel(BloomLevel.fromValue(extractedData.get("bloomLevel").toString()));
			} catch (Exception ignored) {
			}
		}
		if (extractedData.get("durationMinMinutes") != null)
			activity.setDurationMinMinutes(Integer.parseInt(extractedData.get("durationMinMinutes").toString()));
		if (extractedData.get("durationMaxMinutes") != null)
			activity.setDurationMaxMinutes(Integer.parseInt(extractedData.get("durationMaxMinutes").toString()));
		if (extractedData.get("mentalLoad") != null) {
			try {
				activity.setMentalLoad(EnergyLevel.fromValue(extractedData.get("mentalLoad").toString()));
			} catch (Exception ignored) {
			}
		}
		if (extractedData.get("physicalEnergy") != null) {
			try {
				activity.setPhysicalEnergy(EnergyLevel.fromValue(extractedData.get("physicalEnergy").toString()));
			} catch (Exception ignored) {
			}
		}
		if (extractedData.get("prepTimeMinutes") != null)
			activity.setPrepTimeMinutes(Integer.parseInt(extractedData.get("prepTimeMinutes").toString()));
		if (extractedData.get("cleanupTimeMinutes") != null)
			activity.setCleanupTimeMinutes(Integer.parseInt(extractedData.get("cleanupTimeMinutes").toString()));
		if (extractedData.get("resourcesNeeded") instanceof List) {
			@SuppressWarnings("unchecked")
			List<String> r = (List<String>) extractedData.get("resourcesNeeded");
			activity.setResourcesNeeded(r);
		}
		if (extractedData.get("topics") instanceof List) {
			@SuppressWarnings("unchecked")
			List<String> t = (List<String>) extractedData.get("topics");
			activity.setTopics(t);
		}

		sanitizeActivityMetadata(activity);
		activityRepository.save(activity);
	}

	@Transactional
	public void addMarkdownsToActivity(UUID id, Map<String, String> markdownsByType) {
		Activity activity = activityRepository.findById(id).orElse(null);
		if (activity == null)
			return;

		Map<String, Boolean> landscapes = Map.of("cover_sheet", false, "lesson_plan", true, "background_knowledge",
				false, "board_image", false, "exercise", false, "exercise_solution", false);

		for (Map.Entry<String, String> entry : markdownsByType.entrySet()) {
			if (entry.getValue() == null)
				continue;
			try {
				MarkdownType type = MarkdownType.fromValue(entry.getKey());
				boolean landscape = Boolean.TRUE.equals(landscapes.get(entry.getKey()));
				String content = sanitizationService.sanitize(entry.getValue());
				Optional<ActivityMarkdown> existing = activity.getMarkdowns().stream().filter(m -> m.getType() == type)
						.findFirst();
				if (existing.isPresent()) {
					existing.get().setContent(content);
					existing.get().setLandscape(landscape);
				} else {
					ActivityMarkdown md = new ActivityMarkdown();
					md.setActivity(activity);
					md.setType(type);
					md.setContent(content);
					md.setLandscape(landscape);
					md.setCreatedAt(LocalDateTime.now());
					activity.getMarkdowns().add(md);
				}
			} catch (Exception ignored) {
			}
		}
		activityRepository.save(activity);
	}

	@Transactional
	public void setActivityStatus(UUID id, ActivityStatus status) {
		Activity activity = activityRepository.findById(id).orElse(null);
		if (activity == null)
			return;
		activity.setStatus(status);
		activityRepository.save(activity);
	}

	@Transactional
	public void setActivityGenerationError(UUID id, String error) {
		Activity activity = activityRepository.findById(id).orElse(null);
		if (activity == null)
			return;
		activity.setGenerationError(error);
		activityRepository.save(activity);
	}

	/**
	 * Extract and validate breaks for lesson plan
	 */
	public List<Map<String, Object>> processLessonPlanBreaks(List<Map<String, Object>> activities,
			List<Map<String, Object>> breaks) {
		// Extract breaks from request or from activities
		List<Map<String, Object>> processedBreaks = breaks;
		if (processedBreaks == null) {
			processedBreaks = new java.util.ArrayList<>();
			// Extract breaks from activities' break_after field
			for (int i = 0; i < activities.size() - 1; i++) {
				Map<String, Object> activity = activities.get(i);
				if (activity.get("breakAfter") != null) {
					processedBreaks.add((Map<String, Object>) activity.get("breakAfter"));
				}
			}
		}

		// SAFEGUARD: Maximum (n-1) breaks for n activities
		int maxBreaks = Math.max(activities.size() - 1, 0);
		if (processedBreaks.size() > maxBreaks) {
			processedBreaks = processedBreaks.subList(0, maxBreaks);
		}

		return processedBreaks;
	}
}
