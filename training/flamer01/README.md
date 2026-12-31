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

## Pipeline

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
