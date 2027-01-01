# FLAMER 0.1 — research training package

This is a first-party decoder-only Transformer initialized with random weights. It is not a wrapper around Groq, DeepSeek, Gemini, or another hosted model. No trained checkpoint is included.

## Baseline

- Russian-first experiment; SentencePiece BPE tokenizer, target vocabulary 8,000.
- Context length 512; 4 Transformer blocks, 4 attention heads, width 256.
- Small proof-of-pipeline model, not expected to perform like a commercial assistant.
- Training runs locally or on a temporary notebook GPU. Render production API is not assumed to be a training host.

## Data rules

Use only text you have the right to use and whose license/source is recorded. Do not use private chats, user memories, Supabase exports, credentials, or personal data. Remove duplicates and personal data. Keep a source/license manifest with each dataset version. Do not commit raw corpora or model weights to Git.

## Setup

Python 3.10+ is recommended. Install PyTorch using the official command for your CPU/CUDA environment, then install dependencies from requirements.txt in this directory.

## Pipeline for ordinary plain-text corpora

1. Put approved .txt source files under data/raw/.
2. Run: python training/flamer01/prepare_corpus.py --source data/raw --output data/processed
3. Run: python training/flamer01/train_tokenizer.py --input data/processed/train.txt --output-prefix artifacts/flamer01 --vocab-size 8000
4. Run: python training/flamer01/train.py --config training/flamer01/config.json --train data/processed/train.txt --validation data/processed/validation.txt --tokenizer artifacts/flamer01.model --output artifacts/flamer01.pt
5. Run: python training/flamer01/evaluate.py --checkpoint artifacts/flamer01.pt --tokenizer artifacts/flamer01.model --prompt "Привет"

For a pipeline smoke test, pass --steps 2 to train.py. The corpus must still contain enough tokens for the configured context. This tests plumbing, not model quality.

Run unit tests from this directory with: python -m unittest -v

## Limitations

This is a minimal research baseline: no instruction tuning, chat template, retrieval, safety alignment, optimized KV cache, or production inference server. A small model trained on a small corpus will mostly demonstrate that tokenizer, data pipeline, training loop, checkpoint, and generation work. It will not become a useful assistant merely because training completes.

Before production integration, record dataset provenance, tokenizer/config versions, train/validation metrics, held-out evaluations, checkpoint hashes, RAM use, and tokens/second. Do not silently fall back to third-party providers when FLAMER is selected.

## Dataset preparation

Before adding any corpus, read [DATASET_POLICY.md](DATASET_POLICY.md) and complete the [FLAMER 0.1 dataset preparation runbook](../../docs/FLAMER_0_1_DATA_PREPARATION.md). Start from [dataset_sources.template.csv](dataset_sources.template.csv). No source is pre-approved; keep entries pending until rights and terms are reviewed.

## Public curriculum audit (review only)

The CI workflow audits the public `sup2ch/ru-en-code-curriculum` dataset. It keeps SFT conversations separate from CPT source-code documents and preserves the upstream train/validation splits.

Run the curation locally:

```bash
python -m pip install pyarrow
python training/flamer01/prepare_hf_curriculum.py \
  --output data/processed/ru_en_code_curriculum \
  --cache data/raw/ru_en_code_curriculum
python training/flamer01/export_cpt_text.py \
  --input data/processed/ru_en_code_curriculum/cpt \
  --output data/processed/ru_en_code_curriculum/training_candidate
```

The CPT text exporter retains only these license labels for a conservative review candidate: Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause, ISC, CC0-1.0, and Unlicense. It keeps code documents and Russian technical text that contains code, preserves whole documents and writes per-record attribution/license manifests. CC-BY-SA/GFDL and other non-allowlisted records are excluded from this text export.

**Important:** this allowlist is not legal approval. The report remains `training_approval: false` and `license_review_status: pending_human_review`. Do not start training or publish a checkpoint until each source/license and intended use are reviewed. The export is a candidate corpus, not a trained model.

### Python-only CPT candidate

Run `python training/flamer01/export_python_cpt_text.py --input data/processed/ru_en_code_curriculum/cpt --output data/processed/ru_en_code_curriculum/python_training_candidate` to export only `.py` source files. Complete files and per-record source/license manifests are preserved. This remains a review candidate, not training approval.

**Important: do not run the Python candidate through `prepare_corpus.py`.** That utility splits text into individual lines and normalizes whitespace, which can damage Python code structure. The Python exporter already creates train/validation files. After the dataset's licenses and terms have been reviewed and the source is explicitly approved, train the tokenizer and model directly from those files:

```bash
python training/flamer01/train_tokenizer.py \
  --input data/processed/ru_en_code_curriculum/python_training_candidate/train.txt \
  --output-prefix artifacts/flamer01-python \
  --vocab-size 8000

python training/flamer01/train.py \
  --config training/flamer01/config.json \
  --train data/processed/ru_en_code_curriculum/python_training_candidate/train.txt \
  --validation data/processed/ru_en_code_curriculum/python_training_candidate/validation.txt \
  --tokenizer artifacts/flamer01-python.model \
  --output artifacts/flamer01-python-smoke.pt \
  --steps 2

python training/flamer01/evaluate.py \
  --checkpoint artifacts/flamer01-python-smoke.pt \
  --tokenizer artifacts/flamer01-python.model \
  --prompt "def hello"
```

The two-step run only checks the training pipeline. The current Python validation set has 28 files, so it is too small to support a strong quality claim. Do not start this run until the license-review gate is complete; no training approval is implied by the export.


### Exact-commit repository license audit

The CI pipeline runs `license_auditor.py` against both Python manifest splits. It validates that each source URL is a full GitHub commit URL matching the recorded repository. It first queries GitHub's repository-license endpoint at the exact commit. If the endpoint is rate-limited, it switches to `raw.githubusercontent.com` and checks common root license filenames at that exact commit. It also uses the raw-file fallback when GitHub's license detector returns 404. The fallback recognizes only strong text signatures for Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause, ISC, Unlicense, and CC0-1.0; unknown, mixed, modified, or unusually formatted license files remain unclassified. The report records which evidence method was used.

The workflow uses the built-in read-only GitHub Actions token and caches completed evidence between runs. Each workflow attempt has a distinct cache key, while a restore prefix reuses the latest prior cache. It processes up to 4,000 new repository/commit pairs per run. Raw-file fallback is rate-limited locally and remains subject to GitHub raw-host availability; if that host also rate-limits, the record stays pending and is not cached. A match is evidence for human review, never legal approval. Root license evidence does not establish that every file is covered or that model training/commercial use is permitted.

Run locally:

```bash
python training/flamer01/license_auditor.py \
  --manifest data/processed/ru_en_code_curriculum/python_training_candidate/train_manifest.jsonl \
  --manifest data/processed/ru_en_code_curriculum/python_training_candidate/validation_manifest.jsonl \
  --output .cache/flamer-license-audit
```

Set `GITHUB_TOKEN` in the environment to use authenticated GitHub API limits. The auditor never changes `training_approval`: a repository-root license match is only a signal for human review. It does not inspect nested license files, contributor rights, dependencies, dataset-provider terms, or establish that model training/commercial use is permitted.
