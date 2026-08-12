<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { getInferenceDevices, updateSessionDevice } from '../api/deepguard'
import { useLanguage } from '../i18n'
import PremiumSelect from './PremiumSelect.vue'

const props = defineProps({
  sessionId: { type: String, required: true },
  currentDevice: { type: String, default: 'cuda:0' },
  disabled: { type: Boolean, default: false }
})

const emit = defineEmits(['device-updated'])
const { t } = useLanguage()

const devices = ref([])
const selectedDevice = ref(props.currentDevice)
const loading = ref(false)
const updating = ref(false)
const errorMessage = ref('')

function compactDeviceName(name) {
  return String(name || '')
    .replace(/^NVIDIA\s+GeForce\s+/i, '')
    .replace(/^NVIDIA\s+/i, '')
    .trim()
}

function formatMemory(memoryGb) {
  const value = Number(memoryGb)
  if (!Number.isFinite(value) || value <= 0) return ''
  return `${value.toFixed(2)} GB`
}

const deviceOptions = computed(() =>
  devices.value.map(device => {
    if (device.type === 'cuda') {
      const display = compactDeviceName(device.name) || 'CUDA GPU'
      const memory = formatMemory(device.memory_gb)

      return {
        value: device.id,
        label: display,
        meta: [device.id, memory].filter(Boolean).join(' · '),
        caption: device.name && compactDeviceName(device.name) !== device.name
          ? device.name
          : 'CUDA acceleration'
      }
    }

    return {
      value: device.id,
      label: device.name || 'CPU',
      meta: device.id,
      caption: 'CPU inference'
    }
  })
)

async function loadDevices() {
  loading.value = true
  errorMessage.value = ''

  try {
    const result = await getInferenceDevices()
    devices.value = Array.isArray(result) ? result : []

    if (
      props.currentDevice &&
      !devices.value.some(device => device.id === props.currentDevice)
    ) {
      devices.value.unshift({
        id: props.currentDevice,
        type: props.currentDevice.startsWith('cuda:') ? 'cuda' : 'cpu',
        name: props.currentDevice
      })
    }
  } catch (error) {
    console.error('Failed to load inference devices:', error)
    errorMessage.value = t('device.loadError')
    devices.value = [
      {
        id: props.currentDevice || 'cuda:0',
        type: (props.currentDevice || 'cuda:0').startsWith('cuda:') ? 'cuda' : 'cpu',
        name: props.currentDevice || 'cuda:0'
      }
    ]
  } finally {
    loading.value = false
  }
}

async function handleDeviceChange(value) {
  if (!value || value === props.currentDevice || updating.value) return

  updating.value = true
  errorMessage.value = ''

  try {
    const updatedSession = await updateSessionDevice(props.sessionId, value)
    emit('device-updated', updatedSession)
  } catch (error) {
    console.error('Failed to update inference device:', error)
    selectedDevice.value = props.currentDevice
    errorMessage.value =
      error.response?.data?.message ||
      error.response?.data?.detail ||
      t('device.updateError')
  } finally {
    updating.value = false
  }
}

watch(
  () => props.currentDevice,
  value => {
    selectedDevice.value = value
  }
)

onMounted(loadDevices)
</script>

<template>
  <div class="selector-field">
    <div class="selector-label-row">
      <label>{{ t('device.label') }}</label>
      <span class="selector-kicker">DEVICE</span>
    </div>

    <PremiumSelect
      v-model="selectedDevice"
      :options="deviceOptions"
      :loading="loading"
      :disabled="disabled || updating"
      :placeholder="t('device.loading')"
      :aria-label="t('device.label')"
      @change="handleDeviceChange"
    />

    <p class="device-hint">{{ t('device.hint') }}</p>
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

.device-hint,
.selector-error {
  margin: 0;
  font-size: 10px;
  line-height: 1.45;
}

.device-hint {
  color: #8a949f;
}

.selector-error {
  color: #a92b22;
}
</style>
