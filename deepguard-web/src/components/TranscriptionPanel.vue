<script setup>
import { computed, ref, watch } from 'vue'
import { transcribeAudio } from '../api/deepguard'
import { useLanguage } from '../i18n'

const props = defineProps({
  sessionId: { type: String, required: true },
  fileId: { type: String, default: '' },
  filename: { type: String, default: '' },
  device: { type: String, default: 'cuda:0' }
})

const { t } = useLanguage()
const loading = ref(false)
const errorMessage = ref('')
const result = ref(null)

const hasAudio = computed(() => Boolean(props.fileId))
const segments = computed(() => Array.isArray(result.value?.segments) ? result.value.segments : [])

function formatTime(seconds) {
  const value = Number(seconds || 0)
  const minutes = Math.floor(value / 60)
  const remainder = value - minutes * 60
  return `${String(minutes).padStart(2, '0')}:${remainder.toFixed(1).padStart(4, '0')}`
}

async function runTranscription() {
  if (!hasAudio.value || loading.value) return

  loading.value = true
  errorMessage.value = ''

  try {
    result.value = await transcribeAudio(props.sessionId)
  } catch (error) {
    console.error('Audio transcription failed:', error)
    errorMessage.value =
        error.response?.data?.message ||
        error.response?.data?.detail ||
        error.response?.data?.error ||
        t('transcription.error')
  } finally {
    loading.value = false
  }
}

watch(
    () => props.fileId,
    () => {
      result.value = null
      errorMessage.value = ''
    }
)
</script>

<template>
  <section class="transcription-card">
    <div class="transcription-heading">
      <div>
        <span class="eyebrow">{{ t('transcription.eyebrow') }}</span>
        <h3>{{ t('transcription.title') }}</h3>
        <p>{{ t('transcription.description') }}</p>
      </div>

      <span class="device-badge">{{ device }}</span>
    </div>

    <div v-if="!hasAudio" class="transcription-empty">
      <span class="empty-icon">≡</span>
      <div>
        <strong>{{ t('transcription.emptyTitle') }}</strong>
        <p>{{ t('transcription.emptyText') }}</p>
      </div>
    </div>

    <template v-else>
      <div class="audio-row">
        <div>
          <span>{{ t('transcription.currentAudio') }}</span>
          <strong>{{ filename || t('transcription.audioReady') }}</strong>
        </div>
        <button
            type="button"
            class="transcribe-button"
            :disabled="loading"
            @click="runTranscription"
        >
          <span v-if="loading" class="button-spinner"></span>
          {{ loading ? t('transcription.transcribing') : (result ? t('transcription.retranscribe') : t('transcription.action')) }}
        </button>
      </div>

      <div v-if="errorMessage" class="transcription-error">
        {{ errorMessage }}
      </div>

      <div v-if="result" class="transcription-result">
        <div class="result-meta">
          <div>
            <span>{{ t('transcription.language') }}</span>
            <strong>{{ result.language || '-' }}</strong>
          </div>
          <div>
            <span>{{ t('transcription.duration') }}</span>
            <strong>{{ Number(result.duration || 0).toFixed(2) }} s</strong>
          </div>
          <div>
            <span>{{ t('transcription.model') }}</span>
            <strong>{{ result.model || '-' }}</strong>
          </div>
        </div>

        <div class="transcript-text">
          <span>{{ t('transcription.content') }}</span>
          <p>{{ result.text || t('transcription.noSpeech') }}</p>
        </div>

        <details v-if="segments.length" class="segment-details">
          <summary>{{ t('transcription.showSegments', { count: segments.length }) }}</summary>
          <div class="segment-list">
            <div v-for="segment in segments" :key="segment.index" class="segment-row">
              <span>{{ formatTime(segment.start) }}–{{ formatTime(segment.end) }}</span>
              <p>{{ segment.text }}</p>
            </div>
          </div>
        </details>
      </div>
    </template>
  </section>
</template>

<style scoped>
.transcription-card {
  padding: 24px 26px;
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  background: var(--surface);
  box-shadow: var(--shadow);
}

.transcription-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.eyebrow {
  color: var(--muted);
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 1.3px;
}

.transcription-heading h3 {
  margin: 6px 0 5px;
  font-size: 19px;
}

.transcription-heading p {
  margin: 0;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.5;
}

.device-badge {
  flex: 0 0 auto;
  padding: 6px 9px;
  border-radius: 999px;
  background: var(--surface-soft);
  color: var(--muted);
  font-size: 9px;
  font-weight: 750;
}

.transcription-empty {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 18px;
  padding: 16px;
  border: 1px dashed var(--border);
  border-radius: 12px;
  background: #fbfcfd;
}

.empty-icon {
  width: 38px;
  height: 38px;
  display: grid;
  place-items: center;
  border-radius: 10px;
  background: var(--surface-soft);
  color: var(--primary);
  font-size: 20px;
}

.transcription-empty strong,
.audio-row strong {
  display: block;
  color: var(--text);
  font-size: 12px;
}

.transcription-empty p {
  margin: 4px 0 0;
  color: var(--muted);
  font-size: 10px;
}

.audio-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-top: 18px;
  padding-top: 18px;
  border-top: 1px solid var(--border);
}

.audio-row span,
.result-meta span,
.transcript-text > span {
  color: var(--muted);
  font-size: 9px;
}

.transcribe-button {
  min-height: 38px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  padding: 0 15px;
  border: 0;
  border-radius: 9px;
  background: var(--primary);
  color: white;
  font-weight: 750;
  cursor: pointer;
}

.transcribe-button:disabled {
  opacity: 0.5;
  cursor: wait;
}

.button-spinner {
  width: 13px;
  height: 13px;
  border: 2px solid rgba(255,255,255,.35);
  border-top-color: white;
  border-radius: 50%;
  animation: spin .7s linear infinite;
}

.transcription-error {
  margin-top: 12px;
  padding: 10px 12px;
  border: 1px solid #f0cbc8;
  border-radius: 9px;
  background: #fff3f2;
  color: #a92b22;
  font-size: 11px;
}

.transcription-result {
  margin-top: 16px;
}

.result-meta {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.result-meta div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px;
  border-radius: 9px;
  background: var(--surface-soft);
}

.result-meta strong {
  font-size: 11px;
}

.transcript-text {
  margin-top: 12px;
  padding: 14px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: #fbfcfd;
}

.transcript-text p {
  margin: 7px 0 0;
  color: var(--text);
  font-size: 12px;
  line-height: 1.75;
  white-space: pre-wrap;
}

.segment-details {
  margin-top: 10px;
  color: var(--muted);
  font-size: 10px;
}

.segment-details summary {
  cursor: pointer;
}

.segment-list {
  display: flex;
  flex-direction: column;
  gap: 7px;
  margin-top: 10px;
}

.segment-row {
  display: grid;
  grid-template-columns: 90px minmax(0,1fr);
  gap: 10px;
  padding: 9px 10px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: white;
}

.segment-row p {
  margin: 0;
  color: var(--text);
  line-height: 1.5;
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

@media (max-width: 700px) {
  .audio-row {
    align-items: stretch;
    flex-direction: column;
  }

  .result-meta {
    grid-template-columns: 1fr;
  }
}
</style>
