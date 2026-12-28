export function createVoicePeer(config, localStream, { signal, onAudio, onState }, PeerConnection = RTCPeerConnection) {
  const peer = new PeerConnection(config)
  const earlyCandidates = []
  let closed = false

  peer.onicecandidate = event => {
    if (!closed && event.candidate?.candidate) signal('ICE', { candidate: event.candidate.toJSON() })
  }
  peer.ontrack = event => {
    if (!closed) onAudio(event.streams[0] ?? new MediaStream([event.track]))
  }
  peer.onconnectionstatechange = () => {
    if (!closed) onState(peer.connectionState)
  }
  localStream.getAudioTracks().forEach(track => peer.addTrack(track, localStream))

  async function sendDescription(type) {
    const description = type === 'offer' ? await peer.createOffer() : await peer.createAnswer()
    if (closed) return
    await peer.setLocalDescription(description)
    if (!closed) signal(type.toUpperCase(), { sdp: peer.localDescription.sdp })
  }

  return {
    offer: () => sendDescription('offer'),
    async receive(event) {
      if (closed) return
      if (event.type === 'ICE') {
        if (peer.remoteDescription) await peer.addIceCandidate(event.candidate)
        else earlyCandidates.push(event.candidate)
        return
      }
      await peer.setRemoteDescription({ type: event.type.toLowerCase(), sdp: event.sdp })
      for (const candidate of earlyCandidates.splice(0)) await peer.addIceCandidate(candidate)
      if (!closed && event.type === 'OFFER') await sendDescription('answer')
    },
    close() {
      if (closed) return
      closed = true
      peer.onicecandidate = null
      peer.ontrack = null
      peer.onconnectionstatechange = null
      peer.close()
    },
  }
}
