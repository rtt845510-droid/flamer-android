"""Load a trained checkpoint and generate a sample."""
import argparse, torch, sentencepiece as spm
from model import FlamerLanguageModel, ModelConfig

def main():
    p=argparse.ArgumentParser(); p.add_argument("--checkpoint",default="artifacts/flamer01.pt"); p.add_argument("--tokenizer",default="artifacts/flamer01.model"); p.add_argument("--prompt",default="Привет"); p.add_argument("--max-new-tokens",type=int,default=80); a=p.parse_args()
    device=torch.device("cuda" if torch.cuda.is_available() else "cpu")
    ckpt=torch.load(a.checkpoint,map_location=device,weights_only=False)
    cfg=ModelConfig(**ckpt["config"]); model=FlamerLanguageModel(cfg).to(device); model.load_state_dict(ckpt["state_dict"]); model.eval()
    tok=spm.SentencePieceProcessor(model_file=a.tokenizer)
    tokens=torch.tensor([tok.encode(a.prompt,out_type=int)],dtype=torch.long,device=device)
    with torch.no_grad(): out=model.generate(tokens,max_new_tokens=a.max_new_tokens)
    print(tok.decode(out[0].tolist()))

if __name__=="__main__": main()
