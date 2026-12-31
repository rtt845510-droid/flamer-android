# FLAMER 0.1 — candidate source: official Russian legal texts

## Status

**pending — source discovery only; no text downloaded, copied, OCR'd, ingested, or used for training.**

This is currently the strongest rights-oriented lead found for a Russian-language pilot, but it is a narrow legal-language source, not a general Russian prose corpus. Do not mix it into a general conversational corpus without separate quality evaluation.

## Why this lead is stronger than author-based public-domain books

The candidate material is the official Russian text of laws and other state legal documents, rather than literary works whose status depends on author, death date, edition, translations, or third-party inserts.

Two relevant statutory provisions align:

- Russian Civil Code Article 1259(6)(1) excludes official documents of state bodies, including laws, other normative acts, court decisions and other legislative, administrative and judicial materials, from copyright objects, as well as official translations.
- Romanian Law No. 8/1996 Article 9(b) excludes official texts of political, legislative, administrative and judicial nature and their official translations from copyright protection.

This is a strong statutory basis for the underlying official texts in both the source country and Romania. It is not a legal opinion and does not resolve website access terms, database rights in a curated collection, or rights in unofficial annotations and editorial additions.

## Primary official source

- Official Internet Portal of Legal Information: https://www.pravo.gov.ru/
- Official amended-text section described by the portal: https://actual.pravo.gov.ru/
- Russian Ministry of Justice FAQ describing its free, round-the-clock access to federal, regional and municipal normative legal acts: https://minjust.gov.ru/ru/appeals/faq/605/
- Portal homepage states that texts in its integrated legal-information bank have official status for specified categories of federal legal acts; distinguish this from formal official publication.

The official portal's own front page identifies the integrated bank «Законодательство России» and says that texts of federal constitutional laws, federal laws, presidential acts and government acts in that bank have official status. Some regional acts are official under their own rules. The portal distinguishes this bank from formal official publication.

## Independent discovery index (not approved as the source to ingest)

- https://github.com/LawCodex/ru
- Its README reports 11,770 Russian federal acts in Markdown, retrieved 2026-10-12, with file-level source URLs pointing back to the official portal.
- It describes retrieval through the JSON API used by the official portal's web application and records document identifiers, redaction dates, status and official viewer URLs.
- It says the portal robots.txt did not restrict those pages and that no reuse-restricting terms were found. This is the repository maintainer's report, not independent confirmation or a grant of rights.
- The repository's own Markdown corpus is a curated compilation. Romanian Law No. 8/1996 Article 8(b) recognizes copyright in creative selection/arrangement of compilations and databases. Therefore do not ingest the LawCodex compilation as a whole or assume its database structure is free to reuse. Use it only as a discovery/indexing aid; obtain individual official documents from the official source after checking its current terms and access rules.

## Candidate pilot scope

If the official source terms are confirmed, start with a very small hand-picked set of individual Russian-language official documents, for example:
- Constitution of the Russian Federation (official Russian text);
- one or two current federal codes or individual federal laws;
- only the official normative text, excluding unofficial comments, annotations, third-party summaries, commercial legal-system commentary, and non-official translations.

Keep each legal act as a separate source record. Preserve identifier, adopting authority, adoption/publication date, revision/redaction date, official publication reference, official viewer URL, access date, and SHA-256. Prefer a single clearly identified official version; do not combine superseded and current versions without an explicit historical-data purpose.

## Quality limitations

- Legal texts are highly formulaic and domain-specific; they will not teach natural conversation, everyday dialogue, or broad literary Russian.
- The 11,770-act index includes many amending, budget and ratification acts and current consolidated texts; duplication and boilerplate may be substantial.
- Current consolidated texts may include official editorial notes. Include only content confirmed to be part of the official document; exclude unofficial commentary.
- Legal terminology can bias a tiny model if it dominates the training mix. Treat this as a small domain corpus or tokenizer/pretraining supplement, not the sole Russian dataset.

## Unresolved checks

1. Confirm current access/automation terms and any rate limits on the official portal itself. A third-party repository's robots.txt observation is not sufficient.
2. Confirm that the chosen individual documents are the official texts, not third-party consolidations.
3. Check whether any non-official editorial notes, metadata, or added material are included in each chosen text.
4. Assess database/compilation rights separately; do not copy the LawCodex corpus wholesale.
5. Define a tiny representative sample and manually inspect text quality only after source access is approved.

## Decision

| Check | Result |
|---|---|
| Russian-language official source exists | Confirmed |
| Official portal and legal-act bank identified | Confirmed |
| Russian statutory exclusion for official legal texts | Confirmed |
| Romanian statutory exclusion for official legal texts | Confirmed |
| Third-party index describes 11,770 acts | Reported by repository maintainer |
| Official portal bulk-access terms independently confirmed | No |
| Individual sample documents acquired/inspected | No |
| Database/compilation rights fully reviewed | No |
| Approved for training | **No — pending** |
| Download/OCR/ingestion/training | None |

## Sources

- Official Russian legal information portal: https://www.pravo.gov.ru/
- Official amended-text portal: https://actual.pravo.gov.ru/
- Russian Ministry of Justice portal FAQ: https://minjust.gov.ru/ru/appeals/faq/605/
- Russian Civil Code Article 1259: https://rospatent.gov.ru/content/uploadfiles/1/Civil%20Code%20of%20the%20RussianFederation_current%20wording%2021-04-2025.pdf
- Romanian Law No. 8/1996, Article 9: https://www.cdep.ro/ords/pls/legis/legis_pck.htp_act_text?idt=10396
- LawCodex discovery index and its own source/methodology statements: https://github.com/LawCodex/ru

Engineering intake assessment only; not legal advice.
