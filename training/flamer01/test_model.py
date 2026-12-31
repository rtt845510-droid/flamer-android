import unittest
import torch
from model import FlamerLanguageModel, ModelConfig

class ModelTests(unittest.TestCase):
    def setUp(self):
        self.cfg=ModelConfig(vocab_size=128,context_length=16,d_model=32,n_heads=4,n_layers=2,dropout=0.0)
    def test_forward_and_loss(self):
        model=FlamerLanguageModel(self.cfg); x=torch.randint(0,128,(2,12)); logits,loss=model(x,x)
        self.assertEqual(tuple(logits.shape),(2,12,128)); self.assertTrue(torch.isfinite(loss).item())
    def test_generation_keeps_prefix(self):
        model=FlamerLanguageModel(self.cfg).eval(); prompt=torch.tensor([[2,5,7]])
        out=model.generate(prompt.clone(),max_new_tokens=3,top_k=5)
        self.assertEqual(out.shape[1],6); self.assertTrue(torch.equal(out[:,:3],prompt))
    def test_context_limit(self):
        with self.assertRaises(ValueError): FlamerLanguageModel(self.cfg)(torch.ones((1,17),dtype=torch.long))

if __name__=="__main__": unittest.main()
