/** @type {import('tailwindcss').Config} */

// Les couleurs sont des variables (src/index.css) : cuisine du soir à
// l'écran, noir sur blanc à l'impression. Les noms Tailwind restent ceux
// d'avant ; « gray » et les teintes changent de valeur selon l'usage (fond,
// texte, bord), car un même numéro n'a pas le même rôle sur un fond sombre.
const v = (nom) => `rgb(var(--${nom}) / <alpha-value>)`
const palette = (prefixe, numeros) => Object.fromEntries(numeros.map(n => [n, v(`${prefixe}-${n}`)]))
const memes = (numeros, nom) => Object.fromEntries(numeros.map(n => [n, v(nom)]))
const TOUS = [50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 950]
const fixes = { transparent: 'transparent', current: 'currentColor', inherit: 'inherit', cta: v('cta'), 'cta-ink': v('cta-ink'), ink: v('texte-900'), nuit: 'var(--w)' }

const fond = {
  ...fixes,
  black: '#000',
  white: v('fond-blanc'),
  gray: { ...palette('fond', [50, 100, 200]), ...memes([300, 400, 500, 600], 'fond-200'), ...memes([700, 800, 900, 950], 'fond-nuit') },
  orange: { ...palette('orange', [50, 100, 200]), 300: v('cta-clair'), ...memes([400, 500, 600], 'cta'), ...memes([700, 800, 900], 'cta-clair') },
  red: { 50: v('rouge-50'), 100: v('rouge-100'), ...memes([200, 300, 400, 500, 600, 700], 'rouge') },
  ...Object.fromEntries(['green', 'emerald'].map(n => [n, { 50: v('vert-50'), 100: v('vert-100'), ...memes([200, 300, 400, 500], 'vert-vif'), ...memes([600, 700, 800], 'vert') }])),
  ...Object.fromEntries(['blue', 'sky'].map(n => [n, { 50: v('bleu-50'), ...memes([100, 200], 'bleu-100') }])),
  amber: { 50: v('ambre-50'), ...memes([100, 200], 'ambre-100') },
}
const texte = {
  ...fixes,
  white: '#fff',
  gray: { ...palette('texte', [300, 400, 500, 600, 700, 800, 900]), 950: v('texte-900') },
  orange: memes(TOUS, 'texte-orange'),
  red: memes(TOUS, 'texte-rouge'),
  green: memes(TOUS, 'texte-vert'),
  emerald: memes(TOUS, 'texte-vert'),
  blue: memes(TOUS, 'texte-bleu'),
  sky: memes(TOUS, 'texte-bleu'),
  amber: memes(TOUS, 'texte-ambre'),
}
const bord = {
  ...fixes,
  DEFAULT: v('bord-100'),
  white: '#fff',
  gray: { 50: v('bord-50'), 100: v('bord-100'), 200: v('bord-200'), ...memes([300, 400, 500, 600, 700, 800, 900], 'bord-300') },
  orange: { 50: v('bord-50'), 100: v('bord-100'), 200: v('bord-orange'), 300: v('bord-orange'), ...memes([400, 500, 600], 'cta') },
  red: memes(TOUS, 'bord-rouge'),
  green: memes(TOUS, 'bord-vert'),
  blue: memes(TOUS, 'bord-bleu'),
  sky: memes(TOUS, 'bord-bleu'),
  amber: memes(TOUS, 'bord-ambre'),
}

export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    backgroundColor: fond,
    textColor: texte,
    borderColor: bord,
    divideColor: bord,
    placeholderColor: texte,
    ringColor: { ...bord, DEFAULT: v('cta') },
    accentColor: { orange: memes(TOUS, 'cta') },
    extend: {
      fontFamily: {
        sans: ['"Nunito Sans"', 'system-ui', 'sans-serif'],
        display: ['Fredoka', 'ui-rounded', 'system-ui', 'sans-serif'],
      },
      // Rapport 1,25 entre les tailles principales : 13, 16, 20, 25, 39 px.
      fontSize: {
        xs: ['13px', '16px'],
        xl: ['20px', '24px'],
        '2xl': ['25px', '32px'],
        '4xl': ['39px', '40px'],
      },
      borderRadius: { lg: '12px', xl: '16px', '2xl': '24px' },
      boxShadow: {
        sm: 'inset 0 1px 0 var(--edge)',
        DEFAULT: 'inset 0 1px 0 var(--edge)',
        md: 'inset 0 1px 0 var(--edge), 0 16px 32px -16px rgb(0 0 0 / .5)',
        lg: 'inset 0 1px 0 var(--edge), 0 24px 48px -16px rgb(0 0 0 / .6)',
        xl: 'inset 0 1px 0 var(--edge), 0 24px 48px -16px rgb(0 0 0 / .6)',
      },
    },
  },
  plugins: [],
}
