import "./globals.css";

export const metadata = {
  title: "Dellivery NDR Rescue — Ops Console & Simulator",
  description: "Multilingual, policy-safe COD NDR rescue console with dual Gemini AI and real token cost tracking."
};

export default function RootLayout({ children }) {
  return (
    <html lang="en">
      <body className="min-h-screen bg-slate-50 text-slate-900">{children}</body>
    </html>
  );
}
