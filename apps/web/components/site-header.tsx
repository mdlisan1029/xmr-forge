import Link from "next/link";
import { Pickaxe } from "lucide-react";

const links = [
  { href: "/", label: "Home" },
  { href: "/dashboard", label: "Dashboard" },
  { href: "/downloads", label: "Downloads" },
  { href: "/documentation", label: "Docs" },
  { href: "/donate", label: "Donate" }
];

export function SiteHeader() {
  return (
    <header className="site-header">
      <Link className="brand" href="/" aria-label="XMR Forge home">
        <span className="brand-mark"><Pickaxe size={19} /></span>
        <span>XMR <b>FORGE</b></span>
      </Link>
      <nav aria-label="Main navigation">
        {links.map((link) => <Link key={link.href} href={link.href}>{link.label}</Link>)}
      </nav>
      <Link className="header-cta" href="/dashboard">Open dashboard <span>↗</span></Link>
    </header>
  );
}
