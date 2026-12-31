"""Pretrain FLAMER 0.1 from random initialization on an approved local corpus."""
import argparse, json, random
from pathlib import Path
import sentencepiece as spm
import torch
from model import FlamerLanguageModel, ModelConfig

def load_tokens(path, tokenizer, device):
    ids=tokenizer.encode(path.read_text(encoding="utf-8"),out_type=int)
    if len(ids)<3: raise ValueError("Not enough tokens in "+str(path))
    return torch.tensor(ids,dtype=torch.long,device=device)

def get_batch(data,batch_size,context_length):
    starts=torch.randint(0,len(data)-context_length-1,(batch_size,),device=data.device)
    x=torch.stack([data[i:i+context_length] for i in starts.tolist()])
    y=torch.stack([data[i+1:i+context_length+1] for i in starts.tolist()])
    return x,y

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--config",type=Path,default=Path("training/flamer01/config.json"))
    p.add_argument("--train",type=Path,default=Path("data/processed/train.txt"))
    p.add_argument("--validation",type=Path,default=Path("data/processed/validation.txt"))
    p.add_argument("--tokenizer",type=Path,default=Path("artifacts/flamer01.model"))
    p.add_argument("--output",type=Path,default=Path("artifacts/flamer01.pt"))
    p.add_argument("--steps",type=int,default=None); a=p.parse_args()
    raw=json.loads(a.config.read_text(encoding="utf-8"))
    cfg=ModelConfig(**{k:raw[k] for k in ModelConfig.__dataclass_fields__ if k in raw})
    random.seed(raw.get("seed",42)); torch.manual_seed(raw.get("seed",42))
    device=torch.device("cuda" if torch.cuda.is_available() else "cpu")
    tok=spm.SentencePieceProcessor(model_file=str(a.tokenizer))
    train=load_tokens(a.train,tok,device); val=load_tokens(a.validation,tok,device)
    if min(len(train),len(val))<=cfg.context_length+1: raise ValueError("Each split needs more tokens than context_length + 1")
    model=FlamerLanguageModel(cfg).to(device)
    opt=torch.optim.AdamW(model.parameters(),lr=raw.get("learning_rate",3e-4),weight_decay=raw.get("weight_decay",.1))
    steps=a.steps or raw.get("max_steps",10000); interval=raw.get("eval_interval",500); batch=raw.get("batch_size",8)
    for step in range(1,steps+1):
        model.train(); x,y=get_batch(train,batch,cfg.context_length); _,loss=model(x,y)
        opt.zero_grad(set_to_none=True); loss.backward(); torch.nn.utils.clip_grad_norm_(model.parameters(),1.0); opt.step()
        if step==1 or step%interval==0 or step==steps:
            model.eval()
            with torch.no_grad():
                vx,vy=get_batch(val,batch,cfg.context_length); _,vl=model(vx,vy)
            print(f"step={step} train_loss={loss.item():.4f} val_loss={vl.item():.4f}")
    a.output.parent.mkdir(parents=True,exist_ok=True)
    torch.save({"config":cfg.__dict__,"state_dict":model.state_dict()},a.output)
    print("Checkpoint saved:",a.output,"device:",device)

if __name__=="__main__": main()
