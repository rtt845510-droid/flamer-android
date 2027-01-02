import os
import unittest
from unittest.mock import patch

from app import main


class ModelCatalogTests(unittest.TestCase):
    def test_original_three_models_are_returned_with_availability(self):
        expected_ids = {
            "flamer-groq",
            "groq-gpt-oss-20b",
            "groq-qwen3.8-27b",
        }
        confirmed_ids = {
            item["model"] for item in main.MODEL_CATALOG
            if item["id"] in expected_ids
        }
        with patch.dict(os.environ, {"GROQ_API_KEY": "test-key"}), \
             patch.object(main, "_GROQ_MODEL_IDS", confirmed_ids), \
             patch.object(main, "_usage", {"models": {}}):
            snapshot = main._model_catalog_snapshot()

        original_models = [item for item in snapshot if item["id"] in expected_ids]
        self.assertEqual({item["id"] for item in original_models}, expected_ids)
        self.assertTrue(all(item["available"] for item in original_models))
        self.assertEqual(
            {item["id"]: item["name"] for item in original_models},
            {
                "flamer-groq": "FLAMER Core",
                "groq-gpt-oss-20b": "GPT-OSS 20B",
                "groq-qwen3.8-27b": "Qwen 3.8 27B",
            },
        )


if __name__ == "__main__":
    unittest.main()
