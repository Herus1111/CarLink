import { THEMES, type Theme } from '../theme'

interface Props {
  theme: Theme
  onChange: (theme: Theme) => void
}

export default function ThemeSelect({ theme, onChange }: Props) {
  return (
    <div className="theme-select" role="group" aria-label="Theme">
      {(Object.keys(THEMES) as Theme[]).map((key) => (
        <button key={key} type="button" aria-pressed={key === theme} onClick={() => onChange(key)}>
          {THEMES[key]}
        </button>
      ))}
    </div>
  )
}
