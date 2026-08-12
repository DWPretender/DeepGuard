from __future__ import annotations
import os
import warnings
from contextlib import asynccontextmanager
from collections.abc import AsyncIterator
from fastapi import FastAPI
from app.api.routes import router
from app.services.model_manager import ModelManager
from app.api.transcription_router import router as transcription_router
warnings.filterwarnings("ignore")


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """
    Initialize shared resources when the service starts and release
    model memory when the service shuts down.
    """
    default_device = os.getenv("DEEPGUARD_DEVICE", "cuda:0")

    print(f"Starting DeepGuard inference service on {default_device}")

    app.state.model_manager = ModelManager(default_device=default_device)

    # 此时不主动加载模型，第一次请求时懒加载。
    yield

    print("Shutting down DeepGuard inference service")

    app.state.model_manager.unload_all()


app = FastAPI(title="DeepGuard Inference API", description=("Multi-model audio deepfake detection service."),
              version="0.1.0",
              lifespan=lifespan)

app.include_router(router)

app.include_router(transcription_router)
