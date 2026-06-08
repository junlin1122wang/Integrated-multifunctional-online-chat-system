import dayjs, { type Dayjs } from 'dayjs'
import utc from 'dayjs/plugin/utc'

dayjs.extend(utc)

const SERVER_UTC_OFFSET = '+08:00'
const OFFSET_PATTERN = /(Z|[+-]\d{2}:\d{2})$/i

function normalizeServerDateTime(value: string) {
  if (OFFSET_PATTERN.test(value)) {
    return value
  }
  return `${value}${SERVER_UTC_OFFSET}`
}

export function parseServerTime(value?: string | null): Dayjs | null {
  if (!value) {
    return null
  }
  const parsed = dayjs(normalizeServerDateTime(value))
  return parsed.isValid() ? parsed : null
}

export function formatServerTime(value?: string | null, pattern = 'MM-DD HH:mm') {
  const parsed = parseServerTime(value)
  return parsed ? parsed.local().format(pattern) : ''
}

export function isServerTimeAfter(value?: string | null, compare = dayjs()) {
  const parsed = parseServerTime(value)
  return parsed ? parsed.isAfter(compare) : false
}

export function toServerDateTimeString(value?: string | null) {
  const parsed = parseServerTime(value)
  return parsed ? parsed.utcOffset(8).format('YYYY-MM-DDTHH:mm:ss') : null
}
