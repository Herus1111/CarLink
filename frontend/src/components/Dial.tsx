/** A round instrument like in a car: scale, needle and the value as a number. */
interface Props {
  value: number | undefined
  max: number
  step: number // distance between two numbers on the scale
  unit: string
  scaleDivisor?: number // the scale of the rev counter shows thousands
}

const SWEEP = 270 // degrees of the scale, the gap is at the bottom

/** A point on a circle around (100, 100). 0 degrees is at the top, clockwise. */
function at(angle: number, radius: number) {
  const radians = (angle * Math.PI) / 180
  return { x: 100 + radius * Math.sin(radians), y: 100 - radius * Math.cos(radians) }
}

export default function Dial({ value, max, step, unit, scaleDivisor = 1 }: Props) {
  const angleOf = (v: number) => -SWEEP / 2 + (Math.min(v, max) / max) * SWEEP
  const numbers = Array.from({ length: max / step + 1 }, (_, i) => i * step)
  const ticks = Array.from({ length: (max / step) * 5 + 1 }, (_, i) => (i * step) / 5)

  const start = at(-SWEEP / 2, 92)
  const end = at(SWEEP / 2, 92)

  return (
    <svg className="dial" viewBox="0 0 200 172" role="img" aria-label={`${value ?? 'unknown'} ${unit}`}>
      <path className="dial-rim" d={`M ${start.x} ${start.y} A 92 92 0 1 1 ${end.x} ${end.y}`} />
      {ticks.map((tick, i) => {
        const outer = at(angleOf(tick), 92)
        const inner = at(angleOf(tick), i % 5 === 0 ? 80 : 86)
        return <line key={tick} className="dial-tick" x1={outer.x} y1={outer.y} x2={inner.x} y2={inner.y} />
      })}
      {numbers.map((number) => {
        const p = at(angleOf(number), 66)
        return (
          <text key={number} className="dial-number" x={p.x} y={p.y}>
            {number / scaleDivisor}
          </text>
        )
      })}
      {/* CSS turns the needle smoothly between two values */}
      <g className="dial-needle" style={{ transform: `rotate(${angleOf(value ?? 0)}deg)` }}>
        {/* short, so that it does not cross the numbers */}
        <line x1="100" y1="24" x2="100" y2="6" />
      </g>
      <text className="dial-value mono" x="100" y="112">
        {value ?? '–'}
      </text>
      <text className="dial-unit" x="100" y="140">
        {unit}
      </text>
    </svg>
  )
}
