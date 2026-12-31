"""Unit tests for the first-party FLAMER 0.1 Transformer core."""
import unittest

import torch

from model import FlamerLanguageModel, ModelConfig


class ModelTests(unittest.TestCase):
    def setUp(self):
        self.cfg = ModelConfig(
            vocab_size=128,
            context_length=16,
            d_model=32,
            n_heads=4,
            n_layers=2,
            dropout=0.0,
        )

    def test_forward_and_loss(self):
        model = FlamerLanguageModel(self.cfg)
        tokens = torch.randint(0, self.cfg.vocab_size, (2, 12))
        logits, loss = model(tokens, tokens)
        self.assertEqual(tuple(logits.shape), (2, 12, self.cfg.vocab_size))
        self.assertIsNotNone(loss)
        self.assertTrue(torch.isfinite(loss).item())

    def test_loss_backpropagates(self):
        model = FlamerLanguageModel(self.cfg)
        tokens = torch.randint(0, self.cfg.vocab_size, (2, 12))
        _, loss = model(tokens, tokens)
        loss.backward()
        self.assertIsNotNone(model.token_embedding.weight.grad)
        self.assertTrue(torch.isfinite(model.token_embedding.weight.grad).all().item())

    def test_attention_is_causal(self):
        torch.manual_seed(7)
        model = FlamerLanguageModel(self.cfg).eval()
        first = torch.tensor([[2, 5, 7, 9, 11]])
        changed_future = torch.tensor([[2, 5, 7, 31, 42]])
        with torch.no_grad():
            first_logits, _ = model(first)
            changed_logits, _ = model(changed_future)
        self.assertTrue(torch.allclose(first_logits[:, :3], changed_logits[:, :3], atol=1e-6))

    def test_generation_keeps_prefix_and_token_range(self):
        model = FlamerLanguageModel(self.cfg).eval()
        prompt = torch.tensor([[2, 5, 7]])
        output = model.generate(prompt.clone(), max_new_tokens=3, top_k=5)
        self.assertEqual(tuple(output.shape), (1, 6))
        self.assertTrue(torch.equal(output[:, :3], prompt))
        self.assertTrue(((output >= 0) & (output < self.cfg.vocab_size)).all().item())

    def test_context_limit(self):
        model = FlamerLanguageModel(self.cfg)
        tokens = torch.ones((1, 17), dtype=torch.long)
        with self.assertRaises(ValueError):
            model(tokens)

    def test_invalid_temperature(self):
        model = FlamerLanguageModel(self.cfg).eval()
        with self.assertRaises(ValueError):
            model.generate(torch.tensor([[1, 2]]), temperature=0)


if __name__ == "__main__":
    unittest.main()
