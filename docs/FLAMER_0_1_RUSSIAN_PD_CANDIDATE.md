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
