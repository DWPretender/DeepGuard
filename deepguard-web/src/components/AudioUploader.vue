<script setup>
import { computed, ref } from 'vue'
import { uploadAudio } from '../api/deepguard'
import { useLanguage } from '../i18n'

const props = defineProps({
  sessionId: {
    type: String,
    required: true
  }
})

const emit = defineEmits(['upload-success'])
const { t } = useLanguage()

const fileInput = ref(null)
const selectedFile = ref(null)
const uploading = ref(false)
const errorMessage = ref('')
const successMessage = ref('')

const fileSizeText = computed(() => {
  if (!selectedFile.value) return ''
  const bytes = Number(selectedFile.value.size || 0)
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
  return `${(bytes / 1024).toFixed(1)} KB`
})

function openFilePicker() {
  if (uploading.value) return
  fileInput.value?.click()
}

function handleFileChange(event) {
  const file = event.target.files?.[0] || null
  selectedFile.value = file
  errorMessage.value = ''
  successMessage.value = ''
}

async function handleUpload() {
  if (!selectedFile.value || uploading.value) return

  uploading.value = true
  errorMessage.value = ''
  successMessage.value = ''

  try {
    const result = await uploadAudio(props.sessionId, selectedFile.value)
    emit('upload-success', {
      result,
      file: selectedFile.value
    })
    successMessage.value = t('upload.success')
  } catch (error) {
    console.error('Audio upload failed:', error)
    errorMessage.value =
        error.response?.data?.message ||
        error.response?.data?.detail ||
        t('upload.uploadError')
  } finally {
    uploading.value = false
  }
}
</script>

<template>
  <section class="upload-card">
    <div class="card-heading">
      <h3>{{ t('upload.title') }}</h3>
      <p>{{ t('upload.description') }}</p>
    </div>

    <input
        ref="fileInput"
        class="file-input"
        type="file"
        accept=".wav,.mp3,.flac,audio/wav,audio/mpeg,audio/flac"
        @change="handleFileChange"
    />

    <button
        type="button"
        class="drop-zone"
        :disabled="uploading"
        @click="openFilePicker"
    >
      <div class="upload-icon">↥</div>

      <template v-if="selectedFile">
        <strong>{{ selectedFile.name }}</strong>
        <span>{{ t('upload.size') }} · {{ fileSizeText }}</span>
        <small>{{ t('upload.replace') }}</small>
      </template>

      <template v-else>
        <strong>{{ t('upload.choose') }}</strong>
        <span>{{ t('upload.support') }}</span>
      </template>
    </button>

    <button
        type="button"
        class="upload-button"
        :disabled="!selectedFile || uploading"
        @click="handleUpload"
    >
      <span v-if="uploading" class="button-spinner"></span>
      {{ uploading ? t('upload.uploading') : t('upload.upload') }}
    </button>

    <div v-if="successMessage" class="upload-success">
      <span>✓</span>
      {{ successMessage }}
    </div>

    <div v-if="errorMessage" class="upload-error">
      {{ errorMessage }}
    </div>
  </section>
</template>

<style scoped>
.upload-card {
  padding: 26px;
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  background: var(--surface);
  box-shadow: var(--shadow);
}

.card-heading h3 {
  margin: 0;
  font-size: 22px;
}

.card-heading p {
  margin: 7px 0 0;
  color: var(--muted);
  font-size: 13px;
}

.file-input {
  display: none;
}

.drop-zone {
  width: 100%;
  min-height: 188px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-top: 22px;
  padding: 24px;
  border: 1.5px dashed #cfd5dc;
  border-radius: 15px;
  background: #fcfdfe;
  color: var(--text);
  cursor: pointer;
  transition: 0.18s ease;
}

.drop-zone:hover:not(:disabled) {
  border-color: #9ca7b3;
  background: #fafbfc;
}

.drop-zone:disabled {
  cursor: wait;
}

.upload-icon {
  width: 42px;
  height: 42px;
  display: grid;
  place-items: center;
  border-radius: 12px;
  background: var(--surface-soft);
  font-size: 22px;
}

.drop-zone strong {
  max-width: 90%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 15px;
}

.drop-zone span,
.drop-zone small {
  color: var(--muted);
}

.drop-zone span {
  font-size: 12px;
}

.drop-zone small {
  font-size: 11px;
}

.upload-button {
  width: 100%;
  min-height: 47px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-top: 18px;
  border: 0;
  border-radius: 11px;
  background: var(--primary);
  color: white;
  font-weight: 750;
  cursor: pointer;
}

.upload-button:disabled {
  opacity: 0.38;
  cursor: not-allowed;
}

.button-spinner {
  width: 15px;
  height: 15px;
  border: 2px solid rgba(255, 255, 255, 0.35);
  border-top-color: white;
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
}

.upload-success {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
  padding: 11px 12px;
  border: 1px solid #c9e8d4;
  border-radius: 9px;
  background: #f0faf4;
  color: #17703b;
  font-size: 12px;
}

.upload-success span {
  font-weight: 900;
}

.upload-error {
  margin-top: 12px;
  padding: 11px 12px;
  border: 1px solid #f0cbc8;
  border-radius: 9px;
  background: #fff3f2;
  color: #a92b22;
  font-size: 12px;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
