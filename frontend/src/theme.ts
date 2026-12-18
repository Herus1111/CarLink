import { useState } from 'react'

/** The colours of each theme are defined in styles.css. */
export const THEMES = { dark: 'Dark', light: 'Light', amber: 'Amber' }

export type Theme = keyof typeof THEMES

const STORAGE_KEY = 'carlink-theme'

function savedTheme(): Theme {
  const saved = localStorage.getItem(STORAGE_KEY)
  return saved !== null && saved in THEMES ? (saved as Theme) : 'dark'
}

/** Switches the CSS variables of the whole page and remembers the choice in this browser. */
export function applyTheme(theme: Theme = savedTheme()) {
  document.documentElement.dataset.theme = theme
  localStorage.setItem(STORAGE_KEY, theme)

  // The colour of the browser bar on the phone
  const background = getComputedStyle(document.documentElement).getPropertyValue('--bg').trim()
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', background)
}

export function useTheme() {
  const [theme, setTheme] = useState<Theme>(savedTheme)

  function choose(next: Theme) {
    applyTheme(next) // before the re-render, so the canvas already reads the new colours
    setTheme(next)
  }

  return [theme, choose] as const
}
