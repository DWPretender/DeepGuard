<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { getModels } from '../api/deepguard'
import { useLanguage } from '../i18n'

const props = defineProps({
  primaryModel: {
    type: String,
    default: ''
  },
  disabled: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['strategy-change'])
const { t } = useLanguage()

const mode = ref('auto')
const models = ref([])
const selectedModelIds = ref([])
const loading = ref(false)
const loaded = ref(false)
const errorMessage = ref('')

const availableCount = computed(() => models.value.length)
const selectedCount = computed(() => selectedModelIds.value.length)
const autoCountValid = computed(() => availableCount.value >= 3 && availableCount.value % 2 === 1)
const manualCountValid = computed(() => selectedCount.value >= 3 && selectedCount.value % 2 === 1)
const strategyValid = computed(() => {
  if (mode.value === 'single') return true
  if (mode.value === 'auto') return loaded.value && autoCountValid.value
  return loaded.value && manualCountValid.value
})

function displayName(model) {
  return model.display_name || model.model_id
}

function ensurePrimarySelected() {
  if (!props.primaryModel || mode.value !== 'ensemble') return
  if (!selectedModelIds.value.includes(props.primaryModel)) {
    selectedModelIds.value = [props.primaryModel, ...selectedModelIds.value]
  }
}

function emitStrategy() {
  ensurePrimarySelected()

  emit('strategy-change', {
    mode: mode.value,
    modelIds: mode.value === 'single'
        ? []
        : mode.value === 'auto'
            ? models.value.map(model => model.model_id)
            : [...selectedModelIds.value],
    valid: strategyValid.value,
    availableModelCount: availableCount.value
  })
}

function setMode(nextMode) {
  if (props.disabled || mode.value === nextMode) return
  mode.value = nextMode

  if (nextMode === 'ensemble' && selectedModelIds.value.length === 0) {
    selectedModelIds.value = models.value.map(model => model.model_id)
  }

  emitStrategy()
}

function toggleModel(modelId) {
  if (props.disabled || modelId === props.primaryModel) return

  if (selectedModelIds.value.includes(modelId)) {
    selectedModelIds.value = selectedModelIds.value.filter(id => id !== modelId)
  } else {
    selectedModelIds.value = [...selectedModelIds.value, modelId]
  }

  ensurePrimarySelected()
  emitStrategy()
}

function selectAll() {
  if (props.disabled || loading.value) return
  selectedModelIds.value = models.value.map(model => model.model_id)
  ensurePrimarySelected()
  emitStrategy()
}

async function loadModels() {
  loading.value = true
  loaded.value = false
  errorMessage.value = ''

  try {
    const result = await getModels()
    models.value = Array.isArray(result) ? result : []

    // 手动多模型模式默认全选。当前 7 个模型时天然为奇数，不会平票。
    selectedModelIds.value = models.value.map(model => model.model_id)
    ensurePrimarySelected()
  } catch (error) {
    console.error('Failed to load detection strategy models:', error)
    errorMessage.value = t('strategy.loadError')
    models.value = []
    selectedModelIds.value = props.primaryModel ? [props.primaryModel] : []
  } finally {
    loading.value = false
    loaded.value = true
    emitStrategy()
  }
}

watch(
    () => props.primaryModel,
    () => {
      ensurePrimarySelected()
      emitStrategy()
    }
)

onMounted(loadModels)
</script>

<template>
  <section class="strategy-panel">
    <div class="strategy-title-row">
      <span class="field-label">{{ t('strategy.label') }}</span>
    </div>

    <div class="mode-grid">
      <button
          type="button"
          :class="['mode-option', { active: mode === 'single' }]"
          :disabled="disabled"
          @click="setMode('single')"
      >
        <strong>{{ t('strategy.single') }}</strong>
        <span>{{ t('strategy.singleDesc') }}</span>
      </button>

      <button
          type="button"
          :class="['mode-option', { active: mode === 'auto' }]"
          :disabled="disabled"
          @click="setMode('auto')"
      >
        <div class="mode-title-line">
          <strong>{{ t('strategy.auto') }}</strong>
          <small>{{ t('strategy.recommended') }}</small>
        </div>
        <span>{{ t('strategy.autoDesc') }}</span>
      </button>

      <button
          type="button"
          :class="['mode-option', { active: mode === 'ensemble' }]"
          :disabled="disabled"
          @click="setMode('ensemble')"
      >
        <strong>{{ t('strategy.ensemble') }}</strong>
        <span>{{ t('strategy.ensembleDesc') }}</span>
      </button>
    </div>

    <div v-if="mode === 'auto'" class="auto-review-card">
      <div class="auto-icon">↻</div>
      <div class="auto-copy">
        <strong>{{ t('strategy.autoTitle') }}</strong>
        <p>{{ t('strategy.autoText') }}</p>
        <span v-if="loading">{{ t('strategy.loadingModels') }}</span>
        <span v-else-if="errorMessage" class="error-text">{{ errorMessage }}</span>
        <span v-else-if="autoCountValid">
          {{ t('strategy.autoCount', { count: availableCount }) }}
        </span>
        <span v-else class="warning-text">{{ t('strategy.autoOdd') }}</span>
      </div>
    </div>

    <div v-else-if="mode === 'ensemble'" class="ensemble-config">
      <div class="ensemble-toolbar">
        <div>
          <span class="field-label">{{ t('strategy.reviewModels') }}</span>
          <strong>{{ t('strategy.selected', { count: selectedCount }) }}</strong>
        </div>

        <button
            type="button"
            class="text-button"
            :disabled="disabled || loading"
            @click="selectAll"
        >
          {{ t('strategy.selectAll') }}
        </button>
      </div>

      <p class="strategy-note">{{ t('strategy.manualTip') }}</p>

      <div v-if="loading" class="model-state">{{ t('strategy.loadingModels') }}</div>
      <div v-else-if="errorMessage" class="model-state error">{{ errorMessage }}</div>

      <div v-else class="model-list">
        <label
            v-for="model in models"
            :key="model.model_id"
            class="model-check"
            :class="{ primary: model.model_id === primaryModel }"
        >
          <input
              type="checkbox"
              :checked="selectedModelIds.includes(model.model_id)"
              :disabled="disabled || model.model_id === primaryModel"
              @change="toggleModel(model.model_id)"
          />

          <span class="check-box"></span>

          <span class="model-text">
            <strong>{{ displayName(model) }}</strong>
            <small>
              {{ model.model_id }}
              <template v-if="model.model_id === primaryModel"> · {{ t('strategy.primary') }}</template>
            </small>
          </span>
        </label>
      </div>

      <div v-if="selectedCount < 3" class="selection-warning">
        {{ t('strategy.minWarning') }}
      </div>

      <div v-else-if="selectedCount % 2 === 0" class="selection-warning">
        {{ t('strategy.oddWarning') }}
      </div>
    </div>
  </section>
</template>

<style scoped>
.strategy-panel {
  margin-top: 22px;
  padding-top: 20px;
  border-top: 1px solid rgba(222, 228, 233, .92);
}

.strategy-title-row {
  margin-bottom: 11px;
}

.field-label {
  color: #5f6974;
  font-family: var(--deepguard-font);
  font-size: 12px;
  font-weight: 700;
}

.mode-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.mode-option {
  position: relative;
  min-width: 0;
  min-height: 104px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  padding: 15px 15px 14px;
  border: 1px solid #dfe5ea;
  border-radius: 15px;
  background: linear-gradient(180deg, #fbfcfd 0%, #f8fafb 100%);
  color: var(--text);
  font-family: var(--deepguard-font);
  text-align: left;
  cursor: pointer;
  box-shadow: inset 0 1px 0 rgba(255,255,255,.82);
  transition: transform .15s ease, border-color .15s ease, box-shadow .15s ease, background .15s ease;
}

.mode-option:hover:not(:disabled) {
  transform: translateY(-1px);
  border-color: #c9d1d8;
  background: #fff;
  box-shadow: 0 8px 20px rgba(20, 29, 39, .045);
}

.mode-option.active {
  border-color: #77838f;
  background: linear-gradient(180deg, #ffffff 0%, #f8fafb 100%);
  box-shadow: 0 0 0 1px rgba(27, 38, 48, .65), 0 10px 26px rgba(20, 29, 39, .07);
}

.mode-option.active::before {
  content: '';
  position: absolute;
  top: 10px;
  right: 10px;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #202a34;
  box-shadow: 0 0 0 4px rgba(32, 42, 52, .07);
}

.mode-option:disabled {
  opacity: .5;
  cursor: not-allowed;
}

.mode-option strong {
  font-family: var(--deepguard-font);
  font-size: 13px;
  font-weight: 720;
  letter-spacing: -.1px;
}

.mode-option > span {
  color: #7a8590;
  font-size: 10.5px;
  line-height: 1.5;
}

.mode-title-line {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.mode-title-line small {
  margin-right: 12px;
  padding: 4px 7px;
  border: 1px solid #cfe7d8;
  border-radius: 999px;
  background: #eef8f2;
  color: #17713b;
  font-size: 7.5px;
  font-weight: 800;
  letter-spacing: .2px;
}

.auto-review-card {
  display: flex;
  gap: 13px;
  margin-top: 14px;
  padding: 15px;
  border: 1px solid #dfe5ea;
  border-radius: 15px;
  background: linear-gradient(135deg, #f8fafb 0%, #f3f6f8 100%);
}

.auto-icon {
  width: 38px;
  height: 38px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  border: 1px solid #e0e5e9;
  border-radius: 11px;
  background: rgba(255,255,255,.82);
  color: #37424d;
  font-size: 17px;
  box-shadow: 0 3px 8px rgba(23, 32, 42, .035);
}

.auto-copy {
  min-width: 0;
}

.auto-copy strong {
  font-size: 12px;
  font-weight: 720;
}

.auto-copy p {
  margin: 5px 0 7px;
  color: #76818c;
  font-size: 10px;
  line-height: 1.55;
}

.auto-copy span {
  color: #56616c;
  font-size: 10px;
  font-weight: 650;
}

.auto-copy .warning-text,
.error-text {
  color: #a92b22;
}

.ensemble-config {
  margin-top: 14px;
  padding: 15px;
  border: 1px solid #dfe5ea;
  border-radius: 15px;
  background: linear-gradient(180deg, #fafbfc 0%, #f6f8fa 100%);
}

.ensemble-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.ensemble-toolbar > div {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.ensemble-toolbar strong {
  font-size: 12px;
  font-weight: 700;
}

.text-button {
  padding: 6px 8px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: #343f49;
  font-family: var(--deepguard-font);
  font-size: 10px;
  font-weight: 700;
  cursor: pointer;
}

.text-button:hover:not(:disabled) {
  background: #edf1f4;
}

.strategy-note {
  margin: 10px 0 12px;
  color: #7b8691;
  font-size: 9.5px;
  line-height: 1.55;
}

.model-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.model-check {
  position: relative;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 11px;
  border: 1px solid #e0e5e9;
  border-radius: 11px;
  background: rgba(255,255,255,.9);
  cursor: pointer;
  transition: border-color .14s ease, background .14s ease, transform .14s ease;
}

.model-check:hover {
  transform: translateY(-1px);
  border-color: #cdd5dc;
  background: #fff;
}

.model-check.primary {
  background: #f3f6f8;
}

.model-check input {
  position: absolute;
  opacity: 0;
  pointer-events: none;
}

.check-box {
  width: 17px;
  height: 17px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  border: 1px solid #c4ccd4;
  border-radius: 5px;
  background: white;
}

.model-check input:checked + .check-box {
  border-color: #202a34;
  background: #202a34;
}

.model-check input:checked + .check-box::after {
  content: '✓';
  color: white;
  font-size: 10px;
  font-weight: 900;
}

.model-text {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.model-text strong,
.model-text small {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: var(--deepguard-font);
}

.model-text strong {
  font-size: 10.5px;
  font-weight: 680;
}

.model-text small {
  color: #818c97;
  font-size: 8.5px;
}

.selection-warning,
.model-state {
  margin-top: 10px;
  padding: 9px 10px;
  border-radius: 9px;
  background: #fff4e8;
  color: #8a5615;
  font-size: 9px;
  line-height: 1.45;
}

.model-state {
  background: #f2f4f6;
  color: var(--muted);
}

.model-state.error {
  background: #fff2f1;
  color: #a92b22;
}

@media (max-width: 700px) {
  .mode-grid,
  .model-list {
    grid-template-columns: 1fr;
  }
}
</style>
