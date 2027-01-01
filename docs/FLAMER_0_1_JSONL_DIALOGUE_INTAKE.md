# FLAMER 0.1 — JSONL dialogue intake

This intake helper converts the declared JSONL schema from
[SonexaAI/Small-Life-Dataset-ru-eng](https://huggingface.co/datasets/SonexaAI/Small-Life-Dataset-ru-eng)
into the plain-text files already consumed by the FLAMER tokenizer and trainer.

## Important limits

- The dataset card declares CC0-1.0; this is a publisher claim, not an independent audit of every dialogue's provenance.
- This is a small dialogue-format experiment, not a broad Russian pretraining corpus.
- The script defaults to Russian-only rows, removes exact duplicate Q/A pairs, rejects malformed/empty records, and conservatively skips rows containing email addresses or phone-number-like strings.
- It creates a deterministic train/validation split at whole-dialogue boundaries and writes SHA-256 hashes to intake_report.json.
- Raw data and generated files belong under ignored data/ and artifacts/ paths; never commit them.
- No network download is performed by the script. Review the dataset card and download the JSONL file yourself.

## Prepare

Download `train.jsonl` from the dataset's Files tab into `data/raw/`, then run:

```bash
python training/flamer01/prepare_dialogue_jsonl.py \
  --input data/raw/train.jsonl \
  --output data/processed \
  --language Russian
```

The script writes `data/processed/train.txt`, `validation.txt`, and
`intake_report.json`. Inspect the report before proceeding.

## Existing FLAMER pipeline

```bash
python training/flamer01/train_tokenizer.py \
  --input data/processed/train.txt \
  --output-prefix artifacts/flamer01-dialogue \
  --vocab-size 8000

python training/flamer01/train.py \
  --config training/flamer01/config.json \
  --train data/processed/train.txt \
  --validation data/processed/validation.txt \
  --tokenizer artifacts/flamer01-dialogue.model \
  --output artifacts/flamer01-dialogue-smoke.pt \
  --steps 2
```

The 2-step run is only a pipeline smoke test. Both splits must contain more
than 513 tokens after tokenization for the current 512-token context. This
dataset is not yet approved as a production training source; keep its
manifest status pending until provenance and sample quality are reviewed.
