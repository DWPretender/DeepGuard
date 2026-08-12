from __future__ import annotations

import os
import tempfile
from pathlib import Path
from typing import Annotated

import torch
from fastapi import APIRouter, File, Form, HTTPException, Request, UploadFile, status

from app.api.schemas import DetectionResponse, HealthResponse, ModelInfoResponse
from app.core.exception import AudioDecodeError
from app.schemas.temporal_analysis import TemporalAnalysisResponse
from app.services.model_manager import ModelManager


router = APIRouter()

MAX_UPLOAD_SIZE = 50 * 1024 * 1024
UPLOAD_CHUNK_SIZE = 1024 * 1024


def get_model_manager(request: Request) -> ModelManager:
    manager = getattr(request.app.state, "model_manager", None)

    if manager is None:
        raise RuntimeError("ModelManager has not been initialized.")

    return manager


def save_upload_file(upload_file: UploadFile) -> Path:
    """
    Save an uploaded audio file to a temporary path.

    GenericDetector currently accepts a file path, so the uploaded
    audio is stored temporarily and removed after inference.
    """
    original_filename = upload_file.filename or "uploaded_audio.wav"
    suffix = Path(original_filename).suffix.lower()

    if not suffix:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Uploaded audio file has no file extension.",
        )

    file_descriptor, temporary_name = tempfile.mkstemp(prefix="deepguard_", suffix=suffix)
    os.close(file_descriptor)

    temporary_path = Path(temporary_name)
    total_size = 0

    try:
        upload_file.file.seek(0)

        with temporary_path.open("wb") as output_file:
            while True:
                chunk = upload_file.file.read(UPLOAD_CHUNK_SIZE)

                if not chunk:
                    break

                total_size += len(chunk)

                if total_size > MAX_UPLOAD_SIZE:
                    raise HTTPException(
                        status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                        detail="Uploaded audio exceeds the 50 MB size limit.",
                    )

                output_file.write(chunk)

        if total_size == 0:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Uploaded audio file is empty.",
            )

        return temporary_path

    except Exception:
        temporary_path.unlink(missing_ok=True)
        raise


def close_upload_file(upload_file: UploadFile) -> None:
    upload_file_object = getattr(upload_file, "file", None)

    if upload_file_object is not None:
        upload_file_object.close()


@router.get("/health", response_model=HealthResponse, tags=["System"])
def health(request: Request) -> HealthResponse:
    manager = get_model_manager(request)

    return HealthResponse(
        status="ok",
        service="DeepGuard Inference Service",
        device=str(manager.default_device),
    )


@router.get("/api/models", response_model=list[ModelInfoResponse], tags=["Models"])
def list_models(request: Request) -> list[ModelInfoResponse]:
    manager = get_model_manager(request)
    return [ModelInfoResponse(**model_info) for model_info in manager.list_models()]


@router.post("/api/detect", response_model=DetectionResponse, tags=["Detection"])
def detect_audio(
    request: Request,
    model_id: Annotated[str, Form(description="Registered model ID.")],
    file: Annotated[UploadFile, File(description="Audio file to analyze.")],
    device: Annotated[str | None, Form(description="Optional inference device, such as cuda:0 or cpu.")] = None,
) -> DetectionResponse:
    manager = get_model_manager(request)
    temporary_path: Path | None = None

    try:
        temporary_path = save_upload_file(file)

        result = manager.predict(
            model_id=model_id,
            audio_path=temporary_path,
            device=device,
        )

        return DetectionResponse(
            model_id=result.model_id,
            label=result.label,
            real_probability=result.real_probability,
            fake_probability=result.fake_probability,
            raw_score=result.raw_score,
            device=result.device,
            inference_time_ms=result.inference_time_ms,
            filename=file.filename or "uploaded_audio",
            execution_mode="real",
        )

    except HTTPException:
        raise

    except AudioDecodeError as error:
        raise HTTPException(
            status_code=status.HTTP_415_UNSUPPORTED_MEDIA_TYPE,
            detail=str(error),
        ) from error

    except ValueError as error:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=str(error),
        ) from error

    except FileNotFoundError as error:
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=str(error),
        ) from error

    except torch.cuda.OutOfMemoryError as error:
        if device is not None:
            manager.unload(model_id, device=device)

        torch.cuda.empty_cache()

        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Insufficient GPU memory for the selected model.",
        ) from error

    except Exception as error:
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=f"Detection failed: {type(error).__name__}: {error}",
        ) from error

    finally:
        if temporary_path is not None:
            temporary_path.unlink(missing_ok=True)

        close_upload_file(file)


@router.post("/api/explain/temporal", response_model=TemporalAnalysisResponse, tags=["Explainability"])
def analyze_temporal(
    request: Request,
    model_id: Annotated[str, Form(description="Registered model ID.")],
    file: Annotated[UploadFile, File(description="Audio file to analyze.")],
    device: Annotated[str | None, Form(description="Optional inference device, such as cuda:0 or cpu.")] = None,
    window_seconds: Annotated[float, Form(description="Temporal occlusion window size in seconds.")] = 1.0,
) -> TemporalAnalysisResponse:
    manager = get_model_manager(request)
    temporary_path: Path | None = None

    if not 0.0 < window_seconds <= 4.0:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="window_seconds must be greater than 0 and no greater than 4 seconds.",
        )

    try:
        temporary_path = save_upload_file(file)

        result = manager.analyze_temporal(
            model_id=model_id,
            audio_path=temporary_path,
            device=device,
            window_seconds=window_seconds,
        )

        return result

    except HTTPException:
        raise

    except AudioDecodeError as error:
        raise HTTPException(
            status_code=status.HTTP_415_UNSUPPORTED_MEDIA_TYPE,
            detail=str(error),
        ) from error

    except ValueError as error:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=str(error),
        ) from error

    except FileNotFoundError as error:
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=str(error),
        ) from error

    except torch.cuda.OutOfMemoryError as error:
        if device is not None:
            manager.unload(model_id, device=device)

        torch.cuda.empty_cache()

        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Insufficient GPU memory for temporal analysis.",
        ) from error

    except Exception as error:
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=f"Temporal analysis failed: {type(error).__name__}: {error}",
        ) from error

    finally:
        if temporary_path is not None:
            temporary_path.unlink(missing_ok=True)

        close_upload_file(file)