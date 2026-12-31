# FLAMER 0.1 — dataset preparation runbook

## Goal

Prepare a small, traceable, legally reviewed text corpus for the first FLAMER 0.1 pipeline smoke test. This is not a promise of assistant-level quality. The first run checks data preparation, tokenizer training, loss calculation, checkpoint writing, and generation.

## Current status

- Training code and six model-mechanics unit tests are in the repository.
- No corpus has been approved or added.
- No FLAMER 0.1 weights/checkpoint exist yet.
- No training run has been performed.
- No paid compute or API is authorized by this runbook.

## 1. Select source material

Start with a small Russian-language corpus from a source that explicitly permits the intended use. Prefer public-domain or CC0 text; CC BY may be usable if attribution and notices are retained. Avoid non-commercial-only licenses for a product that may become commercial. Avoid unclear sources.

Possible places to investigate (not pre-approved datasets):
- Project Gutenberg catalog: verify the rights notice for each specific book and the relevant country before use.
- Wikimedia dumps/content: check the license for each content component and retain attribution where required.
- Common Crawl: a crawl is not a blanket license; each page's rights and site terms need separate review. Do not treat it as an approved shortcut.

Do not download or use any source until its rights and terms have been checked. A source being free to read or downloadable does not automatically permit model training.

## 2. Record provenance before download

Copy `training/flamer01/dataset_sources.template.csv` to `dataset_sources.csv`. Add one row per source or independently licensed collection. Record the exact license URL, access date, permissions, attribution text, and SHA-256. Keep approval as `pending` until the review is complete. If commercial use or derivatives are not clearly permitted, do not include it.

See `training/flamer01/DATASET_POLICY.md` for the acceptance rules.

## 3. Prepare the local directory

From the repository root, create:
- `data/raw/` — original, approved plain-text source files only.
- `data/processed/` — generated train/validation text.
- `artifacts/` — tokenizer and checkpoints.

Keep all three out of Git. Do not upload private data to a notebook provider. Use only the approved corpus.

## 4. Run the pipeline

Install Python dependencies from `training/flamer01/requirements.txt` in a CPU or free notebook environment. For GPU notebooks, install the PyTorch build appropriate to the runtime first.

From the repository root:

```bash
python training/flamer01/prepare_corpus.py --source data/raw --output data/processed
python training/flamer01/train_tokenizer.py --input data/processed/train.txt --output-prefix artifacts/flamer01 --vocab-size 8000
python training/flamer01/train.py --config training/flamer01/config.json --train data/processed/train.txt --validation data/processed/validation.txt --tokenizer artifacts/flamer01.model --output artifacts/flamer01-smoke.pt --steps 2
python training/flamer01/evaluate.py --checkpoint artifacts/flamer01-smoke.pt --tokenizer artifacts/flamer01.model --prompt "Привет"
```

The current training script requires each split to contain more than `context_length + 1` tokens. With the current context length of 512, both train and validation need at least 514 tokens after tokenization. A tiny corpus may fail this check; do not lower context or change the model config just to hide a data problem without recording that experiment.

## 5. Capture results

Record:
- corpus version and manifest file/hash;
- total source files and tokens in each split;
- tokenizer model hash and vocabulary size;
- exact config and code commit;
- device used (CPU/GPU), elapsed time, peak memory if available;
- training and validation loss;
- checkpoint SHA-256;
- evaluation prompt/output and any obvious failure.

A two-step smoke test validates plumbing only. It is not evidence that the model has learned useful Russian or can act as an assistant. Do not connect this checkpoint to the production app.

## 6. Next gate

Only after a successful smoke test should we plan a longer baseline experiment. Before that, review the corpus provenance and preprocessing output. No production deployment is part of this task.
