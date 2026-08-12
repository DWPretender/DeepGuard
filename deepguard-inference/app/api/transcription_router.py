from __future__ import annotations

import shutil
import tempfile
from pathlib import Path
from typing import Annotated

import torch
from fastapi import APIRouter, File, Form, HTTPException, UploadFile

from app.schemas.transcription import TranscriptionResponse
from app.services.transcription_service import TranscriptionService

router = APIRouter()
transcription_service = TranscriptionService()


@router.get("/api/devices", tags=["System"])
def list_devices() -> list[dict]:
    devices: list[dict] = []

    if torch.cuda.is_available():
        for index in range(torch.cuda.device_count()):
            properties = torch.cuda.get_device_properties(index)
            devices.append(
                {
                    "id": f"cuda:{index}",
                    "type": "cuda",
                    "name": properties.name,
                    "memory_gb": round(properties.total_memory / (1024 ** 3), 2),
                }
            )

    devices.append(
        {
            "id": "cpu",
            "type": "cpu",
            "name": "CPU",
            "memory_gb": None,
        }
    )

    return devices


@router.post("/api/transcribe", response_model=TranscriptionResponse, tags=["Transcription"])
def transcribe_audio(
    file: Annotated[UploadFile, File(description="Audio file to transcribe.")],
    device: Annotated[str | None, Form(description="cpu or cuda:<index>.")] = None,
) -> TranscriptionResponse:
    original_name = file.filename or "uploaded_audio.wav"
    suffix = Path(original_name).suffix or ".audio"
    temporary_path: Path | None = None

    try:
        with tempfile.NamedTemporaryFile(delete=False, suffix=suffix) as temporary_file:
            shutil.copyfileobj(file.file, temporary_file)
            temporary_path = Path(temporary_file.name)

        return transcription_service.transcribe(temporary_path, device=device)

    except ValueError as error:
        raise HTTPException(status_code=400, detail=str(error)) from error

    except Exception as error:
        raise HTTPException(status_code=500, detail=f"Transcription failed: {error}") from error

    finally:
        if temporary_path is not None:
            temporary_path.unlink(missing_ok=True)
        file.file.close()
