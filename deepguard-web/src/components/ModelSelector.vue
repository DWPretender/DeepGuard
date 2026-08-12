<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { getModels, updateSessionModel } from '../api/deepguard'
import { useLanguage } from '../i18n'
import PremiumSelect from './PremiumSelect.vue'

const props = defineProps({
  sessionId: { type: String, required: true },
  currentModel: { type: String, default: '' },
  disabled: { type: Boolean, default: false }
})

const emit = defineEmits(['model-updated'])
const { t } = useLanguage()

const models = ref([])
const selectedModel = ref(props.currentModel)
const loading = ref(false)
const updating = ref(false)
const errorMessage = ref('')

function displayName(model) {
  return model.display_name || model.model_id
}

const modelOptions = computed(() =>
  models.value.map(model => ({
    value: model.model_id,
    label: displayName(model),
    meta: model.model_id,
    caption: model.sample_rate ? `${Number(model.sample_rate).toLocaleString()} Hz` : ''
  }))
)

async function loadModels() {
  loading.value = true
  errorMessage.value = ''

  try {
    const result = await getModels()
    models.value = Array.isArray(result) ? result : []
  } catch (error) {
    console.error('Failed to load models:', error)
    errorMessage.value = t('model.loadError')
  } finally {
    loading.value = false
  }
}

async function handleModelChange(value) {
  if (!value || value === props.currentModel || updating.value) return

  updating.value = true
  errorMessage.value = ''

  try {
    const updatedSession = await updateSessionModel(props.sessionId, value)
    emit('model-updated', updatedSession)
  } catch (error) {
    console.error('Failed to update model:', error)
    selectedModel.value = props.currentModel
    errorMessage.value =
      error.response?.data?.message ||
      error.response?.data?.detail ||
      t('model.updateError')
  } finally {
    updating.value = false
  }
}

watch(
  () => props.currentModel,
  value => {
    selectedModel.value = value
  }
)

onMounted(loadModels)
</script>

<template>
  <div class="selector-field">
    <div class="selector-label-row">
      <label>{{ t('model.label') }}</label>
      <span class="selector-kicker">MODEL</span>
    </div>

    <PremiumSelect
      v-model="selectedModel"
      :options="modelOptions"
      :loading="loading"
      :disabled="disabled || updating"
      :placeholder="t('model.loading')"
      :aria-label="t('model.label')"
      @change="handleModelChange"
    />

    <p v-if="errorMessage" class="selector-error">{{ errorMessage }}</p>
  </div>
</template>

<style scoped>
.selector-field {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.selector-label-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.selector-label-row label {
  color: #5f6974;
  font-family: var(--deepguard-font);
  font-size: 12px;
  font-weight: 700;
}

.selector-kicker {
  color: #a2abb5;
  font-size: 8px;
  font-weight: 800;
  letter-spacing: 1.25px;
}

.selector-error {
  margin: 0;
  color: #a92b22;
  font-size: 10.5px;
  line-height: 1.4;
}
</style>
