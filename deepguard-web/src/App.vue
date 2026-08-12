<script setup>
import { computed, onMounted, ref } from 'vue'
import { analyzeTemporal, createAgentSession, getAgentSession, runAdaptiveDetection } from './api/deepguard'
import { useLanguage } from './i18n'
import AudioUploader from './components/AudioUploader.vue'
import ModelSelector from './components/ModelSelector.vue'
import DetectionStrategy from './components/DetectionStrategy.vue'
import DeviceSelector from './components/DeviceSelector.vue'
import TranscriptionPanel from './components/TranscriptionPanel.vue'
import AnalysisPanel from './components/AnalysisPanel.vue'
import FloatingAssistant from './components/FloatingAssistant.vue'

const { language, setLanguage, t } = useLanguage()

const session = ref(null)
const loading = ref(false)
const analyzing = ref(false)
const errorMessage = ref('')

const latestDetection = ref(null)
const adaptiveDecision = ref(null)
const assistantExplanation = ref('')

const detectionStrategy = ref({
  mode: 'auto',
  modelIds: [],
  valid: false,
  availableModelCount: 0
})

const temporalAnalysis = ref(null)
const temporalLoading = ref(false)
const temporalError = ref('')
const currentAudioFile = ref(null)

const panelExplanation = computed(() => {
  if (adaptiveDecision.value) {
    return buildDecisionSummary(adaptiveDecision.value)
  }

  return assistantExplanation.value
})

async function initializeSession() {
  loading.value = true
  errorMessage.value = ''

  try {
    const result = await createAgentSession()
    session.value = result
    sessionStorage.setItem('deepguard_session_id', result.session_id)
  } catch (error) {
    console.error('Failed to create DeepGuard session:', error)
    errorMessage.value = t('app.backendError')
  } finally {
    loading.value = false
  }
}

function resetTemporalAnalysis() {
  temporalAnalysis.value = null
  temporalError.value = ''
}

function resetDetectionResult() {
  latestDetection.value = null
  adaptiveDecision.value = null
  assistantExplanation.value = ''
  resetTemporalAnalysis()
}

function handleStrategyChanged(strategy) {
  /*
   * 切换检测策略只是在修改“下一次检测”的配置，
   * 不应该清空当前已经完成的检测结果。
   *
   * 例如用户先完成 Single Model 检测，
   * 然后切换到 Auto Review 进行下一次复核准备，
   * 页面仍然保留上一轮结果，直到用户真正点击“开始检测”。
   */
  detectionStrategy.value = strategy
}

function displayDecisionLabel(label) {
  const normalized = String(label || '').toLowerCase()
  if (normalized === 'fake') return t('common.fake')
  if (normalized === 'real') return t('common.real')
  return t('common.inconclusive')
}

function buildDecisionSummary(decision) {
  if (!decision) return ''

  const primary = decision.primary_detection
  const label = String(decision.label || primary?.label || '').toLowerCase()
  const labelText = displayDecisionLabel(label)

  if (decision.decision_mode === 'majority_vote') {
    if (label === 'inconclusive') {
      return t('app.summaryTie')
    }

    const key = decision.mode === 'auto'
        ? 'app.summaryAutoEnsemble'
        : 'app.summaryManualEnsemble'

    return t(key, {
      total: decision.total_votes,
      fake: decision.fake_votes,
      real: decision.real_votes,
      label: labelText
    })
  }

  if (!primary) return ''

  const probability = label === 'fake'
      ? Number(primary.fake_probability) * 100
      : Number(primary.real_probability) * 100

  return t('app.summarySingle', {
    model: primary.model_id,
    label: labelText,
    probability: probability.toFixed(2)
  })
}

async function handleUploadSuccess(payload) {
  currentAudioFile.value = payload.file
  resetDetectionResult()

  try {
    session.value = await getAgentSession(session.value.session_id)
  } catch (error) {
    console.error('Failed to refresh session:', error)
  }
}

function handleModelUpdated(updatedSession) {
  session.value = updatedSession
  resetDetectionResult()
}

function handleDeviceUpdated(updatedSession) {
  // 设备切换只影响下一次推理位置，不清空当前已经完成的检测结果。
  // 结果卡片仍显示它实际执行时返回的 detection.device。
  session.value = updatedSession
}

async function runDetection() {
  if (
      !session.value?.latest_file_id ||
      analyzing.value ||
      !detectionStrategy.value.valid
  ) return

  analyzing.value = true
  errorMessage.value = ''
  assistantExplanation.value = ''
  resetTemporalAnalysis()

  try {
    const result = await runAdaptiveDetection(
        session.value.session_id,
        detectionStrategy.value.mode,
        detectionStrategy.value.modelIds
    )

    adaptiveDecision.value = result
    latestDetection.value = result.primary_detection || null
  } catch (error) {
    console.error('Detection failed:', error)

    errorMessage.value =
        error.response?.data?.message ||
        error.response?.data?.detail ||
        error.response?.data?.error ||
        t('app.detectError')
  } finally {
    analyzing.value = false
  }
}

async function runTemporalAnalysis() {
  if (!session.value?.latest_file_id || temporalLoading.value) return

  temporalLoading.value = true
  temporalError.value = ''

  try {
    temporalAnalysis.value = await analyzeTemporal(session.value.session_id)
  } catch (error) {
    console.error('Temporal analysis failed:', error)
    temporalError.value =
        error.response?.data?.message ||
        error.response?.data?.detail ||
        t('app.temporalError')
  } finally {
    temporalLoading.value = false
  }
}

function handleAssistantAnalysis(payload) {
  if (payload?.detection) {
    adaptiveDecision.value = null

    if (temporalAnalysis.value?.model_id !== payload.detection.model_id) {
      resetTemporalAnalysis()
    }

    latestDetection.value = payload.detection
  }

  if (payload?.answer) {
    assistantExplanation.value = payload.answer
  }
}

onMounted(initializeSession)
</script>

<template>
  <div class="app-shell">
    <header class="topbar">
      <div class="brand">
        <div class="brand-logo">D</div>
        <div>
          <h1>DeepGuard</h1>
          <p>{{ t('app.subtitle') }}</p>
        </div>
      </div>

      <div class="topbar-actions">
        <div class="language-switch" role="group" aria-label="Language">
          <button
              type="button"
              :class="{ active: language === 'zh' }"
              @click="setLanguage('zh')"
          >
            中文
          </button>
          <button
              type="button"
              :class="{ active: language === 'en' }"
              @click="setLanguage('en')"
          >
            EN
          </button>
        </div>

        <div v-if="session" class="system-status">
          <span class="status-dot"></span>
          {{ t('app.online') }}
        </div>
      </div>
    </header>

    <main class="page">
      <div v-if="loading" class="loading-state">
        <div class="spinner"></div>
        <span>{{ t('app.connecting') }}</span>
      </div>

      <div v-else-if="!session" class="error-state">
        {{ errorMessage }}
      </div>

      <template v-else>
        <section class="page-heading">
          <div>
            <span class="eyebrow">{{ t('app.eyebrow') }}</span>
            <h2>{{ t('app.title') }}</h2>
            <p>{{ t('app.description') }}</p>
          </div>
        </section>

        <section class="control-grid">
          <div class="left-control-stack">
            <AudioUploader
                :session-id="session.session_id"
                @upload-success="handleUploadSuccess"
            />

            <TranscriptionPanel
                :session-id="session.session_id"
                :file-id="session.latest_file_id || ''"
                :filename="currentAudioFile?.name || ''"
                :device="session.device"
            />
          </div>

          <section class="setup-card">
            <div class="card-heading">
              <span class="eyebrow">{{ t('app.configEyebrow') }}</span>
              <h3>{{ t('app.configTitle') }}</h3>
              <p>{{ t('app.configDescription') }}</p>
            </div>

            <div class="selector-grid">
              <ModelSelector
                  :session-id="session.session_id"
                  :current-model="session.model_id"
                  :disabled="analyzing"
                  @model-updated="handleModelUpdated"
              />

              <DeviceSelector
                  :session-id="session.session_id"
                  :current-device="session.device"
                  :disabled="analyzing"
                  @device-updated="handleDeviceUpdated"
              />
            </div>

            <DetectionStrategy
                :primary-model="session.model_id"
                :disabled="analyzing"
                @strategy-change="handleStrategyChanged"
            />

            <div class="audio-status">
              <div>
                <span class="field-label">{{ t('app.currentAudio') }}</span>
                <strong>
                  {{ session.latest_file_id ? t('app.audioReady') : t('app.noAudio') }}
                </strong>
              </div>

              <span class="status-badge" :class="{ ready: session.latest_file_id }">
                {{ session.latest_file_id ? t('app.ready') : t('app.empty') }}
              </span>
            </div>

            <button
                class="analyze-button"
                :disabled="!session.latest_file_id || analyzing || !detectionStrategy.valid"
                @click="runDetection"
            >
              <span v-if="analyzing" class="button-spinner"></span>
              {{ analyzing ? t('app.analyzing') : t('app.analyze') }}
            </button>

            <p class="analyze-hint">{{ t('app.analyzeHint') }}</p>

            <details class="technical-details">
              <summary>{{ t('app.technical') }}</summary>
              <div class="technical-item">
                <span>{{ t('app.session') }}</span>
                <strong>{{ session.session_id.slice(0, 8) }}...</strong>
              </div>
            </details>
          </section>
        </section>

        <div v-if="errorMessage" class="request-error">
          {{ errorMessage }}
        </div>

        <AnalysisPanel
            :detection="latestDetection"
            :decision="adaptiveDecision"
            :explanation="panelExplanation"
            :analyzing="analyzing"
            :has-audio="Boolean(session.latest_file_id)"
            :audio-file="currentAudioFile"
            :temporal-analysis="temporalAnalysis"
            :temporal-loading="temporalLoading"
            :temporal-error="temporalError"
            @request-temporal-analysis="runTemporalAnalysis"
        />
      </template>
    </main>

    <FloatingAssistant
        v-if="session"
        :session-id="session.session_id"
        @analysis-updated="handleAssistantAnalysis"
    />
  </div>
</template>

<style scoped>
.app-shell {
  min-height: 100vh;
  background:
    radial-gradient(circle at 8% 0%, rgba(218, 226, 234, .48), transparent 26%),
    radial-gradient(circle at 92% 4%, rgba(230, 235, 240, .58), transparent 24%),
    linear-gradient(180deg, #f8fafb 0%, #f3f6f8 56%, #f6f8fa 100%);
}

.topbar {
  height: 76px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 38px;
  border-bottom: 1px solid rgba(219, 225, 231, .78);
  background: rgba(249, 251, 252, .82);
  backdrop-filter: blur(22px) saturate(145%);
  position: sticky;
  top: 0;
  z-index: 20;
}

.brand,
.topbar-actions {
  display: flex;
  align-items: center;
}

.brand {
  gap: 12px;
}

.topbar-actions {
  gap: 12px;
}

.brand-logo {
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  border-radius: 13px;
  background: linear-gradient(145deg, #111922 0%, #27323c 100%);
  color: white;
  font-size: 19px;
  font-weight: 760;
  box-shadow: 0 8px 18px rgba(18, 27, 36, .16), inset 0 1px 0 rgba(255,255,255,.12);
}

.brand h1 {
  margin: 0;
  font-size: 20px;
  letter-spacing: -0.4px;
}

.brand p {
  margin: 3px 0 0;
  color: var(--muted);
  font-size: 11px;
}

.language-switch {
  display: flex;
  padding: 3px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--surface-soft);
}

.language-switch button {
  min-width: 42px;
  height: 28px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--muted);
  font-size: 10px;
  font-weight: 750;
  cursor: pointer;
}

.language-switch button.active {
  background: white;
  color: var(--text);
  box-shadow: 0 1px 4px rgba(17, 24, 39, 0.08);
}

.system-status {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border: 1px solid #cbe8d5;
  border-radius: 999px;
  background: #f1faf4;
  color: #17703b;
  font-size: 11px;
  font-weight: 700;
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #25a55a;
}

.page {
  width: min(1400px, calc(100% - 52px));
  margin: 0 auto;
  padding: 40px 0 108px;
}

.page-heading {
  margin-bottom: 24px;
}

.eyebrow {
  color: var(--muted);
  font-size: 10px;
  font-weight: 800;
  letter-spacing: 1.4px;
}

.page-heading h2 {
  margin: 8px 0 7px;
  font-size: 31px;
  font-weight: 720;
  letter-spacing: -1.05px;
}

.page-heading p {
  max-width: 720px;
  margin: 0;
  color: var(--muted);
  line-height: 1.6;
}

.control-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.08fr) minmax(380px, 0.92fr);
  gap: 22px;
  align-items: start;
}

.left-control-stack {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.selector-grid {
  display: grid;
  grid-template-columns: minmax(0, .95fr) minmax(0, 1.05fr);
  gap: 16px;
  margin-top: 2px;
}

.setup-card {
  position: relative;
  overflow: visible;
  padding: 28px;
  border: 1px solid rgba(217, 224, 230, .88);
  border-radius: 20px;
  background: linear-gradient(180deg, rgba(255,255,255,.98) 0%, rgba(252,253,254,.98) 100%);
  box-shadow: 0 18px 52px rgba(23, 32, 42, .07), 0 2px 8px rgba(23, 32, 42, .025);
}

.card-heading {
  margin-bottom: 21px;
}

.card-heading h3 {
  margin: 7px 0 5px;
  font-size: 21px;
  font-weight: 720;
  letter-spacing: -.45px;
}

.card-heading p {
  margin: 0;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.55;
}

.audio-status {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-top: 20px;
  padding-top: 18px;
  border-top: 1px solid var(--border);
}

.audio-status > div {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.field-label {
  color: var(--muted);
  font-size: 11px;
}

.audio-status strong {
  font-size: 13px;
}

.status-badge {
  padding: 6px 9px;
  border-radius: 999px;
  background: #f0f2f4;
  color: var(--muted);
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 0.6px;
}

.status-badge.ready {
  background: #e8f8ee;
  color: #17713b;
}

.analyze-button {
  width: 100%;
  min-height: 50px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 9px;
  margin-top: 22px;
  border: 1px solid rgba(255,255,255,.05);
  border-radius: 13px;
  background: linear-gradient(135deg, #111a23 0%, #26313b 100%);
  color: white;
  font-family: var(--deepguard-font);
  font-size: 13px;
  font-weight: 720;
  letter-spacing: .05px;
  cursor: pointer;
  box-shadow: 0 10px 22px rgba(18, 27, 36, .12), inset 0 1px 0 rgba(255,255,255,.08);
  transition: transform .16s ease, box-shadow .16s ease, opacity .16s ease;
}

.analyze-button:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 14px 28px rgba(18, 27, 36, .16), inset 0 1px 0 rgba(255,255,255,.1);
}

.analyze-button:disabled {
  opacity: 0.38;
  cursor: not-allowed;
}

.analyze-hint {
  margin: 8px 0 0;
  color: var(--muted);
  font-size: 10px;
  text-align: center;
}

.button-spinner,
.spinner {
  width: 15px;
  height: 15px;
  border: 2px solid rgba(255, 255, 255, 0.35);
  border-top-color: white;
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
}

.technical-details {
  margin-top: 19px;
  padding-top: 15px;
  border-top: 1px solid var(--border);
}

.technical-details summary {
  color: var(--muted);
  font-size: 11px;
  cursor: pointer;
}

.technical-item {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  margin-top: 10px;
  font-size: 11px;
}

.technical-item span {
  color: var(--muted);
}

.request-error {
  margin-top: 18px;
  padding: 13px 15px;
  border: 1px solid #f0cbc8;
  border-radius: 10px;
  background: #fff3f2;
  color: #a92b22;
  font-size: 12px;
}

.loading-state,
.error-state {
  min-height: 440px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 11px;
  color: var(--muted);
}

.loading-state .spinner {
  border-color: #d5d9dd;
  border-top-color: var(--primary);
}

.error-state {
  color: #a92b22;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 960px) {
  .control-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 640px) {
  .topbar {
    height: 70px;
    padding: 0 16px;
  }

  .brand p,
  .system-status {
    display: none;
  }

  .page {
    width: calc(100% - 28px);
    padding-top: 24px;
  }

  .page-heading h2 {
    font-size: 25px;
  }
}
</style>

<style scoped>
@media (max-width: 900px) { .selector-grid { grid-template-columns: 1fr; } }
</style>

<style>
:root {
  --deepguard-font: "Microsoft YaHei UI", "Microsoft YaHei", "PingFang SC", "Noto Sans CJK SC", "Segoe UI", Arial, sans-serif;
  --text: #151e27;
  --muted: #697581;
  --border: #dfe5ea;
  --surface: #ffffff;
  --surface-soft: #f4f7f9;
  --primary: #18222c;
  --radius-lg: 20px;
  --shadow: 0 18px 52px rgba(23, 32, 42, .065), 0 2px 8px rgba(23, 32, 42, .025);
}

html,
body,
button,
input,
textarea {
  font-family: var(--deepguard-font);
}

html,
body {
  margin: 0;
  color: var(--text);
  background: #f5f7f9;
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
  text-rendering: optimizeLegibility;
  font-synthesis: none;
}

button,
input,
textarea {
  font: inherit;
  letter-spacing: normal;
}

* {
  box-sizing: border-box;
}

::selection {
  background: rgba(34, 46, 57, .14);
}
</style>

