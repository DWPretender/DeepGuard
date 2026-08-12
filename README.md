# DeepGuard

> An agent-enhanced audio deepfake detection and analysis platform built with Spring Boot, Spring AI, FastAPI, PyTorch, and Vue 3.

DeepGuard is an end-to-end audio deepfake analysis system that integrates **selectable open-source pretrained detectors** behind a unified inference interface. It combines model inference, adaptive multi-model review, temporal evidence analysis, speech transcription, and an AI assistant in a single web application.

### Detection Workspace

![DeepGuard Overview](docs/images/overview.png)

### Detection Result

![Detection Result](docs/images/detection-result.png)

### Temporal Evidence

![Temporal Evidence](docs/images/temporal-evidence.png)

### AI Assistant

![AI Assistant](docs/images/agent-assistant.png)

> **Note**
> DeepGuard does **not** redistribute third-party pretrained model weights. Model implementations and pretrained weights remain subject to their original licenses and terms of use.

## Highlights

- **Unified detector interface** for multiple open-source pretrained audio deepfake detection models
- **Runtime model selection** and configurable CPU / CUDA inference devices
- **Single-model detection**, **adaptive review**, and **multi-model majority voting**
- **Temporal evidence analysis** based on audio time-region occlusion
- **Interactive waveform visualization** with analyzed and unanalyzed regions
- **Speech transcription** through a local ASR service
- **Spring AI Agent** with tool calling for detection-result and temporal-evidence interpretation
- **Session-aware conversation memory** for multi-turn follow-up questions
- Clear separation between **structured model evidence** and **LLM-generated natural-language explanation**

## Architecture

```mermaid
flowchart LR
    U[User] --> V[Vue 3 Frontend]
    V --> S[Spring Boot Backend]
    S --> A[Spring AI Agent]
    A --> O[Ollama / Local LLM]
    S --> F[FastAPI Inference Service]
    F --> M[Open-source Pretrained Detectors]
    F --> T[Temporal Occlusion Analysis]
    F --> R[Speech Transcription]
    M --> G[PyTorch / CUDA]
    T --> G
    R --> G
```

### Responsibility Boundary

| Layer | Responsibility |
|---|---|
| Vue 3 | Upload, configuration, visualization, result presentation, assistant UI |
| Spring Boot | Session management, temporary file management, business orchestration, model/device selection, adaptive review |
| Spring AI | Tool calling, conversation memory, structured-result interpretation |
| FastAPI | Model loading, audio preprocessing, detector inference, temporal analysis, transcription |
| PyTorch / CUDA | Neural network execution |

## Detection Strategies

DeepGuard provides three inference strategies.

### Single Model

Runs only the currently selected primary detector.

### Adaptive Review

Runs the primary detector first. If the prediction is close to the configured decision boundary, DeepGuard automatically requests additional detector outputs and performs a majority-vote review.

### Multi-Model Voting

Runs the user-selected detector set and derives the final label from majority voting.

Multi-model voting is treated as **label-level consensus**, not as a calibrated probability. The probability bars displayed in the interface remain explicitly associated with the primary model output.

## Temporal Evidence

DeepGuard provides time-level model sensitivity analysis through **Temporal Occlusion**.

For each valid audio region, the system masks a time segment and runs the detector again. The influence of the region is measured by the change in the probability of the baseline predicted class.

```text
impact = baseline_probability - masked_probability
```

A positive impact means masking the region reduces support for the baseline prediction. A negative impact means masking the region increases support for the baseline prediction.

Temporal evidence represents **model sensitivity**, not causal proof that a specific interval contains a deepfake artifact.

## AI Assistant

The assistant is implemented with Spring AI and is designed around structured backend tools rather than unrestricted LLM reasoning.

Typical capabilities include:

- explaining the current detection decision
- distinguishing primary-model output from multi-model voting
- answering follow-up questions about temporal evidence
- maintaining recent conversation context inside the same analysis session

Business-critical facts such as model IDs, file IDs, device selection, vote counts, probabilities, and temporal-evidence values are managed by backend code. The LLM is used primarily for intent understanding and natural-language explanation.

## Speech Transcription

DeepGuard includes local speech transcription as an auxiliary analysis function.

The ASR component is independent from the deepfake decision pipeline. Transcript semantics are **not** used as evidence for determining whether an audio sample is real or fake.

The ASR model can be configured through an environment variable:

```bash
export DEEPGUARD_ASR_MODEL=/path/to/faster-whisper-model
```

For offline environments, use a locally downloaded compatible model directory.

## Repository Structure

```text
DeepGuard/
├── deepguard-server/       # Spring Boot + Spring AI backend
├── deepguard-web/          # Vue 3 frontend
├── deepguard-inference/    # FastAPI + PyTorch inference service
├── docs/
│   └── images/             # README screenshots / diagrams
├── README.md
├── LICENSE
└── .gitignore
```

## Getting Started

### 1. Frontend

```bash
cd deepguard-web
npm install
npm run dev
```

### 2. Spring Boot Backend

```bash
cd deepguard-server
./mvnw spring-boot:run
```

On Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

Configure the inference-service URL and local LLM settings through Spring configuration or environment variables before starting the backend.

### 3. FastAPI Inference Service

```bash
cd deepguard-inference
pip install -r requirements.txt
uvicorn app.main:app --host 127.0.0.1 --port 8000 --workers 1
```

The exact Python / CUDA environment depends on the detector implementations and pretrained weights you choose to use.

### 4. Local LLM

Configure an Ollama-compatible local chat model for Spring AI, then start Ollama before using the AI assistant.

## Configuration

A typical local configuration separates public defaults from machine-specific settings.

Example:

```yaml
deepguard:
  inference:
    base-url: http://127.0.0.1:18000
  storage:
    audio-directory: ./data/uploads
    audio-ttl-minutes: 30
```

Do not commit API keys, private credentials, personal server paths, model weights, or uploaded user audio.

## Pretrained Models

DeepGuard is intended to work with **selectable open-source pretrained audio deepfake detectors** through a unified model registry and inference interface.

Pretrained weights are intentionally excluded from this repository because:

1. model files can be large;
2. redistribution permissions differ between upstream projects;
3. users should obtain weights from the corresponding official project or release source;
4. each third-party model remains governed by its own license.

Before adding a detector, verify the upstream repository's license, model-weight terms, attribution requirements, and allowed usage.

## Screenshots

Place project screenshots in:

```text
docs/images/
```

Recommended README images:

```text
docs/images/overview.png
docs/images/detection-result.png
docs/images/temporal-evidence.png
docs/images/agent-assistant.png
```

After adding them, you can enable image sections such as:

```markdown
![DeepGuard Overview](docs/images/overview.png)
```

## Security and Privacy Notes

- Uploaded audio is treated as temporary analysis data.
- Temporary upload directories are excluded from Git.
- Secrets and local environment files should never be committed.
- Model predictions are auxiliary signals and should not be treated as definitive authenticity judgments.

## Development Status

DeepGuard is currently a portfolio and research-oriented engineering project. The system focuses on demonstrating a complete AI application workflow across frontend interaction, Java backend orchestration, Python inference, model explainability, and LLM-assisted interpretation.

## Third-Party Components

DeepGuard depends on open-source libraries and may integrate third-party model implementations and pretrained weights.

The MIT License in this repository applies only to original DeepGuard source code that is eligible to be licensed by the repository author. It does **not** relicense third-party code, model architectures, datasets, pretrained weights, or other assets. Those components remain subject to their respective licenses and terms.

## License

DeepGuard's original source code is released under the [MIT License](LICENSE).

Third-party components and pretrained model weights remain subject to their original licenses.
