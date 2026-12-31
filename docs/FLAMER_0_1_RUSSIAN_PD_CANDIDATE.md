# FLAMER 0.1 — Russian-PD candidate assessment

## Decision

**Candidate for a small, controlled pilot only. Not approved for ingestion yet.**

Dataset: [PleIAs/Russian-PD](https://huggingface.co/datasets/PleIAs/Russian-PD)

The dataset card states:
- 8,525 titles and approximately 995,163,165 words;
- source material recovered from Internet Archive;
- for its March 2024 curation, titles published before 1884 were retained to limit rights verification;
- the curator describes the collection as public domain in all regions and says it may be used for LLM training and republished without restriction.

These are the dataset curator's statements, not an independent legal opinion or a guarantee about every underlying item. Preserve the dataset card and source provenance with any future dataset version.

## Technical assessment

- The hosted repository is approximately 8.57 GB and contains nine Parquet files. Do not download the full collection for the first smoke test.
- The current FLAMER 0.1 `prepare_corpus.py` pipeline accepts plain-text `.txt` files, not Parquet. A controlled Parquet-to-text extraction step is required before this dataset can enter the existing pipeline.
- The dataset card warns that the text was transcribed using OCR and may contain recognition errors, page headers, page numbers, tables, and multi-column layout artifacts.
- The dataset includes historical multilingual/foreign-language works and metadata. A Russian-only pilot must measure language share and exclude non-Russian or unusable records rather than assuming every row is Russian.
- The Hugging Face page currently reports a missing/empty YAML metadata warning. This is not proof of a rights problem, but it reinforces the need to preserve the card, revision, and provenance.

## Rights and provenance gate

Before setting `approval_status=approved`:
1. Review the dataset card and repository terms at the exact revision to be downloaded.
2. Independently sample underlying works and verify author/death/publication details and public-domain status for relevant jurisdictions, including the jurisdictions where FLAMER will be developed and distributed.
3. Check whether Internet Archive source scans introduce any separate restrictions or notices; record source identifiers and the dataset's selection criteria.
4. Confirm the intended use covers pretraining, preprocessing, derived token sequences, and commercial distribution of FLAMER if that remains a product goal.
5. Keep attribution/provenance metadata even if the underlying works are public domain.
6. Record the exact revision, downloaded file hashes, selected row identifiers, and review notes.

Until then, the candidate CSV row remains `pending`. Do not train on it or describe it as legally cleared.

## Recommended pilot

After the rights gate is completed, select a small sample from one Parquet shard, not all 8.57 GB. Build a deterministic extraction script that:
- reads only selected rows;
- filters to Russian-language content using a documented heuristic and manual spot checks;
- removes OCR boilerplate, page furniture, duplicate passages, and personal data;
- preserves a source-ID-to-output-file mapping;
- exports UTF-8 `.txt` files compatible with the current corpus preparation script;
- logs row counts, rejected rows, character/token counts, and source hashes.

Then run the existing two-step smoke test. Do not lower model context or change architecture merely to make a tiny corpus pass. Do not connect the resulting checkpoint to production.

## Current outcome

- Candidate identified: yes.
- Curator's training/public-domain claim found: yes.
- Independent item-level rights review: not done.
- Data downloaded: no.
- Dataset approved: no.
- Training run: no.
- Paid compute/API: not used or authorized.

## References

- Dataset card: https://huggingface.co/datasets/PleIAs/Russian-PD
- Dataset files: https://huggingface.co/datasets/PleIAs/Russian-PD/tree/main


## Initial public-preview audit (31 December 2026)

The Hugging Face dataset viewer exposes fields `identifier`, `creator`, `title`, `publication_date`, `word_count`, and `text`. A manual look at the first visible records confirms that the collection is not uniformly Russian:
- Johannes Hevelius, publication date 1685 — historical non-Russian/Latin material.
- Giano Teseo Casopero, publication date 1535 — non-Russian material.
- Ivanov, `Russkii Dekameron 1831-go goda`, publication date 1836 — Russian-language candidate.
- Gavriil Derzhavin, collected works, publication date 1833 — Russian-language candidate, but the preview shows substantial OCR corruption.
- Fedor Martens, publication date 1874, creator metadata includes 1845–1909 — this sample illustrates why publication year alone is not the rights test; the author's death date matters.

This is a small preview sample, not a statistically representative audit. The viewer's creator field is inconsistent: some records contain birth/death dates and others do not. No per-work rights evidence is supplied as a structured field in the preview.

## Romania / EU legal checks (engineering risk assessment, not legal advice)

The current WIPO Lex Romanian law page is amended through Law No. 69/2022. It states:
- ordinary economic copyright generally lasts for the author's life plus 70 years;
- joint works run from the death of the last surviving co-author;
- anonymous/pseudonymous works have a separate term;
- a person who first lawfully discloses a previously unpublished work after copyright expiry may receive a new 25-year term.

Therefore, the dataset's publication-before-1884 cutoff is a useful curation heuristic, but it does not by itself prove public-domain status in Romania/EU. We must also consider authorship, co-authors, anonymous works, later first publication of previously unpublished material, translations, annotations, and editorial additions.

Romanian Law No. 8/1996, Article 36^2, also implements a text-and-data-mining exception for lawfully accessible protected works, subject to the rightsholder not expressly reserving the use in an appropriate manner (including machine-readable reservations online). This is not a blanket public-domain declaration or a substitute for checking lawful access, reservations, source terms, and the intended use.

The Hugging Face dataset card makes a broad claim that the collection is public domain in all regions and may be used for LLM training and republished without restriction. That is a positive signal from the curator, but it is not accompanied in the repository viewer by a standard machine-readable license field; the viewer displays a missing/empty YAML metadata warning. Obtain the curator's written clarification or preserve an explicit revision-specific permission statement before commercial use.

## Updated decision

**Status remains: pending / not approved.**

Reasons:
1. Preview records demonstrate mixed-language content; Russian-only selection is required.
2. OCR quality is uneven and will need filtering.
3. Creator metadata is not consistently sufficient to verify author-life terms.
4. The pre-1884 rule is not a complete rights test under Romanian/EU rules.
5. The dataset card's all-regions public-domain statement should be preserved and clarified for the exact revision and intended commercial use.

Do not download the full corpus, ingest any rows, or mark the manifest approved yet. A next safe step is a curator clarification request and a metadata-only audit plan; any pilot extraction should wait for the rights gate.

- Romanian Copyright Law No. 8/1996, amended through Law No. 69/2022 (WIPO Lex): https://www.wipo.int/wipolex/en/law/neighboring_rights_romania
- EU Copyright Term Directive 2006/116/EC: https://eur-lex.europa.eu/eli/dir/2006/116/oj/eng
- EU DSM Directive 2019/790 (including text-and-data-mining provisions): https://eur-lex.europa.eu/eli/dir/2019/790/oj/eng
