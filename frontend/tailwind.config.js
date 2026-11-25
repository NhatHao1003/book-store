/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  prefix: 'tw-',
  corePlugins: {
    preflight: false,
  },
  theme: {
    screens: {
      sm: '521px',
      md: '781px',
      lg: '1101px',
      wide: '1450px',
      'below-xl': { max: '1199px' },
      compact: { max: '1100px' },
      'below-lg': { max: '900px' },
      tablet: { max: '780px' },
      'below-md': { max: '640px' },
      mobile: { max: '520px' },
      narrow: { max: '380px' },
    },
    extend: {
      colors: {
        forest: '#064e3b',
        brand: '#047857',
        mint: '#ecfdf5',
        muted: '#52675e',
        line: '#edf0ef',
        sunshine: '#ffc521',
      },
      maxWidth: {
        site: '1248px',
      },
    },
  },
  plugins: [],
};
