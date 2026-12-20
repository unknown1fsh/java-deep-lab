import { Bar, BarChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { useTranslation } from 'react-i18next'
import type { Layer } from '@/types/trace'

export default function LayerDurationChart({ layerDurations }: { layerDurations: { layer: Layer; micros: number }[] }) {
  const { t } = useTranslation('lab')
  return (
    <div style={{ height: Math.max(80, layerDurations.length * 22) }}>
      <ResponsiveContainer width="100%" height="100%">
        <BarChart
          data={layerDurations.map((d) => ({ ...d, name: t(`layers.${d.layer}.label`), ms: d.micros / 1000 }))}
          layout="vertical"
          margin={{ left: 0, right: 16 }}
        >
          <XAxis type="number" hide />
          <YAxis
            type="category"
            dataKey="name"
            width={110}
            tick={{ fontSize: 10, fill: 'var(--muted)' }}
            axisLine={false}
            tickLine={false}
          />
          <Tooltip
            cursor={{ fill: 'var(--surface-2)' }}
            contentStyle={{ background: 'var(--surface)', border: '1px solid var(--border)', fontSize: 11 }}
            formatter={(value) => [`${Number(value).toFixed(2)} ms`, t('inspector.duration')]}
          />
          <Bar dataKey="ms" fill="var(--accent-2)" radius={[0, 3, 3, 0]} />
        </BarChart>
      </ResponsiveContainer>
    </div>
  )
}
