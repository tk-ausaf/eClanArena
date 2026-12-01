/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        // Neutral site palette (used outside clan pages)
        site: {
          bg: '#F6F7F9',
          surface: '#FFFFFF',
          border: '#E3E6EB',
          muted: '#6B7280',
          text: '#111827',
          accent: '#2F4FD8',
          'accent-soft': '#E8ECFC',
          danger: '#C62828',
        },
        // Clan theme, bound to CSS variables set by ClanLayout
        clan: {
          primary: 'var(--clan-primary)',
          secondary: 'var(--clan-secondary)',
          'on-primary': 'var(--clan-on-primary)',
          'on-secondary': 'var(--clan-on-secondary)',
          50: 'var(--clan-tint-50)',
          100: 'var(--clan-tint-100)',
          200: 'var(--clan-tint-200)',
          700: 'var(--clan-shade-700)',
        },
      },
      fontFamily: {
        sans: ['Inter', 'system-ui', '-apple-system', 'Segoe UI', 'Roboto', 'sans-serif'],
      },
    },
  },
  plugins: [],
};
