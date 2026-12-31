const percentage = new Intl.NumberFormat('en', { maximumFractionDigits: 1 })

export const confidenceLabels = { LOW:'Low', MODERATE:'Moderate', HIGH:'High', VERY_HIGH:'Very high' }

// Responsibility — Show how much evidence supports the match on cards and on profile visits.
export default function SkillMatch({ match, profile = false }) {
  const { matchPercentage, sharedSkillCount: count, confidence } = match
  const common = count + (count === 1 ? ' shared skill' : ' shared skills')
  const showSimilarity = count >= 3 && matchPercentage != null

  return <div className="skill-match">
    <strong>{showSimilarity ? percentage.format(matchPercentage)+'% skill similarity' : common}</strong>
    {profile && showSimilarity && <div className="match-track" aria-hidden="true">
      <div style={{ width: matchPercentage + '%' }} />
    </div>}
    <span>{showSimilarity && common+' · '}{confidenceLabels[confidence]} confidence</span>
  </div>
}
