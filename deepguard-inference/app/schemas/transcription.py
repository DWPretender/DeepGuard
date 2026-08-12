from pydantic import BaseModel


class TranscriptionSegmentResponse(BaseModel):
    index: int
    start: float
    end: float
    text: str


class TranscriptionResponse(BaseModel):
    text: str
    language: str
    language_probability: float
    duration: float
    device: str
    model: str
    transcription_time_ms: float
    segments: list[TranscriptionSegmentResponse]
