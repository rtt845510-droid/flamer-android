# FLAMER 0.1 — conservative Russian corpus intake

## Status

This document defines a conservative candidate-selection process. It does **not** approve any dataset or individual work. No source text should be downloaded, copied into `data/raw/`, or used for training until its row-level record has passed review.

## Why the intake is conservative

A repository's "public domain" label may describe only one jurisdiction. Wikisource's Russian copyright guidance describes Russian-law status and notes separate rules for works published in other countries. Project Gutenberg likewise says its public-domain assessment is US-based and asks users outside the US to check local law. These labels are useful leads, not a worldwide commercial-training clearance.

For Romania/EU review, the starting points are:
- Romanian Law No. 8/1996, especially Articles 28–34 (economic term, anonymous works, co-authors, first lawful publication of a previously unpublished work, and term calculation from 1 January of the following year).
- Directive 2006/116/EC, including its rules on works originating outside the EU.
- Berne Convention Article 7(8), which describes comparison with the term in the country of origin, subject to the law of the country where protection is claimed.

This is an engineering intake policy, not a legal opinion. Any ambiguity means `pending`, not approved.

## Conservative first-pilot profile

For the first small pilot, prefer a work only when all of the following can be documented:

1. The source text is an original Russian-language work, not a translation.
2. The individual author and reliable death date are identified; for a deliberately conservative pilot, prioritize authors who died before 1927 (a 100-year buffer as of 2027).
3. The exact work was lawfully published during the author's lifetime, and the publication date and edition can be identified.
4. No co-author, anonymous/pseudonymous authorship, posthumous first publication, separately protected foreword, translation, commentary, illustrations, or modern editorial additions are included.
5. The source-country term and the term applicable in Romania/EU have been checked for that specific author/work. Do not infer this from a repository-wide label.
6. The digital source itself is suitable: use a verified public-domain facsimile and create our own plain-text transcription/OCR where practical. Do not ingest a modern scholarly edition, protected translation, editorial apparatus, or a transcription carrying separate terms without reviewing them.
7. The source's access terms do not prohibit the intended acquisition or use. Preserve the source URL, scan identifier, edition metadata, access date, and SHA-256.

The pre-1927 death-date threshold is a conservative screening preference, not a substitute for checking authorship, co-authors, publication history, source-country law, or the digital edition.

## Candidate repositories — leads only

- Russian Wikisource: useful for discovering individual works and reading its item-level copyright templates. Its Russian PD rules are based on Russian law; verify the country of origin and Romanian/EU term independently. A Wikisource transcription may also include contributor-licensed material; inspect the specific page and source scan.
- Wikimedia Commons: useful for locating facsimile scans with item-level licensing metadata. Check the exact file page, source edition, and any separate rights in the scan or added material.
- Internet Archive: useful for locating scans and bibliographic metadata, but hosting or download availability is not a license. Verify the underlying edition and the rights/terms of the specific item before use.
- Project Gutenberg: do not treat its catalog's US public-domain status as worldwide clearance. Its own license explicitly tells non-US users to check local law.

No repository above is pre-approved as a corpus source.

## Manifest requirements

Keep one row per independently reviewable work/edition. Record at least:

- stable source/work ID and exact title;
- author name, authority/bibliography source, birth/death dates;
- co-author and translator status;
- original language and whether the text is an original or translation;
- first publication date, edition used, publisher/place, and facsimile URL;
- country of origin and the legal basis for term expiry there;
- Romanian/EU term analysis and any applicable comparison-of-terms reasoning;
- exact file/page license and access terms;
- excluded material (forewords, notes, illustrations, modern annotations);
- access date, downloaded-file SHA-256, transcription/OCR method, and review notes;
- reviewer and approval date.

Keep `approval_status=pending` until every required field is supported by evidence. If a date, author, edition, or right is unclear, reject the item from the pilot rather than guessing.

## Processing rules after approval

1. Preserve an untouched copy of each approved source outside Git.
2. Generate a plain-text derivative only from the approved edition.
3. Remove page headers, footers, catalog boilerplate, and OCR garbage; do not silently modernize or rewrite the author's text.
4. Keep a mapping from every processed file back to its source row and SHA-256.
5. Deduplicate exact and near-duplicate texts.
6. Inspect samples manually in Russian before splitting.
7. Create deterministic train/validation splits by work, not by random chunks from the same book, to reduce leakage.
8. Keep raw/processed corpora and model artifacts out of Git.

## Primary references

- [Romanian Law No. 8/1996, WIPO Lex version amended through Law No. 69/2022](https://www.wipo.int/wipolex/en/law/neighboring_rights_romania)
- [EU Directive 2006/116/EC on copyright terms](https://eur-lex.europa.eu/eli/dir/2006/116/oj/eng)
- [WIPO summary of the Berne Convention](https://www.wipo.int/en/web/treaties/ip/berne/summary_berne)
- [Russian Wikisource copyright policy](https://ru.wikisource.org/wiki/Викитека:АП)
- [Wikisource Russian public-domain template and criteria](https://en.wikisource.org/wiki/Template:PD-Russia)
- [Project Gutenberg license and non-US warning](https://www.gutenberg.org/policy/license)

## Current decision

- Russian-PD remains a separate unapproved candidate; its broad curator statement and mixed OCR/language sample do not satisfy this intake by themselves.
- No replacement corpus has been approved.
- No files have been downloaded and no training has started.
- Next gate: build a shortlist of a few individual works with traceable author, death-date, first-publication, edition, and scan records; review each before download.
