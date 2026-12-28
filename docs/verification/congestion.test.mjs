import assert from 'node:assert/strict'
import test from 'node:test'
import { normalizeCongestion } from '../../frontend/src/api/index.ts'

const legacy = {
  deptId: 1,
  name: '演示',
  queue: 1,
  waitMinutes: 1,
  hourlyLoadPercent: 2,
  level: 'LOW',
}
const sampled = {
  ...legacy,
  forecastAvailable: true,
  recentSamples: ['09:00:00', '09:00:10', '09:00:20'].map((sampledAt) => ({ sampledAt, queue: 1 })),
  sampleCount: 3,
  sampleWindowSeconds: 20,
  forecast: [1, 2].map((hourOffset) => ({
    hourOffset,
    label: '+' + hourOffset,
    predictedQueue: hourOffset,
    predictedWaitMinutes: hourOffset,
    predictedLoadPercent: 2 * hourOffset,
    predictedLevel: 'LOW',
  })),
}

test('旧版响应仍可展示实时负荷，不虚构历史', () => {
  const row = normalizeCongestion(legacy)
  assert.equal(row.hourlyLoadPercent, 1)
  assert.deepEqual(row.recentSamples, [])
  assert.deepEqual(row.forecast, [])
  assert.equal(row.forecastAvailable, false)
})

test('多窗口在同一秒产生的 12 个样本不能支持预测', () => {
  const row = normalizeCongestion({
    ...sampled,
    recentSamples: Array(12).fill(sampled.recentSamples[0]),
    sampleCount: 12,
    sampleWindowSeconds: 0,
  })
  assert.equal(row.forecastAvailable, false)
  assert.deepEqual(row.forecast, [])
})

test('拒绝点数不足、窗口过短、服务端未放行或不完整的预测', () => {
  for (const patch of [
    { sampleCount: 2, recentSamples: sampled.recentSamples.slice(1) },
    { sampleCount: 4 },
    { sampleWindowSeconds: 19 },
    { forecastAvailable: false },
    { forecast: sampled.forecast.slice(1) },
    { forecast: [...sampled.forecast].reverse() },
    { forecast: [sampled.forecast[0], { hourOffset: 2 }] },
  ]) {
    const row = normalizeCongestion({ ...sampled, ...patch })
    assert.equal(row.forecastAvailable, false)
    assert.deepEqual(row.forecast, [])
  }
})

test('达到 3 点与 20 秒时保留未来两小时预测，负荷向下取整', () => {
  const row = normalizeCongestion(sampled)
  assert.equal(row.forecastAvailable, true)
  assert.deepEqual(
    row.forecast.map((p) => p.predictedLoadPercent),
    [1, 3],
  )
})
