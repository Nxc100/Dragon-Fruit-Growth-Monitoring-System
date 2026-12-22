export const stages = {
  SEEDLING: '苗期', VEGETATIVE: '营养生长期', BUD_DIFFERENTIATION: '花芽分化期',
  FLOWERING: '开花期', FRUIT_SET: '坐果期', HARVEST: '采收期',
}
export const metrics = {
  AIR_TEMPERATURE: { label: '空气温度', unit: '°C', field: 'airTemperature' },
  AIR_HUMIDITY: { label: '空气湿度', unit: '%RH', field: 'airHumidity' },
  SOIL_TEMPERATURE: { label: '土壤温度', unit: '°C', field: 'soilTemperature' },
  SOIL_MOISTURE: { label: '土壤湿度', unit: '%', field: 'soilMoisture' },
  LIGHT_INTENSITY: { label: '光照强度', unit: 'lx', field: 'lightIntensity' },
  SOIL_PH: { label: '土壤 pH', unit: 'pH', field: 'soilPh' },
}
export const statuses = {
  ACTIVE: ['在种', 'success'], ARCHIVED: ['已归档', 'info'], TERMINATED: ['已终止', 'info'],
  PENDING: ['待处理', 'danger'], PROCESSING: ['处理中', 'primary'], WAITING_RETEST: ['待复测', 'warning'], CLOSED: ['已关闭', 'info'],
  NORMAL: ['正常', 'success'], ATTENTION: ['关注', 'danger'], PENDING_COLLECTION: ['待采集', 'info'],
  LOW: ['偏低', 'danger'], HIGH: ['偏高', 'danger'], VALID: ['有效', 'success'], SUPERSEDED: ['已更正', 'info'],
}
export const plotTypes = { GREENHOUSE: '棚内', FIELD: '田间' }
export const sources = { MANUAL: '人工录入', DEMO: '演示样例' }
export const activities = {
  INSPECT: '巡查观察', FERTILIZE: '施肥', PRUNE: '修剪', BAG: '套袋', IRRIGATE: '灌溉', SUPPLEMENT_LIGHT: '补光', VENTILATE: '通风', OTHER: '其他', HARVEST: '采收',
}
export const kinds = { FARM: '农事', HARVEST: '采收', SIMULATED_CONTROL: '模拟调控' }
export const treatments = {
  ALERT_TRIGGERED: '触发预警', HANDOVER_ALERT: '预警交接', START_ALERT: '开始处理',
  SIMULATE_ACTION: '执行模拟调控', SUBMIT_TREATMENT: '提交处置', RESUME_ALERT: '继续处理',
  CLOSE_ALERT: '关闭预警', CORRECT_OBSERVATION: '更正观测',
}
export const closeReasons = { RETEST_PASSED: '复测达标', INPUT_CORRECTED: '录入更正', BATCH_TERMINATED: '批次终止' }
export const aiSources = { SPRING_AI_SIMULATED: 'Spring AI 模拟解读', SPRING_AI_LIVE: 'Spring AI 真实解读', LOCAL_RULES: '本地规则说明' }

const dateTimeFormat = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23',
})
export const displayTime = value => value ? dateTimeFormat.format(new Date(value)) : '—'
export const localDate = (value = new Date()) => new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(value)
export function nowLocalInput() {
  const parts = Object.fromEntries(dateTimeFormat.formatToParts().map(part => [part.type, part.value]))
  return `${parts.year}-${parts.month}-${parts.day}T${parts.hour}:${parts.minute}:${parts.second}`
}
export const asBusinessTime = value => value ? `${value.length === 16 ? `${value}:00` : value}+08:00` : null
