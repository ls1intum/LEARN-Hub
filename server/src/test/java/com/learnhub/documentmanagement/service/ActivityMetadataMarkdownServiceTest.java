package com.learnhub.documentmanagement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.learnhub.activitymanagement.entity.enums.MarkdownType;
import com.learnhub.documentmanagement.service.ActivityMetadataMarkdownService.ActivityMetadata;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ActivityMetadataMarkdownServiceTest {

	private final ActivityMetadataMarkdownService service = new ActivityMetadataMarkdownService();

	private final ActivityMetadata metadata = new ActivityMetadata("Binäre Armbänder",
			"Die Kinder codieren ihre Initialen\nals Perlenarmband.", 8, 10, 30, 45, "unplugged", "apply", "medium",
			"low", List.of("handouts", "stationery"), List.of("patterns"));

	@Test
	void replacesOverviewSectionOfCoverSheet() {
		String markdown = """
				# Unterrichtsstunde - Binäre Armbänder

				## Überblick

				- Dauer: 90 Minuten
				- Alter: 12 Jahre
				- Schwierigkeitsgrad: mittel

				Alte Beschreibung.

				## Schlüsselkompetenzen

				- Kompetenz 1
				""";

		String result = service.apply(markdown, MarkdownType.COVER_SHEET, metadata);

		assertEquals("""
				# Unterrichtsstunde - Binäre Armbänder

				## Überblick

				- Alter: 8–10 Jahre
				- Dauer: 30–45 Minuten
				- Format: Unplugged
				- Benötigte Materialien: Arbeitsblätter, Schreibwaren
				- Themen: Muster
				- Bloom-Stufe: Anwenden
				- Kognitive Belastung: Mittel
				- Körperliche Aktivität: Niedrig

				Die Kinder codieren ihre Initialen als Perlenarmband.

				## Schlüsselkompetenzen

				- Kompetenz 1
				""", result);
	}

	@Test
	void insertsOverviewSectionWhenMissing() {
		String markdown = "# Unterrichtsstunde - Test\n\n## Schlüsselkompetenzen\n\n- A\n";

		String result = service.apply(markdown, MarkdownType.COVER_SHEET, metadata);

		assertTrue(result.startsWith("# Unterrichtsstunde - Test\n\n## Überblick\n\n- Alter: 8–10 Jahre\n"));
		assertTrue(result.contains("Perlenarmband.\n\n## Schlüsselkompetenzen"));
	}

	@Test
	void replacesHeaderBlockOfLessonPlan() {
		String markdown = """
				# Artikulationsschema

				**Thema:** Alt
				**Klassenstufe:** k.A.
				**Dauer:** 90

				| Zeit | Phase |
				|------|-------|
				| 5 min | (+) Lernatmosphäre schaffen |
				""";

		String result = service.apply(markdown, MarkdownType.LESSON_PLAN, metadata);

		assertEquals("""
				# Artikulationsschema

				**Titel:** Binäre Armbänder; **Alter:** 8–10 Jahre; **Dauer:** 30–45 Minuten

				| Zeit | Phase |
				|------|-------|
				| 5 min | (+) Lernatmosphäre schaffen |
				""", result);
	}

	@Test
	void collapsesEqualRangesAndSkipsMissingValues() {
		ActivityMetadata sparse = ActivityMetadata.from(Map.of("name", "X", "ageMin", 9, "ageMax", 9,
				"durationMinMinutes", 20.0, "resourcesNeeded", List.of()));

		String result = service.apply("# Unterrichtsstunde - X\n\n## Überblick\n", MarkdownType.COVER_SHEET, sparse);

		assertEquals("# Unterrichtsstunde - X\n\n## Überblick\n\n- Alter: 9 Jahre\n- Dauer: 20 Minuten", result);
		assertFalse(result.contains("Materialien"));
	}

	@Test
	void leavesOtherTypesAndMissingMetadataUntouched() {
		String markdown = "# Hintergrundwissen\n\n## Überblick\n\nText";

		assertEquals(markdown, service.apply(markdown, MarkdownType.BACKGROUND_KNOWLEDGE, metadata));
		assertEquals(markdown, service.apply(markdown, MarkdownType.COVER_SHEET, null));
	}
}
