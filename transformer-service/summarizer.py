
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel
import sys

sys.modules["torchvision"] = None

from transformers import AutoTokenizer, AutoModelForSeq2SeqLM
import torch

MODEL_NAME = "google/flan-t5-base"
MAX_INPUT_TOKENS = 512
MAX_NEW_TOKENS = 100

print("Loading CogniVault Transformer Summarizer...")

tokenizer = AutoTokenizer.from_pretrained(MODEL_NAME)
model = AutoModelForSeq2SeqLM.from_pretrained(MODEL_NAME)
model.eval()

# Prevent forced EOS from making a cut-off summary look complete.
model.generation_config.forced_eos_token_id = None

print("Transformer Summarizer is ready!")

app = FastAPI(title="CogniVault Transformer Memory Service")


class InputTooLongError(ValueError):
    pass


class OutputCutOffError(ValueError):
    pass


class SummaryRequest(BaseModel):
    text: str


class SummaryResponse(BaseModel):
    summary: str


def summarize_memory(text: str) -> str:
    """Generate a concise factual memory summary."""

    if not text or not text.strip():
        return ""

    prompt = f"summarize: {text}"

    # Do not silently truncate the input.
    inputs = tokenizer(prompt, return_tensors="pt")

    token_count = inputs["input_ids"].shape[1]

    if token_count > MAX_INPUT_TOKENS:
        raise InputTooLongError(
            f"Input needs {token_count} tokens; "
            f"the limit is {MAX_INPUT_TOKENS}."
        )

    with torch.inference_mode():
        output = model.generate(
            **inputs,
            max_new_tokens=MAX_NEW_TOKENS,
            num_beams=4,
            do_sample=False
        )

    # Reject output that did not terminate with EOS.
    if tokenizer.eos_token_id not in output[0].tolist():
        raise OutputCutOffError(
            "The summary reached the output limit before finishing."
        )

    summary = tokenizer.decode(
        output[0],
        skip_special_tokens=True
    ).strip()

    return " ".join(summary.split())


@app.post("/summarize", response_model=SummaryResponse)
def summarize(request: SummaryRequest):

    if not request.text.strip():
        raise HTTPException(
            status_code=400,
            detail="Text must not be empty."
        )

    if len(request.text) > 20000:
        raise HTTPException(
            status_code=413,
            detail="Text must not exceed 20000 characters."
        )

    try:
        summary = summarize_memory(request.text)

    except InputTooLongError as error:
        raise HTTPException(status_code=413, detail=str(error))

    except OutputCutOffError as error:
        raise HTTPException(status_code=422, detail=str(error))

    if not summary:
        raise HTTPException(
            status_code=500,
            detail="The summarizer could not generate a summary."
        )

    return SummaryResponse(summary=summary)


@app.get("/health")
def health():
    return {"status": "ready", "model": MODEL_NAME}


if __name__ == "__main__":
    sample = (
        "CogniVault uses Spring Boot and PostgreSQL. "
        "It uses Ollama for local language model inference. "
        "The next task is implementing persistent memory."
    )

    print("\nGenerated memory:")
    print(summarize_memory(sample))
