<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useLanguage } from '../i18n'

const props = defineProps({
  audioFile: {
    type: Object,
    default: null
  },
  temporalAnalysis: {
    type: Object,
    default: null
  },
  temporalLoading: {
    type: Boolean,
    default: false
  },
  temporalError: {
    type: String,
    default: ''
  }
})

const emit = defineEmits(['request-temporal-analysis'])
const { language, t } = useLanguage()

const canvas = ref(null)
const audioPlayer = ref(null)

const audioUrl = ref('')
const duration = ref(0)
const sampleRate = ref(0)
const channels = ref(0)
const currentTime = ref(0)

const loading = ref(false)
const errorMessage = ref('')

let waveformData = null
let waveformBaseCanvas = null
let resizeObserver = null
let animationFrameId = null

const timeSegments = computed(() => {
  const segments = props.temporalAnalysis?.segments

  if (!Array.isArray(segments)) return []

  return segments
      .map(item => ({
        index: Number(item.index),
        start: Number(item.start),
        end: Number(item.end),
        impact: item.impact === null || item.impact === undefined ? null : Number(item.impact),
        maskedProbability:
            item.masked_probability === null || item.masked_probability === undefined
                ? null
                : Number(item.masked_probability)
      }))
      .filter(item =>
          Number.isFinite(item.index) &&
          Number.isFinite(item.start) &&
          Number.isFinite(item.end) &&
          item.end > item.start
      )
})

const analysisDuration = computed(() => {
  const value = Number(props.temporalAnalysis?.analysis_duration)
  return Number.isFinite(value) && value > 0 ? value : 0
})

const modelInputDuration = computed(() => {
  const value = Number(props.temporalAnalysis?.model_input_duration)
  return Number.isFinite(value) && value > 0 ? value : 0
})

const baselineProbability = computed(() => {
  const value = Number(props.temporalAnalysis?.baseline_probability)
  return Number.isFinite(value) ? value : null
})

const targetClass = computed(() => {
  return String(props.temporalAnalysis?.target_class || '').toUpperCase()
})

const activeSegmentIndex = computed(() => {
  if (!timeSegments.value.length) return -1

  const time = currentTime.value
  const segment = timeSegments.value.find(item => time >= item.start && time < item.end)

  if (segment) return segment.index

  const lastSegment = timeSegments.value[timeSegments.value.length - 1]

  if (Math.abs(time - lastSegment.end) < 0.02) {
    return lastSegment.index
  }

  return -1
})

const maxAbsoluteImpact = computed(() => {
  const values = timeSegments.value
      .filter(segment => segment.impact !== null && Number.isFinite(segment.impact))
      .map(segment => Math.abs(segment.impact))

  return values.length ? Math.max(...values) : 0
})

const analysisNotice = computed(() => {
  if (!props.temporalAnalysis) return ''

  const source = sourceDurationText(analysisDuration.value)
  const input = sourceDurationText(modelInputDuration.value)

  if (props.temporalAnalysis.truncated) {
    return t('waveform.truncated', { source })
  }

  if (props.temporalAnalysis.padded) {
    return t('waveform.padded', { source, input })
  }

  return t('waveform.covered', { source })
})

function sourceDurationText(value) {
  return Number(value || 0).toFixed(2)
}

async function loadAudio(file) {
  cleanupAudioUrl()

  waveformData = null
  waveformBaseCanvas = null
  duration.value = 0
  sampleRate.value = 0
  channels.value = 0
  currentTime.value = 0
  errorMessage.value = ''

  if (!file) {
    await nextTick()
    drawEmptyWaveform()
    return
  }

  loading.value = true

  try {
    audioUrl.value = URL.createObjectURL(file)

    const arrayBuffer = await file.arrayBuffer()
    const AudioContextClass = window.AudioContext || window.webkitAudioContext

    if (!AudioContextClass) {
      throw new Error(t('waveform.browserUnsupported'))
    }

    const audioContext = new AudioContextClass()

    try {
      const audioBuffer = await audioContext.decodeAudioData(arrayBuffer.slice(0))

      duration.value = audioBuffer.duration
      sampleRate.value = audioBuffer.sampleRate
      channels.value = audioBuffer.numberOfChannels
      waveformData = createMonoWaveform(audioBuffer)
    } finally {
      await audioContext.close()
    }

    await nextTick()
    rebuildWaveform()
  } catch (error) {
    console.error('Failed to decode audio for waveform:', error)
    errorMessage.value = t('waveform.decodeError')

    await nextTick()
    drawEmptyWaveform()
  } finally {
    loading.value = false
  }
}

function createMonoWaveform(audioBuffer) {
  const mono = new Float32Array(audioBuffer.length)

  for (let channel = 0; channel < audioBuffer.numberOfChannels; channel++) {
    const channelData = audioBuffer.getChannelData(channel)

    for (let i = 0; i < audioBuffer.length; i++) {
      mono[i] += channelData[i] / audioBuffer.numberOfChannels
    }
  }

  return mono
}

function rebuildWaveform() {
  const element = canvas.value
  if (!element) return

  const width = element.clientWidth
  const height = element.clientHeight
  if (width <= 0 || height <= 0) return

  const dpr = window.devicePixelRatio || 1
  element.width = Math.floor(width * dpr)
  element.height = Math.floor(height * dpr)

  waveformBaseCanvas = document.createElement('canvas')
  waveformBaseCanvas.width = element.width
  waveformBaseCanvas.height = element.height

  const context = waveformBaseCanvas.getContext('2d')
  context.setTransform(dpr, 0, 0, dpr, 0, 0)
  context.clearRect(0, 0, width, height)

  const rootStyle = getComputedStyle(document.documentElement)
  const primary = rootStyle.getPropertyValue('--primary').trim() || '#1d252e'
  const border = rootStyle.getPropertyValue('--border').trim() || '#e0e4e8'
  const muted = rootStyle.getPropertyValue('--muted').trim() || '#6e7782'

  const paddingLeft = 12
  const paddingRight = 12
  const paddingTop = 20
  const paddingBottom = 30
  const plotWidth = width - paddingLeft - paddingRight
  const plotHeight = height - paddingTop - paddingBottom
  const centerY = paddingTop + plotHeight / 2

  drawGrid(context, height, paddingLeft, paddingTop, plotWidth, plotHeight, border, muted)
  drawAnalysisRegion(context, paddingLeft, paddingTop, plotWidth, plotHeight, muted)

  context.beginPath()
  context.strokeStyle = border
  context.lineWidth = 1
  context.moveTo(paddingLeft, centerY)
  context.lineTo(width - paddingRight, centerY)
  context.stroke()

  if (waveformData && waveformData.length > 0) {
    context.strokeStyle = primary
    context.lineWidth = 1

    const samplesPerPixel = waveformData.length / plotWidth
    context.beginPath()

    for (let x = 0; x < plotWidth; x++) {
      const start = Math.floor(x * samplesPerPixel)
      const end = Math.min(waveformData.length, Math.floor((x + 1) * samplesPerPixel))

      let min = 1
      let max = -1

      for (let i = start; i < end; i++) {
        const value = waveformData[i]
        if (value < min) min = value
        if (value > max) max = value
      }

      const yTop = centerY - max * (plotHeight / 2) * 0.9
      const yBottom = centerY - min * (plotHeight / 2) * 0.9
      const canvasX = paddingLeft + x

      context.moveTo(canvasX, yTop)
      context.lineTo(canvasX, yBottom)
    }

    context.stroke()
  }

  drawSegmentBoundaries(context, paddingLeft, paddingTop, plotWidth, plotHeight, muted)

  // The expensive waveform is rendered only when its source/layout changes.
  // Playback frames reuse this cached canvas and only draw lightweight overlays.
  drawWaveformFrame()
}

function drawWaveformFrame() {
  const element = canvas.value
  if (!element) return

  const width = element.clientWidth
  const height = element.clientHeight
  if (width <= 0 || height <= 0) return

  const dpr = window.devicePixelRatio || 1
  const context = element.getContext('2d')

  context.setTransform(1, 0, 0, 1, 0, 0)
  context.clearRect(0, 0, element.width, element.height)

  if (waveformBaseCanvas) {
    context.drawImage(waveformBaseCanvas, 0, 0)
  }

  context.setTransform(dpr, 0, 0, dpr, 0, 0)

  const paddingLeft = 12
  const paddingRight = 12
  const paddingTop = 20
  const paddingBottom = 30
  const plotWidth = width - paddingLeft - paddingRight
  const plotHeight = height - paddingTop - paddingBottom

  drawActiveSegment(context, paddingLeft, paddingTop, plotWidth, plotHeight)
  drawPlayhead(context, paddingLeft, paddingTop, plotWidth, plotHeight)
}

function drawGrid(context, height, paddingLeft, paddingTop, plotWidth, plotHeight, border, muted) {
  if (!duration.value) return

  const wholeSeconds = Math.floor(duration.value)

  context.strokeStyle = border
  context.fillStyle = muted
  context.lineWidth = 1
  context.font = '10px Inter, Segoe UI, PingFang SC, Microsoft YaHei, Arial, sans-serif'
  context.textAlign = 'center'

  for (let second = 0; second <= wholeSeconds; second++) {
    const ratio = second / duration.value
    const x = paddingLeft + ratio * plotWidth

    context.beginPath()
    context.moveTo(x, paddingTop)
    context.lineTo(x, paddingTop + plotHeight)
    context.stroke()

    context.fillText(`${second.toFixed(1)}s`, x, height - 8)
  }

  if (duration.value - wholeSeconds > 0.05) {
    const x = paddingLeft + plotWidth
    context.fillText(`${duration.value.toFixed(1)}s`, x, height - 8)
  }
}

function drawAnalysisRegion(context, paddingLeft, paddingTop, plotWidth, plotHeight, muted) {
  if (!props.temporalAnalysis || !duration.value || !analysisDuration.value) return

  const analyzedEnd = Math.min(duration.value, analysisDuration.value)
  const analyzedRatio = analyzedEnd / duration.value
  const analyzedWidth = analyzedRatio * plotWidth
  const boundaryX = paddingLeft + analyzedWidth

  context.save()
  context.fillStyle = 'rgba(42, 113, 72, 0.045)'
  context.fillRect(paddingLeft, paddingTop, analyzedWidth, plotHeight)

  context.strokeStyle = 'rgba(42, 113, 72, 0.58)'
  context.lineWidth = 1
  context.setLineDash([5, 4])
  context.beginPath()
  context.moveTo(boundaryX, paddingTop)
  context.lineTo(boundaryX, paddingTop + plotHeight)
  context.stroke()
  context.setLineDash([])

  if (analyzedEnd < duration.value - 0.01) {
    const remainingWidth = plotWidth - analyzedWidth

    context.fillStyle = 'rgba(91, 101, 112, 0.12)'
    context.fillRect(boundaryX, paddingTop, remainingWidth, plotHeight)

    if (remainingWidth > 76) {
      context.fillStyle = muted
      context.font = '10px Inter, Segoe UI, PingFang SC, Microsoft YaHei, Arial, sans-serif'
      context.textAlign = 'center'
      context.fillText(t('waveform.notAnalyzed'), boundaryX + remainingWidth / 2, paddingTop + 14)
    }
  }

  context.restore()
}

function drawActiveSegment(context, paddingLeft, paddingTop, plotWidth, plotHeight) {
  if (activeSegmentIndex.value < 0 || !duration.value) return

  const segment = timeSegments.value.find(item => item.index === activeSegmentIndex.value)
  if (!segment) return

  const startRatio = segment.start / duration.value
  const endRatio = Math.min(segment.end, duration.value) / duration.value
  const x = paddingLeft + startRatio * plotWidth
  const width = Math.max(0, (endRatio - startRatio) * plotWidth)

  context.save()
  context.fillStyle = 'rgba(30, 38, 46, 0.055)'
  context.fillRect(x, paddingTop, width, plotHeight)
  context.restore()
}

function drawSegmentBoundaries(context, paddingLeft, paddingTop, plotWidth, plotHeight, muted) {
  if (!duration.value || !timeSegments.value.length) return

  context.save()
  context.strokeStyle = 'rgba(91, 101, 112, 0.42)'
  context.fillStyle = muted
  context.lineWidth = 1
  context.setLineDash([4, 4])
  context.font = '10px Inter, Segoe UI, PingFang SC, Microsoft YaHei, Arial, sans-serif'
  context.textAlign = 'center'

  for (const segment of timeSegments.value) {
    if (segment.start > 0) {
      const ratio = segment.start / duration.value
      const x = paddingLeft + ratio * plotWidth

      context.beginPath()
      context.moveTo(x, paddingTop)
      context.lineTo(x, paddingTop + plotHeight)
      context.stroke()
    }

    const middle = Math.min((segment.start + segment.end) / 2, duration.value)
    const middleX = paddingLeft + (middle / duration.value) * plotWidth
    context.fillText(`S${segment.index + 1}`, middleX, paddingTop + 13)
  }

  context.restore()
}

function drawPlayhead(context, paddingLeft, paddingTop, plotWidth, plotHeight) {
  if (!duration.value) return

  const ratio = Math.min(1, Math.max(0, currentTime.value / duration.value))
  const x = paddingLeft + ratio * plotWidth

  context.save()
  context.strokeStyle = '#cf443f'
  context.lineWidth = 1.75
  context.beginPath()
  context.moveTo(x, paddingTop)
  context.lineTo(x, paddingTop + plotHeight)
  context.stroke()
  context.restore()
}

function drawEmptyWaveform() {
  waveformBaseCanvas = null
  const element = canvas.value
  if (!element) return

  const width = element.clientWidth
  const height = element.clientHeight
  if (width <= 0 || height <= 0) return

  const dpr = window.devicePixelRatio || 1
  element.width = Math.floor(width * dpr)
  element.height = Math.floor(height * dpr)

  const context = element.getContext('2d')
  context.setTransform(dpr, 0, 0, dpr, 0, 0)
  context.clearRect(0, 0, width, height)

  const border = getComputedStyle(document.documentElement)
      .getPropertyValue('--border')
      .trim() || '#e0e4e8'

  context.strokeStyle = border
  context.lineWidth = 1
  context.beginPath()
  context.moveTo(10, height / 2)
  context.lineTo(width - 10, height / 2)
  context.stroke()
}

function handleTimeUpdate() {
  if (!audioPlayer.value) return
  currentTime.value = audioPlayer.value.currentTime
  drawWaveformFrame()
}

function startPlaybackAnimation() {
  stopPlaybackAnimation()

  const tick = () => {
    if (!audioPlayer.value) return

    currentTime.value = audioPlayer.value.currentTime
    drawWaveformFrame()

    if (!audioPlayer.value.paused && !audioPlayer.value.ended) {
      animationFrameId = requestAnimationFrame(tick)
    }
  }

  animationFrameId = requestAnimationFrame(tick)
}

function stopPlaybackAnimation() {
  if (animationFrameId !== null) {
    cancelAnimationFrame(animationFrameId)
    animationFrameId = null
  }

  if (audioPlayer.value) {
    currentTime.value = audioPlayer.value.currentTime
    drawWaveformFrame()
  }
}

function handlePlaybackEnded() {
  stopPlaybackAnimation()
}

function handleSeek(event) {
  if (!audioPlayer.value || !duration.value) return

  const element = canvas.value
  const rect = element.getBoundingClientRect()
  const paddingLeft = 12
  const paddingRight = 12
  const plotWidth = rect.width - paddingLeft - paddingRight

  const localX = event.clientX - rect.left - paddingLeft
  const ratio = Math.min(1, Math.max(0, localX / plotWidth))
  const targetTime = ratio * duration.value

  audioPlayer.value.currentTime = targetTime
  currentTime.value = targetTime
  drawWaveformFrame()
}

function seekToSegment(segment) {
  if (!audioPlayer.value) return

  audioPlayer.value.currentTime = segment.start
  currentTime.value = segment.start
  drawWaveformFrame()
}

function segmentWidth(segment) {
  const denominator =
      analysisDuration.value ||
      timeSegments.value[timeSegments.value.length - 1]?.end ||
      0

  if (!denominator) return '0%'
  return `${((segment.end - segment.start) / denominator) * 100}%`
}

function formatDuration(seconds) {
  if (!Number.isFinite(seconds)) return '-'
  return `${seconds.toFixed(2)} s`
}

function formatSampleRate(value) {
  if (!value) return '-'
  return `${(value / 1000).toFixed(1)} kHz`
}

function formatImpact(value) {
  if (value === null || value === undefined || !Number.isFinite(Number(value))) return '-'

  const number = Number(value)
  const sign = number > 0 ? '+' : ''
  return `${sign}${number.toFixed(4)}`
}

function formatProbability(value) {
  if (value === null || value === undefined || !Number.isFinite(Number(value))) return '-'
  return `${(Number(value) * 100).toFixed(2)}%`
}

function evidenceBarWidth(segment) {
  if (segment.impact === null || maxAbsoluteImpact.value <= 0) return '0%'

  const ratio = Math.abs(Number(segment.impact)) / maxAbsoluteImpact.value
  return `${Math.min(100, ratio * 100)}%`
}

function evidenceClass(segment) {
  if (segment.impact === null) return 'neutral'
  if (segment.impact > 0) return 'supporting'
  if (segment.impact < 0) return 'suppressing'
  return 'neutral'
}

function evidenceLabel(segment) {
  if (segment.impact > 0) return t('waveform.supporting')
  if (segment.impact < 0) return t('waveform.opposing')
  return t('waveform.neutral')
}

function requestTemporalAnalysis() {
  emit('request-temporal-analysis')
}

function cleanupAudioUrl() {
  if (audioUrl.value) {
    URL.revokeObjectURL(audioUrl.value)
    audioUrl.value = ''
  }
}

function initializeResizeObserver() {
  if (!canvas.value) return

  resizeObserver = new ResizeObserver(() => {
    if (waveformData) {
      rebuildWaveform()
    } else {
      drawEmptyWaveform()
    }
  })

  resizeObserver.observe(canvas.value)
}

watch(
    () => props.audioFile,
    async newFile => {
      await loadAudio(newFile)

      if (!resizeObserver) {
        await nextTick()
        initializeResizeObserver()
      }
    },
    { immediate: true }
)

watch(
    () => props.temporalAnalysis,
    () => {
      rebuildWaveform()
    },
    { deep: true }
)

watch(language, async () => {
  await nextTick()
  if (waveformData) rebuildWaveform()
  else drawEmptyWaveform()
})

onBeforeUnmount(() => {
  stopPlaybackAnimation()
  cleanupAudioUrl()

  if (resizeObserver) {
    resizeObserver.disconnect()
    resizeObserver = null
  }
})
</script>

<template>
  <div class="waveform-panel">
    <div v-if="!audioFile" class="waveform-empty">
      <div class="empty-icon">⌁</div>
      <h3>{{ t('waveform.noAudio') }}</h3>
      <p>{{ t('waveform.noAudioText') }}</p>
    </div>

    <template v-else>
      <div class="waveform-heading">
        <div>
          <span class="section-label">{{ t('waveform.originalWaveform') }}</span>
          <h3>{{ audioFile.name }}</h3>
        </div>

        <span v-if="loading" class="loading-label">{{ t('waveform.decoding') }}</span>
      </div>

      <audio
          v-if="audioUrl"
          ref="audioPlayer"
          class="audio-player"
          :src="audioUrl"
          controls
          @play="startPlaybackAnimation"
          @pause="stopPlaybackAnimation"
          @ended="handlePlaybackEnded"
          @timeupdate="handleTimeUpdate"
          @seeked="handleTimeUpdate"
          @loadedmetadata="handleTimeUpdate"
      ></audio>

      <div class="canvas-container">
        <canvas ref="canvas" class="waveform-canvas" @click="handleSeek"></canvas>
      </div>

      <div v-if="errorMessage" class="error-message">
        {{ errorMessage }}
      </div>

      <section class="temporal-section">
        <div class="temporal-heading">
          <div>
            <span class="section-label">{{ t('waveform.explainability') }}</span>
            <h4>{{ t('waveform.temporalEvidence') }}</h4>
            <p>
              {{ t('waveform.temporalIntro') }}
            </p>
          </div>

          <span v-if="timeSegments.length" class="segment-count">
            {{ t('waveform.segments', { count: timeSegments.length }) }}
          </span>
        </div>

        <div v-if="!temporalAnalysis" class="temporal-action">
          <div>
            <strong>{{ t('waveform.generateTitle') }}</strong>
            <span>
              {{ t('waveform.generateText') }}
            </span>
          </div>

          <button
              class="temporal-button"
              :disabled="temporalLoading"
              @click="requestTemporalAnalysis"
          >
            <span v-if="temporalLoading" class="button-spinner"></span>
            {{ temporalLoading ? t('waveform.generating') : t('waveform.generate') }}
          </button>
        </div>

        <div v-else class="temporal-summary">
          <div>
            <span>{{ t('waveform.targetClass') }}</span>
            <strong>{{ targetClass || '-' }}</strong>
          </div>

          <div>
            <span>{{ t('waveform.baselineProbability') }}</span>
            <strong>{{ formatProbability(baselineProbability) }}</strong>
          </div>

          <div>
            <span>{{ t('waveform.analyzedSource') }}</span>
            <strong>{{ formatDuration(analysisDuration) }}</strong>
          </div>

          <div>
            <span>{{ t('waveform.modelInput') }}</span>
            <strong>{{ formatDuration(modelInputDuration) }}</strong>
          </div>
        </div>

        <div v-if="temporalError" class="error-message temporal-error">
          {{ temporalError }}
        </div>

        <template v-if="timeSegments.length">
          <div class="analysis-window-note">
            <strong>{{ t('waveform.analysisRegion') }}</strong>
            <span>{{ analysisNotice }}</span>
          </div>

          <div class="segment-timeline">
            <button
                v-for="segment in timeSegments"
                :key="`timeline-${segment.index}`"
                class="timeline-segment"
                :class="{
                  active: segment.index === activeSegmentIndex,
                  supporting: segment.impact > 0,
                  suppressing: segment.impact < 0
                }"
                :style="{ width: segmentWidth(segment) }"
                @click="seekToSegment(segment)"
            >
              <strong>S{{ segment.index + 1 }}</strong>
              <span>{{ segment.start.toFixed(2) }}–{{ segment.end.toFixed(2) }}s</span>
            </button>
          </div>

          <div class="timeline-legend">
            <span><i class="legend-dot current"></i>{{ t('waveform.current') }}</span>
            <span><i class="legend-dot supporting"></i>{{ t('waveform.supports') }}</span>
            <span><i class="legend-dot suppressing"></i>{{ t('waveform.opposes') }}</span>
          </div>

          <div class="segment-grid">
            <button
                v-for="segment in timeSegments"
                :key="segment.index"
                class="segment-card"
                :class="{ active: segment.index === activeSegmentIndex }"
                @click="seekToSegment(segment)"
            >
              <div class="segment-card-header">
                <div class="segment-title">
                  <span>S{{ segment.index + 1 }}</span>

                  <div>
                    <strong>{{ segment.start.toFixed(2) }}s – {{ segment.end.toFixed(2) }}s</strong>
                    <small>{{ t('waveform.window', { duration: (segment.end - segment.start).toFixed(2) }) }}</small>
                  </div>
                </div>

                <span
                    v-if="segment.index === activeSegmentIndex"
                    class="playing-badge"
                >
                  {{ t('waveform.currentBadge') }}
                </span>
              </div>

              <div class="evidence-summary">
                <div>
                  <span>{{ t('waveform.impact') }}</span>
                  <strong :class="evidenceClass(segment)">
                    {{ formatImpact(segment.impact) }}
                  </strong>
                </div>

                <div>
                  <span>{{ t('waveform.maskedProbability') }}</span>
                  <strong>{{ formatProbability(segment.maskedProbability) }}</strong>
                </div>

                <div>
                  <span>{{ t('waveform.direction') }}</span>
                  <strong :class="evidenceClass(segment)">
                    {{ evidenceLabel(segment) }}
                  </strong>
                </div>
              </div>

              <div class="evidence-track">
                <div
                    class="evidence-value"
                    :class="evidenceClass(segment)"
                    :style="{ width: evidenceBarWidth(segment) }"
                ></div>
              </div>
            </button>
          </div>

          <div class="temporal-note">
            <strong>{{ t('waveform.formula') }}</strong>
            <span>
              {{ t('waveform.formulaText') }}
            </span>
          </div>

          <button
              class="regenerate-button"
              :disabled="temporalLoading"
              @click="requestTemporalAnalysis"
          >
            {{ temporalLoading ? t('waveform.regenerating') : t('waveform.regenerate') }}
          </button>
        </template>
      </section>

      <div class="audio-metadata">
        <div>
          <span>{{ t('waveform.originalDuration') }}</span>
          <strong>{{ formatDuration(duration) }}</strong>
        </div>

        <div>
          <span>{{ t('waveform.sampleRate') }}</span>
          <strong>{{ formatSampleRate(sampleRate) }}</strong>
        </div>

        <div>
          <span>{{ t('waveform.channels') }}</span>
          <strong>{{ channels || '-' }}</strong>
        </div>

        <div>
          <span>{{ t('waveform.fileSize') }}</span>
          <strong>{{ (audioFile.size / 1024).toFixed(1) }} KB</strong>
        </div>
      </div>

      <p class="waveform-note">
        {{ t('waveform.note') }}
      </p>
    </template>
  </div>
</template>

<style scoped>
.waveform-panel {
  width: 100%;
}

.waveform-empty {
  min-height: 230px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: var(--muted);
  text-align: center;
}

.empty-icon {
  width: 46px;
  height: 46px;
  display: grid;
  place-items: center;
  border: 1px solid var(--border);
  border-radius: 13px;
  background: var(--surface-soft);
  color: var(--primary);
  font-size: 24px;
}

.waveform-empty h3 {
  margin: 14px 0 5px;
  color: var(--text);
  font-size: 15px;
}

.waveform-empty p {
  margin: 0;
  font-size: 12px;
}

.waveform-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
  margin-bottom: 16px;
}

.section-label {
  color: var(--muted);
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 1.3px;
}

.waveform-heading h3 {
  margin: 5px 0 0;
  font-size: 15px;
  word-break: break-word;
}

.loading-label {
  color: var(--muted);
  font-size: 11px;
}

.audio-player {
  width: 100%;
  height: 42px;
  margin-bottom: 15px;
}

.canvas-container {
  width: 100%;
  padding: 10px;
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: 16px;
  background: #f6f8f9;
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.55);
}

.waveform-canvas {
  display: block;
  width: 100%;
  height: 242px;
  cursor: crosshair;
}

.temporal-section {
  margin-top: 18px;
  padding: 18px;
  border: 1px solid var(--border);
  border-radius: 16px;
  background: #fff;
}

.temporal-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
}

.temporal-heading h4 {
  margin: 5px 0 4px;
  font-size: 15px;
}

.temporal-heading p {
  max-width: 680px;
  margin: 0;
  color: var(--muted);
  font-size: 10px;
  line-height: 1.55;
}

.segment-count {
  flex: 0 0 auto;
  padding: 6px 9px;
  border-radius: 999px;
  background: var(--surface-soft);
  color: var(--muted);
  font-size: 9px;
  font-weight: 750;
}

.temporal-action {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  margin-top: 17px;
  padding: 15px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: #f7f8fa;
}

.temporal-action > div {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.temporal-action strong {
  font-size: 11px;
}

.temporal-action span {
  color: var(--muted);
  font-size: 9px;
  line-height: 1.5;
}

.temporal-button,
.regenerate-button {
  border: 0;
  border-radius: 9px;
  background: var(--primary);
  color: white;
  font-size: 10px;
  font-weight: 750;
  cursor: pointer;
}

.temporal-button {
  min-width: 185px;
  min-height: 38px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  padding: 0 13px;
}

.temporal-button:disabled,
.regenerate-button:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.button-spinner {
  width: 12px;
  height: 12px;
  border: 2px solid rgba(255, 255, 255, 0.35);
  border-top-color: white;
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
}

.temporal-summary {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
  margin-top: 17px;
}

.temporal-summary div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 11px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--surface-soft);
}

.temporal-summary span {
  color: var(--muted);
  font-size: 8px;
}

.temporal-summary strong {
  font-size: 11px;
}

.analysis-window-note,
.temporal-note {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 14px;
  padding: 11px 13px;
  border-radius: 9px;
  background: #f5f6f7;
}

.analysis-window-note strong,
.temporal-note strong {
  font-size: 9px;
}

.analysis-window-note span,
.temporal-note span {
  color: var(--muted);
  font-size: 8px;
  line-height: 1.5;
}

.segment-timeline {
  display: flex;
  width: 100%;
  height: 58px;
  margin-top: 16px;
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--surface-soft);
}

.timeline-segment {
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  padding: 0 6px;
  border: 0;
  border-right: 1px solid var(--border);
  background: transparent;
  color: var(--muted);
  cursor: pointer;
  transition: 0.16s ease;
}

.timeline-segment:last-child {
  border-right: 0;
}

.timeline-segment:hover {
  background: #eef1f3;
}

.timeline-segment.active {
  background: #e8ebee;
  color: var(--text);
}

.timeline-segment.supporting {
  box-shadow: inset 0 -3px 0 #399a62;
}

.timeline-segment.suppressing {
  box-shadow: inset 0 -3px 0 #d05a52;
}

.timeline-segment strong {
  font-size: 10px;
}

.timeline-segment span {
  overflow: hidden;
  font-size: 8px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.timeline-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  margin-top: 9px;
  color: var(--muted);
  font-size: 9px;
}

.timeline-legend span {
  display: flex;
  align-items: center;
  gap: 5px;
}

.legend-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.legend-dot.current {
  background: #676f78;
}

.legend-dot.supporting {
  background: #399a62;
}

.legend-dot.suppressing {
  background: #d05a52;
}

.segment-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
  margin-top: 16px;
}

.segment-card {
  min-width: 0;
  padding: 14px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: #f7f8fa;
  color: var(--text);
  text-align: left;
  cursor: pointer;
  transition: 0.16s ease;
}

.segment-card:hover {
  border-color: #b7bdc3;
  background: #f1f3f5;
}

.segment-card.active {
  border-color: #929aa2;
  box-shadow: 0 0 0 2px rgba(30, 38, 46, 0.045);
}

.segment-card-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.segment-title {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 10px;
}

.segment-title > span {
  width: 31px;
  height: 31px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: white;
  font-size: 10px;
  font-weight: 800;
}

.segment-title > div {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.segment-title strong {
  font-size: 10px;
}

.segment-title small {
  color: var(--muted);
  font-size: 8px;
}

.playing-badge {
  padding: 4px 6px;
  border-radius: 999px;
  background: #e6e9ec;
  color: #535b64;
  font-size: 7px;
  font-weight: 800;
  letter-spacing: 0.6px;
}

.evidence-summary {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin-top: 14px;
}

.evidence-summary div {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.evidence-summary span {
  color: var(--muted);
  font-size: 8px;
}

.evidence-summary strong {
  font-size: 11px;
}

.evidence-summary strong.supporting {
  color: #18713c;
}

.evidence-summary strong.suppressing {
  color: #a9342b;
}

.evidence-track {
  height: 5px;
  margin-top: 11px;
  overflow: hidden;
  border-radius: 999px;
  background: #e2e5e8;
}

.evidence-value {
  height: 100%;
  border-radius: inherit;
}

.evidence-value.supporting {
  background: #399a62;
}

.evidence-value.suppressing {
  background: #d05a52;
}

.evidence-value.neutral {
  background: #9199a1;
}

.regenerate-button {
  margin-top: 13px;
  min-height: 32px;
  padding: 0 11px;
  background: #4c5661;
}

.audio-metadata {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
  margin-top: 16px;
}

.audio-metadata div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: white;
}

.audio-metadata span {
  color: var(--muted);
  font-size: 9px;
}

.audio-metadata strong {
  font-size: 12px;
}

.error-message {
  margin-top: 12px;
  padding: 11px 13px;
  border: 1px solid #efcfcc;
  border-radius: 9px;
  background: #fff3f2;
  color: #a92b22;
  font-size: 12px;
}

.temporal-error {
  margin-top: 14px;
}

.waveform-note {
  margin: 13px 0 0;
  color: var(--muted);
  font-size: 10px;
  line-height: 1.55;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 760px) {
  .temporal-action {
    align-items: stretch;
    flex-direction: column;
  }

  .temporal-button {
    width: 100%;
  }

  .temporal-summary {
    grid-template-columns: repeat(2, 1fr);
  }

  .segment-grid {
    grid-template-columns: 1fr;
  }

  .evidence-summary {
    grid-template-columns: 1fr;
  }

  .audio-metadata {
    grid-template-columns: repeat(2, 1fr);
  }

  .waveform-canvas {
    height: 190px;
  }
}
</style>
