import axios from 'axios'

export async function analyzeTemporal(sessionId) {
    if (!sessionId) {
        throw new Error('sessionId is required')
    }

    const response = await axios.post(
        `/api/agent/sessions/${encodeURIComponent(sessionId)}/analysis/temporal`
    )

    return response.data
}