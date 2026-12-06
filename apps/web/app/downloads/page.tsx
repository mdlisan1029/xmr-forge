import { MonitorDown, Smartphone, Terminal } from "lucide-react";

const platforms = [
  { name: "Android", detail: "Native ARM64 application", icon: Smartphone, status: "Planned — not available yet" },
  { name: "Windows", detail: "Desktop application with XMRig integration", icon: MonitorDown, status: "Planned — not available yet" },
  { name: "Linux", detail: "Desktop application for supported distributions", icon: Terminal, status: "Planned — not available yet" }
];

export default function DownloadsPage() {
  return <div className="page-shell content-page"><div className="eyebrow">GET XMR FORGE</div><h1>Downloads</h1><p className="lead">Native applications are on the roadmap. No installer or mining binary is being distributed yet.</p><div className="download-grid">{platforms.map(({name,detail,icon:Icon,status})=><article className="feature-card" key={name}><div className="feature-icon"><Icon /></div><h2>{name}</h2><p>{detail}</p><span className="planned-label">{status}</span></article>)}</div><p className="muted-note">When releases are available, download only from this project&apos;s official GitHub Releases and verify published checksums and signatures.</p></div>;
}
