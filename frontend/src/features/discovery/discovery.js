// Only complete, whole percentages are valid for the search API.
export function minimumError(value) {
  if (value == null || value === '') return ''
  const minimum = Number(value)
  return Number.isInteger(minimum) && minimum >= 0 && minimum <= 100
    ? '' : 'Enter a whole number from 0 to 100 for minimum compatibility.'
}
