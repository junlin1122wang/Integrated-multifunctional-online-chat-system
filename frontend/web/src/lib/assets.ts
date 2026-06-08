import { api } from './api'

export function resolveAssetUrl(url?: string | null) {
  if (!url) {
    return ''
  }
  if (/^(https?:)?\/\//i.test(url) || url.startsWith('data:') || url.startsWith('blob:')) {
    return url
  }
  const baseURL = api.defaults.baseURL
  if (!baseURL) {
    return url
  }
  try {
    return new URL(url, `${baseURL}/`).toString()
  } catch {
    return url
  }
}
