<script setup>
import { nextTick, ref } from 'vue'
import { chatWithAgent, clearAgentChatMemory } from '../api/deepguard'
import { useLanguage } from '../i18n'

const props = defineProps({
  sessionId: {
    type: String,
    required: true
  }
})

const emit = defineEmits(['analysis-updated'])
const { t } = useLanguage()

const open = ref(false)
const input = ref('')
const sending = ref(false)
const clearingMemory = ref(false)
const messages = ref([])
const messageList = ref(null)

function cleanAssistantText(value) {
  if (!value) return ''

  return String(value)
      .replace(/^#{1,6}\s+/gm, '')
      .replace(/\*\*(.*?)\*\*/g, '$1')
      .replace(/__(.*?)__/g, '$1')
      .replace(/^>\s?/gm, '')
      .trim()
}

async function scrollToBottom() {
  await nextTick()
  if (messageList.value) {
    messageList.value.scrollTop = messageList.value.scrollHeight
  }
}

async function sendMessage() {
  const message = input.value.trim()
  if (!message || sending.value) return

  messages.value.push({ role: 'user', content: message })
  input.value = ''
  sending.value = true
  await scrollToBottom()

  try {
    const result = await chatWithAgent(props.sessionId, message)
    const answer = cleanAssistantText(result.answer)

    messages.value.push({
      role: 'assistant',
      content: answer || t('assistant.error')
    })

    emit('analysis-updated', result)
  } catch (error) {
    console.error('Assistant request failed:', error)
    messages.value.push({
      role: 'assistant',
      content: error.response?.data?.message || error.response?.data?.detail || t('assistant.error')
    })
  } finally {
    sending.value = false
    await scrollToBottom()
  }
}


async function clearConversation() {
  if (sending.value || clearingMemory.value) return

  clearingMemory.value = true

  try {
    await clearAgentChatMemory(props.sessionId)
    messages.value = []
    input.value = ''
  } catch (error) {
    console.error('Failed to clear Assistant chat memory:', error)
    messages.value.push({
      role: 'assistant',
      content: error.response?.data?.message ||
          error.response?.data?.detail ||
          t('assistant.clearError')
    })
  } finally {
    clearingMemory.value = false
    await scrollToBottom()
  }
}

function handleKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    sendMessage()
  }
}
</script>

<template>
  <div class="assistant-root">
    <button
        type="button"
        class="assistant-fab"
        :aria-label="t('assistant.open')"
        @click="open = !open"
    >
      ✦
    </button>

    <section v-if="open" class="assistant-panel">
      <header class="assistant-header">
        <div class="assistant-title">
          <strong>{{ t('assistant.title') }}</strong>
          <span>{{ t('assistant.subtitle') }}</span>
        </div>

        <div class="assistant-header-actions">
          <button
              type="button"
              class="memory-clear-button"
              :disabled="sending || clearingMemory"
              @click="clearConversation"
          >
            {{ clearingMemory ? t('assistant.clearing') : t('assistant.clear') }}
          </button>

          <button type="button" class="close-button" @click="open = false">×</button>
        </div>
      </header>

      <div ref="messageList" class="message-list">
        <div v-if="messages.length === 0" class="welcome-message">
          <div class="assistant-mark">✦</div>
          <p>{{ t('assistant.welcome') }}</p>
        </div>

        <div
            v-for="(message, index) in messages"
            :key="`${message.role}-${index}`"
            :class="['message', message.role]"
        >
          {{ message.content }}
        </div>

        <div v-if="sending" class="message assistant thinking">
          <span></span><span></span><span></span>
          {{ t('assistant.thinking') }}
        </div>
      </div>

      <div class="assistant-input-row">
        <textarea
            v-model="input"
            rows="2"
            :placeholder="t('assistant.placeholder')"
            :disabled="sending"
            @keydown="handleKeydown"
        ></textarea>

        <button
            type="button"
            class="send-button"
            :disabled="sending || !input.trim()"
            @click="sendMessage"
        >
          {{ t('assistant.send') }}
        </button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.assistant-root {
  position: fixed;
  right: 24px;
  bottom: 24px;
  z-index: 50;
}

.assistant-fab {
  width: 52px;
  height: 52px;
  display: grid;
  place-items: center;
  margin-left: auto;
  border: 0;
  border-radius: 16px;
  background: var(--primary);
  color: white;
  font-size: 21px;
  box-shadow: 0 12px 30px rgba(17, 24, 39, 0.22);
  cursor: pointer;
}

.assistant-panel {
  width: min(390px, calc(100vw - 32px));
  height: min(560px, calc(100vh - 120px));
  display: flex;
  flex-direction: column;
  margin-bottom: 12px;
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: 18px;
  background: white;
  box-shadow: 0 20px 55px rgba(17, 24, 39, 0.2);
}

.assistant-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 17px;
  border-bottom: 1px solid var(--border);
}

.assistant-title {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.assistant-header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.memory-clear-button {
  min-height: 30px;
  padding: 0 9px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: white;
  color: var(--muted);
  font-size: 10px;
  font-weight: 700;
  cursor: pointer;
}

.memory-clear-button:hover:not(:disabled) {
  color: var(--text);
  background: var(--surface-soft);
}

.memory-clear-button:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.assistant-header strong {
  font-size: 14px;
}

.assistant-header span {
  color: var(--muted);
  font-size: 10px;
}

.close-button {
  width: 30px;
  height: 30px;
  border: 0;
  border-radius: 8px;
  background: var(--surface-soft);
  color: var(--muted);
  font-size: 20px;
  cursor: pointer;
}

.message-list {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px;
  overflow-y: auto;
  background: #fbfcfd;
}

.welcome-message {
  display: flex;
  gap: 10px;
  padding: 12px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: white;
}

.assistant-mark {
  width: 28px;
  height: 28px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  border-radius: 8px;
  background: var(--primary);
  color: white;
}

.welcome-message p {
  margin: 0;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.6;
}

.message {
  max-width: 88%;
  padding: 10px 12px;
  border-radius: 12px;
  font-size: 11px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}

.message.user {
  align-self: flex-end;
  background: var(--primary);
  color: white;
  border-bottom-right-radius: 4px;
}

.message.assistant {
  align-self: flex-start;
  border: 1px solid var(--border);
  background: white;
  color: var(--text);
  border-bottom-left-radius: 4px;
}

.message.thinking {
  display: flex;
  align-items: center;
  gap: 4px;
  color: var(--muted);
}

.message.thinking span {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--muted);
  animation: pulse 1s infinite ease-in-out;
}

.message.thinking span:nth-child(2) { animation-delay: 0.12s; }
.message.thinking span:nth-child(3) { animation-delay: 0.24s; }

.assistant-input-row {
  display: flex;
  align-items: flex-end;
  gap: 9px;
  padding: 12px;
  border-top: 1px solid var(--border);
  background: white;
}

.assistant-input-row textarea {
  flex: 1;
  min-height: 44px;
  max-height: 110px;
  resize: vertical;
  padding: 10px 11px;
  border: 1px solid var(--border);
  border-radius: 10px;
  color: var(--text);
  font: inherit;
  font-size: 11px;
  outline: none;
}

.assistant-input-row textarea:focus {
  border-color: #9ca7b3;
}

.send-button {
  min-width: 58px;
  height: 42px;
  border: 0;
  border-radius: 10px;
  background: var(--primary);
  color: white;
  font-size: 10px;
  font-weight: 750;
  cursor: pointer;
}

.send-button:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

@keyframes pulse {
  0%, 60%, 100% { opacity: 0.3; }
  30% { opacity: 1; }
}

@media (max-width: 520px) {
  .assistant-root {
    right: 16px;
    bottom: 16px;
  }
}
</style>
