import axios from 'axios'

const apiClient = axios.create({
    baseURL: '/api',
    timeout: 30000,
    headers: {
        Accept: 'application/json'
    }
})

export async function createAgentSession() {
    const response = await apiClient.post('/agent/sessions')
    return response.data
}

export async function getAgentSession(sessionId) {
    const response = await apiClient.get(`/agent/sessions/${sessionId}`)
    return response.data
}

export async function uploadAudio(sessionId, file) {
    const formData = new FormData()
    formData.append('file', file)

    const response = await apiClient.post('/agent/audio-files', formData, {
        params: {
            session_id: sessionId
        }
    })

    return response.data
}

export async function chatWithAgent(sessionId, message){
    const response = await apiClient.post('/agent/chat', {
        session_id: sessionId,
        message: message
    })

    return response.data
}

export async function getModels() {
    const response = await apiClient.get('/inference/models')
    return response.data
}

export async function updateSessionModel(sessionId, modelId) {
    const response = await apiClient.put(`/agent/sessions/${sessionId}/model`, {
        model_id: modelId
    })

    return response.data
}


export async function analyzeTemporal(sessionId, windowSeconds = 1.0) {
    const response = await apiClient.post(
        `/agent/sessions/${encodeURIComponent(sessionId)}/analysis/temporal`,
        null,
        {
            params: { window_seconds: windowSeconds },
            timeout: 120000
        }
    )

    return response.data
}

export async function runAdaptiveDetection(sessionId, mode = 'auto', modelIds = []) {
    const response = await apiClient.post(
        `/agent/sessions/${encodeURIComponent(sessionId)}/detection`,
        {
            mode,
            model_ids: modelIds
        },
        {
            timeout: 300000
        }
    )

    return response.data
}



export async function getInferenceDevices() {
    const response = await apiClient.get('/inference/devices')
    return response.data
}

export async function updateSessionDevice(sessionId, device) {
    const response = await apiClient.put(
        `/agent/sessions/${encodeURIComponent(sessionId)}/device`,
        { device }
    )
    return response.data
}

export async function transcribeAudio(sessionId) {
    const response = await apiClient.post(
        `/agent/sessions/${encodeURIComponent(sessionId)}/transcription`,
        null,
        { timeout: 300000 }
    )
    return response.data
}

export async function clearAgentChatMemory(sessionId) {
    await apiClient.delete(
        `/agent/sessions/${encodeURIComponent(sessionId)}/chat-memory`
    )
}

export default apiClient