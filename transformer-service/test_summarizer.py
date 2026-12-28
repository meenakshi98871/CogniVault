
import sys
from types import SimpleNamespace
from unittest.mock import patch

# Match the workaround used by the production summarizer.
sys.modules["torchvision"] = None

import pytest
import torch
from fastapi import HTTPException
from transformers import AutoModelForSeq2SeqLM, AutoTokenizer


class FakeTokenizer:
    eos_token_id = 1
    input_length = 3

    def __call__(self, prompt, return_tensors):
        ids = torch.full((1, self.input_length), 5)
        return {
            "input_ids": ids,
            "attention_mask": torch.ones_like(ids),
        }

    def decode(self, ids, skip_special_tokens):
        return "a summary"


class FakeModel:
    def __init__(self):
        self.generation_config = SimpleNamespace(
            forced_eos_token_id=1
        )
        self.output = torch.tensor([[0, 1]])

    def eval(self):
        return self

    def generate(self, **kwargs):
        return self.output


fake_tokenizer = FakeTokenizer()
fake_model = FakeModel()

with (
    patch.object(
        AutoTokenizer,
        "from_pretrained",
        return_value=fake_tokenizer,
    ),
    patch.object(
        AutoModelForSeq2SeqLM,
        "from_pretrained",
        return_value=fake_model,
    ),
):
    import summarizer


def configure(input_length=3, output=None):
    fake_tokenizer.input_length = input_length

    if output is not None:
        fake_model.output = torch.tensor([output])


def call():
    return summarizer.summarize(
        summarizer.SummaryRequest(text="hello")
    )


def test_forced_eos_is_cleared_at_startup():
    assert summarizer.model.generation_config.forced_eos_token_id is None


def test_normal_eos_completion_is_accepted():
    configure(output=[0, 1])

    assert call().summary == "a summary"


def test_eos_as_last_output_token_is_accepted():
    configure(output=[0, 5, 1])

    assert call().summary == "a summary"


def test_output_without_eos_returns_422():
    configure(output=[0, 5, 5])

    with pytest.raises(HTTPException) as error:
        call()

    assert error.value.status_code == 422


def test_input_at_limit_is_accepted():
    configure(input_length=512, output=[0, 1])

    assert call().summary == "a summary"


def test_input_over_limit_returns_413():
    configure(input_length=513, output=[0, 1])

    with pytest.raises(HTTPException) as error:
        call()

    assert error.value.status_code == 413
