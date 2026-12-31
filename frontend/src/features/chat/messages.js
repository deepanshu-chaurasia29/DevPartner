// History pages and live events are already sorted by database ID. Keep 64-bit IDs as strings.
export function mergeMessages(current, incoming) {
  if (!incoming.length) return current
  if (!current.length) return incoming
  if (BigInt(current.at(-1).id) < BigInt(incoming[0].id)) return current.concat(incoming)
  if (BigInt(incoming.at(-1).id) < BigInt(current[0].id)) return incoming.concat(current)

  const merged = []
  let i = 0, j = 0
  while (i < current.length && j < incoming.length) {
    const left = BigInt(current[i].id)
    const right = BigInt(incoming[j].id)
    if (left < right) merged.push(current[i++])
    else {
      if (left === right) i++
      merged.push(incoming[j++])
    }
  }
  return merged.concat(current.slice(i), incoming.slice(j))
}
