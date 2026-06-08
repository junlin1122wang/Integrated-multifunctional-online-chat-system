export type WeatherSnapshot = {
  locationLabel: string
  temperatureText: string
  icon: string
  summary: string
  stale?: boolean
}

const DEFAULT_NANCHANG_SNAPSHOT: WeatherSnapshot = {
  locationLabel: 'Nanchang',
  temperatureText: '26°C',
  icon: '☁',
  summary: '多云',
  stale: false,
}

export async function fetchWeatherSnapshot(_options?: { force?: boolean }) {
  return DEFAULT_NANCHANG_SNAPSHOT
}
