export const cost = (value: number | null) =>
  value == null ? '—' : '$' + value.toFixed(6)

export const duration = (milliseconds: number) =>
  milliseconds < 1000 ? milliseconds + ' ms' : (milliseconds / 1000).toFixed(2) + ' s'
