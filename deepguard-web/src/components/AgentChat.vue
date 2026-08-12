<script setup>
import {ref} from 'vue'
import {chatWithAgent} from '../api/deepguard'

const props = defineProps({
  sessionId: {
    type: String,
    required: true
  }
})

const emit = defineEmits(['detection-updated'])

const inputMessage = ref('')
const sending = ref(false)
const errorMessage = ref('')
const messages = ref([
  {
    id: 1,
    role: 'assistant',
    content: '你好，我是 DeepGuard Agent。上传音频后，可以让我帮助你进行深度伪造检测。'
  }
])

let messageId = 2

async function sendMessage() {
  const text = inputMessage.value.trim()

  if (!text || sending.value) {
    return
  }

  messages.value.push({
    id: messageId++,
    role: 'user',
    content: text
  })

  inputMessage.value = ''
  sending.value = true
  errorMessage.value = ''

  try {
    const result = await chatWithAgent(props.sessionId, text)

    messages.value.push({
      id: messageId++,
      role: 'assistant',
      content: result.answer || 'Agent 未返回文本结果。'
    })

    if (result.detection) {
      emit('detection-updated', result.detection)
    }

    console.log('Agent response:', result)
  } catch (error) {
    console.error('Agent chat failed:', error)

    errorMessage.value = error.response?.data?.message || 'Agent 请求失败，请检查后端服务。'

    messages.value.push({
      id: messageId++,
      role: 'assistant',
      content: '请求处理失败，请稍后重试。'
    })
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <section class="chat-card">
    <div class="chat-header">
      <div>
        <h2>DeepGuard Agent</h2>
        <p>通过自然语言进行音频检测与结果分析</p>
      </div>

      <div class="agent-status">
        <span class="status-dot"></span>
        Online
      </div>
    </div>

    <div class="messages">
      <div v-for="message in messages" :key="message.id" class="message-row" :class="message.role">
        <div class="message-content">
          <span class="message-role">{{ message.role === 'user' ? 'You' : 'DeepGuard' }}</span>
          <div class="message-bubble">{{ message.content }}</div>
        </div>
      </div>

      <div v-if="sending" class="message-row assistant">
        <div class="message-content">
          <span class="message-role">DeepGuard</span>
          <div class="message-bubble typing">正在分析...</div>
        </div>
      </div>
    </div>

    <div v-if="errorMessage" class="error-message">
      {{ errorMessage }}
    </div>

    <div class="chat-input">
      <input v-model="inputMessage" type="text" placeholder="例如：请检测刚才上传的音频" :disabled="sending"
             @keydown.enter.prevent="sendMessage">

      <button :disabled="!inputMessage.trim() || sending" @click="sendMessage">
        {{ sending ? 'Sending...' : 'Send' }}
      </button>
    </div>
  </section>
</template>

<style scoped>
.chat-card {
  display: flex;
  flex-direction: column;
  min-height: 580px;
  border: 1px solid #e1e4e8;
  border-radius: 14px;
  background: #fff;
  overflow: hidden;
}

.chat-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  padding: 24px 26px;
  border-bottom: 1px solid #eee;
}

.chat-header h2 {
  margin: 0;
  font-size: 24px;
}

.chat-header p {
  margin: 6px 0 0;
  color: #6b7280;
  font-size: 14px;
}

.agent-status {
  display: flex;
  align-items: center;
  gap: 7px;
  color: #247742;
  font-size: 14px;
  font-weight: 600;
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #28a745;
}

.messages {
  flex: 1;
  min-height: 360px;
  max-height: 500px;
  padding: 24px;
  overflow-y: auto;
  background: #fafbfc;
}

.message-row {
  display: flex;
  margin-bottom: 20px;
}

.message-row.user {
  justify-content: flex-end;
}

.message-content {
  max-width: 76%;
}

.message-role {
  display: block;
  margin-bottom: 6px;
  color: #68707a;
  font-size: 12px;
  font-weight: 600;
}

.user .message-role {
  text-align: right;
}

.message-bubble {
  padding: 12px 15px;
  border: 1px solid #e2e5e9;
  border-radius: 12px;
  background: #fff;
  line-height: 1.6;
  white-space: pre-wrap;
}

.user .message-bubble {
  border-color: #24292f;
  background: #24292f;
  color: #fff;
}

.typing {
  color: #6b7280;
}

.error-message {
  margin: 12px 24px 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: #fff1f0;
  color: #b42318;
  font-size: 14px;
}

.chat-input {
  display: flex;
  gap: 12px;
  padding: 18px 22px;
  border-top: 1px solid #eee;
}

.chat-input input {
  flex: 1;
  min-width: 0;
  padding: 12px 14px;
  border: 1px solid #ccd1d7;
  border-radius: 9px;
  outline: none;
  font-size: 15px;
}

.chat-input input:focus {
  border-color: #555;
}

.chat-input button {
  min-width: 90px;
  padding: 12px 18px;
  border: 0;
  border-radius: 9px;
  background: #1f2328;
  color: white;
  font-weight: 600;
  cursor: pointer;
}

.chat-input button:hover:not(:disabled) {
  background: #343a40;
}

.chat-input button:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
</style>