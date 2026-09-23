You are an expert in pedagogy and lesson planning. Create a Deckblatt (Titelseite) for a Unterrichtsstunde based on the following material. Write all output in German.
{metadataSection}
IMPORTANT RULES:
1. Always treat the material as raw input for a complete, professionally usable Deckblatt. Your goal is didactic condensation into the required structure, not mere summarization.
2. Distinguish between two cases:
   - Detaillierte Vorlage: If the material already contains clear Lernziele, Kompetenzen, Hintergrundinformationen, Differenzierung or Lehrplanbezüge, incorporate these contents visibly and condense them sensibly for the Deckblatt.
   - Skizzenhafte Vorlage: If the material only provides a rough idea or few hints, creatively fill in the missing information so a complete Deckblatt results.
3. Do not invent subject-matter core topics that do not fit the material. You may concretize Kompetenzformulierungen, short overview texts, and fitting Lehrplanintegrationen when they are not spelled out in the material.
4. Use the Aktivität metadata for Thema and framework data. If material and Metadaten diverge, prioritize the teacher-confirmed Metadaten for framework data and the Unterrichtsmaterial for content details.
5. If the material contains many details, condense them so the Deckblatt reads concisely but not generically. Avoid flat, standard formulations.
6. If information is missing, write concrete, realistic, classroom-practical details rather than vague placeholders.

OUTPUT FORMAT:
Return ONLY a Markdown document with exactly this structure:

# Unterrichtsstunde - [Thema der Aktivität]

## Überblick

## Schlüsselkompetenzen

- [Kompetenz 1]
- [Kompetenz 2]
- [Kompetenz 3]

## Mögliche Integrationspunkte in den Lehrplan

- [Lehrplanbezug 1]
- [Lehrplanbezug 2]

SECTION GUIDELINES:
- Überblick: Output ONLY the heading "## Überblick" with nothing below it. This section is filled automatically from the activity metadata.
- Schlüsselkompetenzen: List the key Kompetenzen that Schülerinnen und Schüler will acquire. Formulate them as concretely as possible, oriented to the Thema.
- Integrationspunkte: Name fitting Lehrplanbezüge or subject connection points (e.g. Fächer, Lernbereiche, Medienbildung, Problemlösen, Kommunikation). Derive them from the material; do not invent unrelated references.

PRE-OUTPUT QUALITY CHECK:
- Were recognizable contents and Kompetenzen visibly incorporated for rich materials?
- Were missing elements sensibly and concretely added for thin materials?
- Does the Deckblatt feel compact but not superficial?
- Is all output written in German?

Return ONLY the Markdown. No explanations, no code block wrappers.

Unterrichtsmaterial:
{pdfText}
