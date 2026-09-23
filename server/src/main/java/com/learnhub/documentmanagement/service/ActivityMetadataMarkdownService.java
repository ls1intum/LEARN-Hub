package com.learnhub.documentmanagement.service;

import com.learnhub.activitymanagement.dto.response.ActivityResponse;
import com.learnhub.activitymanagement.entity.Activity;
import com.learnhub.activitymanagement.entity.enums.MarkdownType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Injects the current activity metadata into generated markdown right before it
 * is rendered, so the framework data shown in documents (age, duration,
 * resources, ...) always reflects the activity metadata rather than the values
 * the LLM wrote at generation time.
 *
 * <ul>
 * <li>Deckblatt: the {@code ## Überblick} section is replaced by a metadata
 * bullet list followed by the activity description.</li>
 * <li>Artikulationsschema: the block between the {@code # Artikulationsschema}
 * title and the table is replaced by a single line with title, age span and
 * duration.</li>
 * </ul>
 */
@Service
public class ActivityMetadataMarkdownService {

	private static final Pattern H1_PATTERN = Pattern.compile("^#\\s+\\S.*$");
	private static final Pattern SECTION_BOUNDARY_PATTERN = Pattern.compile("^#{1,2}\\s+\\S.*$");
	private static final Pattern ANY_HEADING_PATTERN = Pattern.compile("^#{1,6}\\s+\\S.*$");
	private static final Pattern OVERVIEW_HEADING_PATTERN = Pattern.compile("^##\\s+(Ü|Ue|U)berblick\\s*:?\\s*$",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	private static final Pattern LESSON_PLAN_TITLE_PATTERN = Pattern.compile("^#\\s+Artikulationsschema\\b.*$",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern TABLE_LINE_PATTERN = Pattern.compile("^\\s*\\|.*$");
	private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");

	private static final Map<String, String> FORMAT_LABELS = Map.of("unplugged", "Unplugged", "digital", "Digital",
			"hybrid", "Hybrid");
	private static final Map<String, String> BLOOM_LEVEL_LABELS = Map.of("remember", "Erinnern", "understand",
			"Verstehen", "apply", "Anwenden", "analyze", "Analysieren", "evaluate", "Bewerten", "create", "Erschaffen");
	private static final Map<String, String> ENERGY_LABELS = Map.of("low", "Niedrig", "medium", "Mittel", "high",
			"Hoch");
	private static final Map<String, String> RESOURCE_LABELS = Map.of("computers", "Computer", "tablets", "Tablets",
			"handouts", "Arbeitsblätter", "blocks", "Bausteine", "electronics", "Elektronik", "stationery",
			"Schreibwaren");
	private static final Map<String, String> TOPIC_LABELS = Map.of("decomposition", "Dekomposition", "patterns",
			"Muster", "abstraction", "Abstraktion", "algorithms", "Algorithmen");

	/**
	 * Activity metadata relevant for document rendering. Categorical values use the
	 * raw (English) enum values, e.g. {@code "unplugged"}.
	 */
	public record ActivityMetadata(String name, String description, Integer ageMin, Integer ageMax,
			Integer durationMinMinutes, Integer durationMaxMinutes, String format, String bloomLevel, String mentalLoad,
			String physicalEnergy, List<String> resourcesNeeded, List<String> topics) {

		public static ActivityMetadata from(Activity activity) {
			if (activity == null) {
				return null;
			}
			return new ActivityMetadata(activity.getName(), activity.getDescription(), activity.getAgeMin(),
					activity.getAgeMax(), activity.getDurationMinMinutes(), activity.getDurationMaxMinutes(),
					activity.getFormat() != null ? activity.getFormat().getValue() : null,
					activity.getBloomLevel() != null ? activity.getBloomLevel().getValue() : null,
					activity.getMentalLoad() != null ? activity.getMentalLoad().getValue() : null,
					activity.getPhysicalEnergy() != null ? activity.getPhysicalEnergy().getValue() : null,
					activity.getResourcesNeeded(), activity.getTopics());
		}

		public static ActivityMetadata from(ActivityResponse activity) {
			if (activity == null) {
				return null;
			}
			return new ActivityMetadata(activity.getName(), activity.getDescription(), activity.getAgeMin(),
					activity.getAgeMax(), activity.getDurationMinMinutes(), activity.getDurationMaxMinutes(),
					activity.getFormat(), activity.getBloomLevel(), activity.getMentalLoad(),
					activity.getPhysicalEnergy(), activity.getResourcesNeeded(), activity.getTopics());
		}

		public static ActivityMetadata from(Map<String, Object> metadata) {
			if (metadata == null || metadata.isEmpty()) {
				return null;
			}
			return new ActivityMetadata(asString(metadata.get("name")), asString(metadata.get("description")),
					asInteger(metadata.get("ageMin")), asInteger(metadata.get("ageMax")),
					asInteger(metadata.get("durationMinMinutes")), asInteger(metadata.get("durationMaxMinutes")),
					asString(metadata.get("format")), asString(metadata.get("bloomLevel")),
					asString(metadata.get("mentalLoad")), asString(metadata.get("physicalEnergy")),
					asStringList(metadata.get("resourcesNeeded")), asStringList(metadata.get("topics")));
		}
	}

	/**
	 * Replace the metadata parts of the given markdown with the activity metadata.
	 * Markdown types without metadata parts are returned unchanged.
	 */
	public String apply(String markdown, MarkdownType type, ActivityMetadata metadata) {
		if (markdown == null || markdown.isBlank() || type == null || metadata == null) {
			return markdown;
		}
		return switch (type) {
			case COVER_SHEET -> replaceOverviewSection(markdown, metadata);
			case LESSON_PLAN -> replaceLessonPlanHeader(markdown, metadata);
			default -> markdown;
		};
	}

	private String replaceOverviewSection(String markdown, ActivityMetadata metadata) {
		List<String> lines = splitLines(markdown);
		List<String> block = new ArrayList<>(buildOverviewLines(metadata));
		if (block.isEmpty()) {
			return markdown;
		}

		int headingIndex = indexOf(lines, OVERVIEW_HEADING_PATTERN, 0);
		if (headingIndex < 0) {
			// No Überblick section yet: add one right after the document title.
			int titleIndex = indexOf(lines, H1_PATTERN, 0);
			block.addAll(0, List.of("## Überblick", ""));
			return replaceRange(lines, titleIndex + 1, titleIndex + 1, block);
		}

		int end = indexOf(lines, SECTION_BOUNDARY_PATTERN, headingIndex + 1);
		return replaceRange(lines, headingIndex + 1, end < 0 ? lines.size() : end, block);
	}

	private String replaceLessonPlanHeader(String markdown, ActivityMetadata metadata) {
		List<String> lines = splitLines(markdown);
		int titleIndex = indexOf(lines, LESSON_PLAN_TITLE_PATTERN, 0);
		List<String> block = buildLessonPlanLines(metadata);
		if (titleIndex < 0 || block.isEmpty()) {
			return markdown;
		}

		int end = lines.size();
		for (int i = titleIndex + 1; i < lines.size(); i++) {
			String line = lines.get(i);
			if (TABLE_LINE_PATTERN.matcher(line).matches() || ANY_HEADING_PATTERN.matcher(line).matches()) {
				end = i;
				break;
			}
		}
		return replaceRange(lines, titleIndex + 1, end, block);
	}

	private List<String> buildOverviewLines(ActivityMetadata metadata) {
		List<String> bullets = new ArrayList<>();
		addBullet(bullets, "Alter", formatRange(metadata.ageMin(), metadata.ageMax(), "Jahre"));
		addBullet(bullets, "Dauer",
				formatRange(metadata.durationMinMinutes(), metadata.durationMaxMinutes(), "Minuten"));
		addBullet(bullets, "Format", label(FORMAT_LABELS, metadata.format()));
		addBullet(bullets, "Benötigte Materialien", joinLabels(RESOURCE_LABELS, metadata.resourcesNeeded()));
		addBullet(bullets, "Themen", joinLabels(TOPIC_LABELS, metadata.topics()));
		addBullet(bullets, "Bloom-Stufe", label(BLOOM_LEVEL_LABELS, metadata.bloomLevel()));
		addBullet(bullets, "Kognitive Belastung", label(ENERGY_LABELS, metadata.mentalLoad()));
		addBullet(bullets, "Körperliche Aktivität", label(ENERGY_LABELS, metadata.physicalEnergy()));

		List<String> block = new ArrayList<>(bullets);
		String description = singleLine(metadata.description());
		if (description != null) {
			if (!block.isEmpty()) {
				block.add("");
			}
			block.add(description);
		}
		return block;
	}

	private List<String> buildLessonPlanLines(ActivityMetadata metadata) {
		List<String> parts = new ArrayList<>();
		addInlineField(parts, "Titel", singleLine(metadata.name()));
		addInlineField(parts, "Alter", formatRange(metadata.ageMin(), metadata.ageMax(), "Jahre"));
		addInlineField(parts, "Dauer",
				formatRange(metadata.durationMinMinutes(), metadata.durationMaxMinutes(), "Minuten"));
		return parts.isEmpty() ? List.of() : List.of(String.join("; ", parts));
	}

	private void addInlineField(List<String> parts, String label, String value) {
		if (value != null && !value.isBlank()) {
			parts.add("**" + label + ":** " + value);
		}
	}

	private void addBullet(List<String> bullets, String label, String value) {
		if (value == null || value.isBlank()) {
			return;
		}
		bullets.add("- " + label + ": " + value);
	}

	/**
	 * Replace {@code lines[from, to)} with the block, surrounded by exactly one
	 * blank line on each side.
	 */
	private String replaceRange(List<String> lines, int from, int to, List<String> block) {
		List<String> result = new ArrayList<>(lines.subList(0, from));
		while (!result.isEmpty() && result.get(result.size() - 1).isBlank()) {
			result.remove(result.size() - 1);
		}
		if (!result.isEmpty()) {
			result.add("");
		}
		result.addAll(block);

		List<String> rest = new ArrayList<>(lines.subList(to, lines.size()));
		while (!rest.isEmpty() && rest.get(0).isBlank()) {
			rest.remove(0);
		}
		if (!rest.isEmpty()) {
			result.add("");
			result.addAll(rest);
		}
		return String.join("\n", result);
	}

	private static List<String> splitLines(String markdown) {
		return new ArrayList<>(Arrays.asList(markdown.replace("\r\n", "\n").split("\n", -1)));
	}

	private static int indexOf(List<String> lines, Pattern pattern, int start) {
		for (int i = start; i < lines.size(); i++) {
			if (pattern.matcher(lines.get(i).strip()).matches()) {
				return i;
			}
		}
		return -1;
	}

	private static String formatRange(Integer min, Integer max, String unit) {
		if (min == null && max == null) {
			return null;
		}
		if (min == null || max == null || min.equals(max)) {
			return Objects.requireNonNullElse(min, max) + " " + unit;
		}
		return min + "–" + max + " " + unit;
	}

	private static String label(Map<String, String> labels, String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return labels.getOrDefault(value.trim().toLowerCase(), value.trim());
	}

	private static String joinLabels(Map<String, String> labels, List<String> values) {
		if (values == null || values.isEmpty()) {
			return null;
		}
		List<String> rendered = values.stream().map(value -> label(labels, value)).filter(Objects::nonNull).toList();
		return rendered.isEmpty() ? null : String.join(", ", rendered);
	}

	private static String singleLine(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return WHITESPACE_PATTERN.matcher(value.trim()).replaceAll(" ");
	}

	private static String asString(Object value) {
		return value == null ? null : value.toString();
	}

	private static Integer asInteger(Object value) {
		if (value instanceof Number number) {
			return number.intValue();
		}
		if (value instanceof String text && !text.isBlank()) {
			try {
				return (int) Double.parseDouble(text.trim());
			} catch (NumberFormatException e) {
				return null;
			}
		}
		return null;
	}

	private static List<String> asStringList(Object value) {
		if (value instanceof List<?> list) {
			return list.stream().filter(Objects::nonNull).map(Object::toString).toList();
		}
		return null;
	}
}
