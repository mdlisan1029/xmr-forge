import type { Metadata } from "next";
import "./globals.css";
import { SiteHeader } from "@/components/site-header";

export const metadata: Metadata = {
  title: {
    default: "XMR Forge — Native Monero Mining",
    template: "%s | XMR Forge"
  },
  description: "An open-source, native-first Monero mining platform for Android, Windows and Linux."
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en">
      <body>
        <SiteHeader />
        <main>{children}</main>
        <footer className="site-footer">
          <span>© {new Date().getFullYear()} XMR Forge</span>
          <span>Open source · Native-first · Mining off by default</span>
        </footer>
      </body>
    </html>
  );
}
