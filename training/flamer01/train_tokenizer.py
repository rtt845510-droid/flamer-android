"""Train a SentencePiece BPE tokenizer from the prepared training corpus."""
import argparse
from pathlib import Path
import sentencepiece as spm

if __name__ == "__main__":
    p=argparse.ArgumentParser(); p.add_argument("--input",type=Path,default=Path("data/processed/train.txt")); p.add_argument("--output-prefix",default="artifacts/flamer01"); p.add_argument("--vocab-size",type=int,default=8000)
    a=p.parse_args()
    if not a.input.is_file(): raise FileNotFoundError(a.input)
    Path(a.output_prefix).parent.mkdir(parents=True,exist_ok=True)
    spm.SentencePieceTrainer.train(input=str(a.input),model_prefix=a.output_prefix,model_type="bpe",vocab_size=a.vocab_size,character_coverage=.9995,pad_id=0,unk_id=1,bos_id=2,eos_id=3,hard_vocab_limit=False)
    print("Tokenizer saved:",a.output_prefix+".model")
