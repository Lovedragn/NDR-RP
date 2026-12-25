/** @type {import('tailwindcss').Config} */
module.exports = {
  content: [
    "./app/**/*.{js,jsx}",
    "./components/**/*.{js,jsx}"
  ],
  theme: {
    extend: {
      fontFamily: {
        sans: ["var(--font-inter)", "ui-sans-serif", "system-ui", "sans-serif"]
      },
      colors: {
        brand: {
          50: "#ecfdf5",
          100: "#d1fae5",
          200: "#a7f3d0",
          500: "#10b981",
          600: "#059669",
          700: "#047857",
          800: "#065f46",
          900: "#064e3b"
        },
        whatsapp: {
          header: "#075e54",
          headerHover: "#064e46",
          canvas: "#efeae2",
          bubble: "#d9fdd3"
        }
      },
      boxShadow: {
        panel: "0 1px 2px 0 rgba(15, 23, 42, 0.04)",
        elevated: "0 8px 24px -6px rgba(15, 23, 42, 0.12), 0 2px 6px -2px rgba(15, 23, 42, 0.06)"
      }
    }
  },
  plugins: []
};
