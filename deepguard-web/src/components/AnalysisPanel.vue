<script setup>
import { computed, ref } from 'vue'
import WaveformPanel from './WaveformPanel.vue'
import { useLanguage } from '../i18n'

const props = defineProps({
  detection: { type: Object, default: null },
  decision: { type: Object, default: null },
  explanation: { type: String, default: '' },
  analyzing: { type: Boolean, default: false },
  hasAudio: { type: Boolean, default: false },
  audioFile: { type: Object, default: null },
  temporalAnalysis: { type: Object, default: null },
  temporalLoading: { type: Boolean, default: false },
  temporalError: { type: String, default: '' }
})

const emit = defineEmits(['request-temporal-analysis'])
const { t } = useLanguage()
const activeTab = ref('overview')

const primaryLabel = computed(() => String(props.detection?.label || '').toLowerCase())
const isEnsembleDecision = computed(() => props.decision?.decision_mode === 'majority_vote')

const normalizedLabel = computed(() => {
  if (isEnsembleDecision.value) {
    return String(props.decision?.label || '').toLowerCase()
  }
  return primaryLabel.value
})

const targetProbability = computed(() => {
  if (!props.detection) return null
  return primaryLabel.value === 'fake'
      ? props.detection.fake_probability
      : props.detection.real_probability
})

const winningVotes = computed(() => {
  if (!isEnsembleDecision.value) return null
  if (normalizedLabel.value === 'fake') return props.decision.fake_votes
  if (normalizedLabel.value === 'real') return props.decision.real_votes
  return null
})

const decisionModeLabel = computed(() => {
  if (!props.decision) return t('result.singleMode')
  if (props.decision.decision_mode === 'majority_vote') return t('result.votingMode')
  if (props.decision.mode === 'auto') return t('result.autoSingleMode')
  return t('result.singleMode')
})

const displayLabel = computed(() => labelText(normalizedLabel.value))
const resultModelLabel = computed(() => isEnsembleDecision.value ? t('result.decisionSource') : t('result.model'))
const resultModelValue = computed(() => {
  if (!isEnsembleDecision.value) return props.detection?.model_id || '-'
  return t('result.ensembleModelDisplay', { count: props.decision?.total_votes || 0 })
})
const inferenceTimeLabel = computed(() => isEnsembleDecision.value ? t('result.primaryInferenceTime') : t('result.inferenceTime'))
const verdictCaption = computed(() => {
  if (isEnsembleDecision.value) return t('result.ensembleDecision')
  if (props.decision?.mode === 'auto') return t('result.autoSinglePrediction')
  return t('result.modelPrediction')
})

function labelText(label) {
  if (label === 'fake') return t('common.fake')
  if (label === 'real') return t('common.real')
  return t('common.inconclusive')
}

function formatProbability(value) {
  if (value === null || value === undefined) return '-'
  return `${(Number(value) * 100).toFixed(2)}%`
}

function probabilityWidth(value) {
  if (value === null || value === undefined) return '0%'
  const percentage = Math.max(0, Math.min(100, Number(value) * 100))
  return `${percentage}%`
}

function formatTime(value) {
  if (value === null || value === undefined) return '-'
  return `${Number(value).toFixed(2)} ms`
}

function voteProbability(vote) {
  if (!vote) return null
  return String(vote.label || '').toLowerCase() === 'fake'
      ? vote.fake_probability
      : vote.real_probability
}

function setTab(tab) {
  activeTab.value = tab
}

function requestTemporalAnalysis() {
  emit('request-temporal-analysis')
}
</script>

<template>
  <section class="analysis-panel">
    <div class="analysis-heading">
      <div>
        <span class="eyebrow">{{ t('result.eyebrow') }}</span>
        <h2>{{ t('result.title') }}</h2>
      </div>
    </div>

    <div v-if="analyzing" class="empty-state">
      <div class="analysis-loader">
        <span></span><span></span><span></span>
      </div>
      <h3>{{ t('result.analyzingTitle') }}</h3>
      <p>{{ t('result.analyzingText') }}</p>
    </div>

    <div v-else-if="!detection" class="empty-state">
      <div class="empty-icon">⌁</div>
      <h3>{{ hasAudio ? t('result.readyTitle') : t('result.emptyTitle') }}</h3>
      <p>{{ hasAudio ? t('result.readyText') : t('result.emptyText') }}</p>
    </div>

    <template v-else>
      <div class="result-summary">
        <div class="verdict-card" :class="normalizedLabel">
          <span class="verdict-caption">
            {{ verdictCaption }}
          </span>

          <strong class="verdict-label">{{ displayLabel }}</strong>

          <span class="verdict-probability">
            <template v-if="isEnsembleDecision">
              <span v-if="winningVotes !== null">{{ winningVotes }} / {{ decision.total_votes }}</span>
              <span v-else>—</span>
            </template>
            <template v-else>{{ formatProbability(targetProbability) }}</template>
          </span>

          <small>{{ isEnsembleDecision ? t('result.majorityVote') : detection.model_id }}</small>
        </div>

        <div class="probability-card">
          <div v-if="isEnsembleDecision" class="primary-output-label">
            {{ t('result.primaryOutput') }} · {{ detection.model_id }}
          </div>

          <div class="probability-row">
            <div class="probability-heading">
              <span>{{ t('result.realProbability') }}</span>
              <strong>{{ formatProbability(detection.real_probability) }}</strong>
            </div>
            <div class="progress-track">
              <div class="progress-value real" :style="{ width: probabilityWidth(detection.real_probability) }"></div>
            </div>
          </div>

          <div class="probability-row">
            <div class="probability-heading">
              <span>{{ t('result.fakeProbability') }}</span>
              <strong>{{ formatProbability(detection.fake_probability) }}</strong>
            </div>
            <div class="progress-track">
              <div class="progress-value fake" :style="{ width: probabilityWidth(detection.fake_probability) }"></div>
            </div>
          </div>

          <div class="metadata">
            <div>
              <span>{{ resultModelLabel }}</span>
              <strong>{{ resultModelValue }}</strong>
            </div>
            <div>
              <span>{{ inferenceTimeLabel }}</span>
              <strong>{{ formatTime(detection.inference_time_ms) }}</strong>
            </div>
            <div>
              <span>{{ t('result.device') }}</span>
              <strong>{{ detection.device }}</strong>
            </div>
          </div>
        </div>
      </div>

      <section v-if="isEnsembleDecision" class="consensus-card">
        <div class="consensus-heading">
          <div>
            <span>{{ t('result.consensus') }}</span>
            <strong>{{ t('result.voteSummary', { fake: decision.fake_votes, real: decision.real_votes }) }}</strong>
          </div>
          <div class="consensus-badge">
            {{ t('result.modelCount', { count: decision.total_votes }) }}
          </div>
        </div>

        <div class="vote-list">
          <div v-for="vote in decision.votes" :key="vote.model_id" class="vote-row">
            <div class="vote-model">
              <strong>{{ vote.model_id }}</strong>
              <small>{{ formatTime(vote.inference_time_ms) }}</small>
            </div>

            <span :class="['vote-label', String(vote.label).toLowerCase()]">
              {{ labelText(String(vote.label).toLowerCase()) }}
            </span>

            <strong class="vote-probability">{{ formatProbability(voteProbability(vote)) }}</strong>
          </div>
        </div>

        <p class="consensus-note">
          {{ t('result.consensusNote', { model: detection.model_id }) }}
        </p>
      </section>

      <div v-if="explanation" class="agent-explanation">
        <div class="explanation-icon">✦</div>
        <div>
          <span>{{ t('result.summary') }}</span>
          <p>{{ explanation }}</p>
        </div>
      </div>

      <nav class="analysis-tabs">
        <button :class="{ active: activeTab === 'overview' }" @click="setTab('overview')">
          {{ t('result.overview') }}
        </button>
        <button :class="{ active: activeTab === 'waveform' }" @click="setTab('waveform')">
          {{ t('result.waveform') }}
        </button>
      </nav>

      <div class="tab-content">
        <div v-if="activeTab === 'overview'" class="overview-content">
          <div class="overview-item">
            <span>{{ t('result.filename') }}</span>
            <strong>{{ detection.filename }}</strong>
          </div>

          <div class="overview-item">
            <span>{{ t('result.finalPrediction') }}</span>
            <strong>{{ displayLabel }}</strong>
          </div>

          <div class="overview-item">
            <span>{{ t('result.primaryModel') }}</span>
            <strong>{{ detection.model_id }}</strong>
          </div>

          <div class="overview-item">
            <span>{{ t('result.decisionMode') }}</span>
            <strong>{{ decisionModeLabel }}</strong>
          </div>

          <div v-if="isEnsembleDecision" class="overview-item">
            <span>{{ t('result.voteResult') }}</span>
            <strong>{{ t('result.voteSummary', { fake: decision.fake_votes, real: decision.real_votes }) }}</strong>
          </div>

          <!-- Execution Mode intentionally removed: it is internal model metadata and adds no user value. -->

          <div class="overview-item">
            <span>{{ t('result.temporalEvidence') }}</span>
            <strong>{{ temporalAnalysis ? t('common.generated') : t('common.notGenerated') }}</strong>
          </div>

          <div v-if="temporalAnalysis" class="overview-item">
            <span>{{ t('result.analyzedRegion') }}</span>
            <strong>{{ Number(temporalAnalysis.analysis_duration).toFixed(2) }} s</strong>
          </div>
        </div>

        <WaveformPanel
            v-else-if="activeTab === 'waveform'"
            :audio-file="audioFile"
            :temporal-analysis="temporalAnalysis"
            :temporal-loading="temporalLoading"
            :temporal-error="temporalError"
            @request-temporal-analysis="requestTemporalAnalysis"
        />

      </div>

      <p class="disclaimer">
        {{ isEnsembleDecision ? t('result.ensembleDisclaimer') : t('result.singleDisclaimer') }}
      </p>
    </template>
  </section>
</template>

<style scoped>
.analysis-panel {
  margin-top: 24px;
  padding: 27px;
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  background: var(--surface);
  box-shadow: var(--shadow);
}

.analysis-heading {
  display: flex;
  justify-content: space-between;
  margin-bottom: 23px;
}

.eyebrow {
  color: var(--muted);
  font-size: 10px;
  font-weight: 800;
  letter-spacing: 1.5px;
}

.analysis-heading h2 {
  margin: 6px 0 0;
  font-size: 23px;
  letter-spacing: -0.4px;
}

.empty-state {
  min-height: 280px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: var(--muted);
  text-align: center;
}

.empty-icon {
  width: 52px;
  height: 52px;
  display: grid;
  place-items: center;
  border: 1px solid var(--border);
  border-radius: 15px;
  background: var(--surface-soft);
  color: var(--primary);
  font-size: 27px;
}

.empty-state h3 {
  margin: 17px 0 6px;
  color: var(--text);
  font-size: 17px;
}

.empty-state p {
  margin: 0;
  font-size: 13px;
}

.analysis-loader {
  display: flex;
  gap: 6px;
}

.analysis-loader span {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--primary);
  animation: pulse 1.2s infinite ease-in-out;
}

.analysis-loader span:nth-child(2) { animation-delay: 0.15s; }
.analysis-loader span:nth-child(3) { animation-delay: 0.3s; }

.result-summary {
  display: grid;
  grid-template-columns: 260px minmax(0, 1fr);
  gap: 20px;
}

.verdict-card {
  min-height: 205px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 25px;
  border-radius: 18px;
  border: 1px solid transparent;
}

.verdict-card.real {
  background: linear-gradient(145deg, #eef9f2 0%, #e8f6ed 100%);
  border-color: #d4eadc;
  color: #16683a;
}

.verdict-card.fake {
  background: linear-gradient(145deg, #fff3f2 0%, #fdeceb 100%);
  border-color: #f2d7d4;
  color: #a52b23;
}

.verdict-card.inconclusive,
.verdict-card:not(.real):not(.fake) {
  background: #f3f4f6;
  color: #5d6670;
}

.verdict-caption {
  font-size: 10px;
  font-weight: 800;
  letter-spacing: 1px;
  opacity: 0.7;
}

.verdict-label {
  margin-top: 10px;
  font-size: 30px;
}

.verdict-probability {
  margin-top: 4px;
  font-size: 22px;
  font-weight: 750;
}

.verdict-card small {
  margin-top: 15px;
  opacity: 0.72;
}

.probability-card {
  padding: 26px;
  border: 1px solid var(--border);
  border-radius: 18px;
  background: #fff;
}

.primary-output-label {
  margin-bottom: 18px;
  color: var(--muted);
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 1px;
}

.probability-row + .probability-row {
  margin-top: 24px;
}

.probability-heading {
  display: flex;
  justify-content: space-between;
  margin-bottom: 9px;
  font-size: 13px;
}

.progress-track {
  height: 9px;
  overflow: hidden;
  border-radius: 999px;
  background: #e9ecef;
}

.progress-value {
  height: 100%;
  border-radius: inherit;
  transition: width 0.45s ease;
}

.progress-value.real { background: #29945a; }
.progress-value.fake { background: #d9524a; }

.metadata {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 12px;
  margin-top: 28px;
}

.metadata div {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 14px 15px;
  border: 1px solid #edf0f2;
  border-radius: 12px;
  background: #f8f9fa;
}

.metadata span {
  color: var(--muted);
  font-size: 10px;
}

.metadata strong {
  font-size: 13px;
  line-height: 1.45;
}

.consensus-card {
  margin-top: 18px;
  padding: 18px;
  border: 1px solid var(--border);
  border-radius: 16px;
  background: #fafbfc;
}

.consensus-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 15px;
  margin-bottom: 13px;
}

.consensus-heading > div:first-child {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.consensus-heading span {
  color: var(--muted);
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 1px;
}

.consensus-heading strong {
  font-size: 14px;
}

.consensus-badge {
  padding: 6px 9px;
  border-radius: 999px;
  background: #eef0f2;
  color: var(--muted);
  font-size: 9px;
  font-weight: 800;
}

.vote-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.vote-row {
  min-width: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto auto;
  align-items: center;
  gap: 10px;
  padding: 10px 11px;
  border: 1px solid var(--border);
  border-radius: 11px;
  background: white;
  transition: border-color 0.16s ease, transform 0.16s ease;
}

.vote-row:hover {
  border-color: #cfd5db;
  transform: translateY(-1px);
}

.vote-model {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.vote-model strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 11px;
}

.vote-model small {
  color: var(--muted);
  font-size: 8px;
}

.vote-label {
  padding: 4px 7px;
  border-radius: 999px;
  font-size: 9px;
  font-weight: 800;
}

.vote-label.real {
  background: #e8f7ee;
  color: #17713b;
}

.vote-label.fake {
  background: linear-gradient(145deg, #fff3f2 0%, #fdeceb 100%);
  border-color: #f2d7d4;
  color: #a52b23;
}

.vote-probability {
  font-size: 10px;
}

.consensus-note {
  margin: 13px 0 0;
  color: var(--muted);
  font-size: 10px;
  line-height: 1.55;
}

.agent-explanation {
  display: flex;
  gap: 13px;
  margin-top: 18px;
  padding: 16px 18px;
  border: 1px solid #dfe3e8;
  border-radius: 13px;
  background: #f8f9fa;
}

.explanation-icon {
  width: 31px;
  height: 31px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  border-radius: 9px;
  background: var(--primary);
  color: white;
}

.agent-explanation span {
  font-size: 11px;
  font-weight: 800;
}

.agent-explanation p {
  margin: 6px 0 0;
  color: #4f5965;
  font-size: 13px;
  line-height: 1.68;
  white-space: pre-wrap;
}

.analysis-tabs {
  display: flex;
  gap: 4px;
  margin-top: 25px;
  padding-bottom: 1px;
  border-bottom: 1px solid var(--border);
  overflow-x: auto;
}

.analysis-tabs button {
  padding: 11px 14px;
  border: 0;
  border-bottom: 2px solid transparent;
  background: transparent;
  color: var(--muted);
  font-size: 12px;
  font-weight: 700;
  white-space: nowrap;
  cursor: pointer;
}

.analysis-tabs button.active {
  border-bottom-color: var(--primary);
  color: var(--text);
}

.tab-content {
  min-height: 220px;
  padding-top: 23px;
}

.overview-content {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}

.overview-item {
  display: flex;
  flex-direction: column;
  gap: 7px;
  padding: 17px;
  border: 1px solid var(--border);
  border-radius: 11px;
}

.overview-item span {
  color: var(--muted);
  font-size: 11px;
}

.overview-item strong {
  font-size: 13px;
  word-break: break-word;
}

.future-module {
  min-height: 200px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: var(--muted);
  text-align: center;
}

.future-icon {
  width: 45px;
  height: 45px;
  display: grid;
  place-items: center;
  border: 1px solid var(--border);
  border-radius: 13px;
  background: var(--surface-soft);
  color: var(--primary);
  font-size: 22px;
}

.future-module h3 {
  margin: 14px 0 6px;
  color: var(--text);
  font-size: 16px;
}

.future-module p {
  max-width: 530px;
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
}

.future-module span {
  margin-top: 11px;
  padding: 5px 9px;
  border-radius: 999px;
  background: #eef0f2;
  font-size: 10px;
  font-weight: 700;
}

.disclaimer {
  margin: 19px 0 0;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.6;
}

@keyframes pulse {
  0%, 60%, 100% { opacity: 0.3; transform: translateY(0); }
  30% { opacity: 1; transform: translateY(-3px); }
}

@media (max-width: 760px) {
  .result-summary,
  .overview-content,
  .vote-list,
  .metadata {
    grid-template-columns: 1fr;
  }
}
</style>
