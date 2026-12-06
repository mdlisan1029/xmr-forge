import Link from "next/link";
import { ArrowRight, Cpu, Github, ShieldCheck, Smartphone, Terminal } from "lucide-react";

const features = [
  { icon: Cpu, title: "Native CPU mining", text: "Designed around a native mining engine. The website itself never mines." },
  { icon: ShieldCheck, title: "Transparent by design", text: "Mining stays off until a user explicitly starts it in a native app." },
  { icon: Smartphone, title: "Multi-platform roadmap", text: "Android, Windows and Linux are planned as first-class platforms." }
];

export default function HomePage() {
  return (
    <div className="page-shell">
      <section className="hero">
        <div className="eyebrow"><span className="status-dot" /> OPEN-SOURCE MONERO MINING PLATFORM</div>
        <h1>Real mining.<br /><span>Clear control.</span></h1>
        <p className="hero-copy">A native-first Monero mining platform built around transparency, device safety and user control.</p>
        <div className="hero-actions">
          <Link className="button button-primary" href="/dashboard">Explore dashboard <ArrowRight size={17} /></Link>
          <a className="button button-secondary" href="https://github.com/mdlisan1029/xmr-forge" target="_blank" rel="noreferrer"><Github size={17} /> View source</a>
        </div>
        <div className="hero-note"><ShieldCheck size={16} /> This website does not mine. Native mining apps are planned.</div>
        <div className="hero-art" aria-hidden="true">
          <div className="orbit orbit-one" /><div className="orbit orbit-two" />
          <div className="ore ore-one" /><div className="ore ore-two" /><div className="ore ore-three" />
          <div className="pickaxe"><span /></div>
          <div className="art-label"><Terminal size={14} /> RANDOMX / CPU / OPEN SOURCE</div>
        </div>
      </section>
      <section className="section-block">
        <div className="section-heading"><div><div className="eyebrow">BUILT WITH INTENTION</div><h2>Mining should be <span>your choice.</span></h2></div><p>Clear status, understandable controls and no hidden workloads.</p></div>
        <div className="feature-grid">
          {features.map(({ icon: Icon, title, text }) => <article className="feature-card" key={title}><div className="feature-icon"><Icon size={21} /></div><h3>{title}</h3><p>{text}</p></article>)}
        </div>
      </section>
      <section className="roadmap-strip"><div><div className="eyebrow">CURRENT MILESTONE</div><h2>Phase 1 · Website foundation</h2><p>Dashboard UI and shared native-engine contracts are under development.</p></div><Link className="text-link" href="/documentation">Read the roadmap <ArrowRight size={16} /></Link></section>
    </div>
  );
}
