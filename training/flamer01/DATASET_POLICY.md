# FLAMER 0.1 dataset policy

This file is a gate, not a claim that any corpus has already been approved.

## Allowed only after review

- Public-domain material where the public-domain status is documented for the relevant jurisdiction.
- CC0 material.
- CC BY material when attribution can be preserved in the dataset records and any required notices.
- Other material only when the exact license and intended model-training use have been checked and documented.

## Do not ingest

- Private messages, personal chats, user memories, Supabase exports, support tickets, credentials, or private repositories.
- Personal data or sensitive personal information. Do not assume that removing names makes a dataset anonymous.
- Material copied from websites merely because it is publicly viewable. Public access is not a training license.
- Content with unclear provenance or unclear rights.
- CC BY-NC or other non-commercial-only material for a project that may be commercial.
- CC BY-ND or other no-derivatives material unless qualified legal review confirms the intended use is permitted.
- Scraped content where the site's terms, robots guidance, API terms, or applicable law prohibit the planned collection or use.

## Required record for every source

Add one row to `dataset_sources.template.csv` (copy it to `dataset_sources.csv` for a real dataset version). Record the exact source, creator, license and license URL, date accessed, language, redistribution/commercial/derivative permissions, attribution, and SHA-256 of the downloaded archive or source file.

A source is **not approved** just because its license field is filled in. Review the license text and any dataset-specific terms, confirm that model training and the intended distribution are covered, and set `approval_status` to `approved` only after that review. If uncertain, leave it `pending` and do not use it.

## Dataset handling

1. Keep original downloads in a private local `data/raw/` directory. Do not commit raw text, archives, or checkpoints.
2. Keep a copy of the manifest with each dataset version.
3. Preserve attribution and license notices required by each source.
4. Remove duplicates and exclude personal/sensitive data before tokenization.
5. Keep a source-to-file mapping so every processed source can be traced back to its manifest row.
6. Make deterministic train/validation/test splits. Do not tune on the test split.
7. Record dataset version, source hashes, preprocessing version, tokenizer version, config, and checkpoint hash.

## Important limitation

This policy is an engineering checklist, not legal advice. License compatibility can depend on jurisdiction, source terms, model distribution, and downstream use. Do not publish or commercially use a dataset/model until those questions are resolved.
