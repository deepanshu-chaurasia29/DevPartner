import { useState } from 'react'

// Confirm the specific role before sending a request to a willing teammate.
export default function IntroductionButton({ offer, busy, send }) {
  const [review, setReview] = useState(false)
  if (!review) return <button className="primary connect-button" disabled={busy}
    onClick={() => setReview(true)}>Request intro</button>
  return <div className="intro-review">
    <p>{offer.goal} · {offer.skill}</p>
    <button className="primary connect-button" disabled={busy}
      onClick={() => { setReview(false); send() }}>Send request</button>
    <button className="secondary connect-button" onClick={() => setReview(false)}>Cancel</button>
  </div>
}
