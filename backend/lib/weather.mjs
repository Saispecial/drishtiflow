export function validWeatherLocation(location) {
  return typeof location?.latitude === "number" && Math.abs(location.latitude) <= 90 &&
    typeof location.longitude === "number" && Math.abs(location.longitude) <= 180;
}

export async function fetchWeather(location) {
  const url = new URL("https://api.open-meteo.com/v1/forecast");
  url.search = new URLSearchParams({
    latitude: location.latitude.toFixed(2),
    longitude: location.longitude.toFixed(2),
    timezone: "auto",
    forecast_days: "7",
    current: "temperature_2m,apparent_temperature,cloud_cover,precipitation,weather_code,wind_speed_10m",
    daily: "temperature_2m_min,temperature_2m_max,precipitation_probability_max,weather_code"
  });
  try {
    const response = await fetch(url, { signal: AbortSignal.timeout(5000) });
    if (!response.ok) return null;
    const data = await response.json();
    if (typeof data.timezone !== "string" || !data.current?.time || !Array.isArray(data.daily?.time)) return null;
    return {
      source: "Open-Meteo",
      timezone: data.timezone,
      currentConditions: data.current,
      currentUnits: data.current_units,
      dailyForecast: data.daily.time.map((date, index) => ({
        date,
        lowC: data.daily.temperature_2m_min?.[index],
        highC: data.daily.temperature_2m_max?.[index],
        maxRainChancePercent: data.daily.precipitation_probability_max?.[index],
        weatherCode: data.daily.weather_code?.[index]
      }))
    };
  } catch {
    return null;
  }
}
