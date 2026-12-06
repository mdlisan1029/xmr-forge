"use client";

import { useState } from "react";
import { Activity, AudioLines, Battery, Cpu, Gauge, HardDrive, Pause, Play, Radio, ShieldCheck, Volume2, VolumeX, Wallet } from "lucide-react";

export default function DashboardPage() {
  const [sound, setSound] = useState(false);
  const [mode, setMode] = useState<"pool" | "p2pool">("pool");
  const [threads, setThreads] = useState(2);
  const [limit, setLimit] = useState(50);

  return (
    <div className="page-shell dashboard-shell">
      <div className="page-title-row"><div><div className="eyebrow">XMR FORGE / CONTROL CENTER</div><h1>Mining dashboard</h1><p>Monitor and configure your native mining application.</p></div><span className="demo-pill"><span className="status-dot" /> NATIVE APP NOT CONNECTED</span></div>
      <div className="notice"><ShieldCheck size={18} /><div><b>Website preview mode</b><span>These are interface controls and empty states. No mining process is running and no earnings are being generated.</span></div></div>
      <section className="stats-grid">
        <Stat icon={<Gauge />} label="Live hashrate" value="— H/s" hint="Waiting for native engine" />
        <Stat icon={<Activity />} label="Accepted shares" value="—" hint="No worker connected" />
        <Stat icon={<Radio />} label="Rejected shares" value="—" hint="No worker connected" />
        <Stat icon={<Cpu />} label="CPU usage" value="—" hint="Device telemetry unavailable" />
      </section>
      <div className="dashboard-grid">
        <section className="panel mining-panel">
          <div className="panel-heading"><div><span className="eyebrow">MINING ACTIVITY</span><h2>Engine status</h2></div><span className="idle-pill">Disconnected</span></div>
          <div className="mining-visual"><div className="visual-glow" /><div className="visual-rock rock-a" /><div className="visual-rock rock-b" /><div className="visual-pickaxe"><span /></div><div className="visual-caption"><span className="status-dot" /> WAITING FOR NATIVE ENGINE</div></div>
          <div className="engine-empty"><b>No native miner connected</b><span>Install a verified XMR Forge application when a release becomes available.</span></div>
          <div className="button-row"><button className="button button-primary" disabled title="Available after native integration"><Play size={16} /> Start mining</button><button className="button button-secondary" disabled><Pause size={16} /> Stop</button></div>
        </section>
        <section className="panel">
          <div className="panel-heading"><div><span className="eyebrow">DEVICE TELEMETRY</span><h2>Device information</h2></div><Cpu size={19} /></div>
          <InfoRow icon={<HardDrive />} label="Device model" value="Not connected" /><InfoRow icon={<Cpu />} label="Processor" value="Unavailable" /><InfoRow icon={<Activity />} label="Logical cores" value="Unavailable" /><InfoRow icon={<Battery />} label="Temperature" value="Unavailable" /><InfoRow icon={<HardDrive />} label="Memory" value="Unavailable" />
          <p className="muted-note">Full hardware telemetry requires a native application. Browser access cannot reliably expose these details.</p>
        </section>
        <section className="panel config-panel">
          <div className="panel-heading"><div><span className="eyebrow">MINING CONFIGURATION</span><h2>Performance</h2></div><Gauge size={19} /></div>
          <label className="field-label" htmlFor="mode">Mining method</label>
          <select id="mode" value={mode} onChange={(event) => setMode(event.target.value as "pool" | "p2pool")}><option value="pool">Mining pool</option><option value="p2pool">P2Pool (decentralized)</option></select>
          <div className="range-heading"><label htmlFor="threads">CPU threads preference</label><b>{threads}</b></div>
          <input id="threads" type="range" min="1" max="32" value={threads} onChange={(event) => setThreads(Number(event.target.value))} />
          <div className="range-heading"><label htmlFor="limit">CPU usage preference</label><b>{limit}%</b></div>
          <input id="limit" type="range" min="10" max="100" step="5" value={limit} onChange={(event) => setLimit(Number(event.target.value))} />
          <p className="muted-note">Preferences only. Actual limits will be enforced by the native engine, not this website.</p>
          <div className="toggle-row"><span><ShieldCheck size={17} /> Thermal protection</span><span className="enabled-label">Planned · ON by default</span></div>
          <button className="sound-button" onClick={() => setSound(!sound)}>{sound ? <Volume2 size={17} /> : <VolumeX size={17} />} Mining sound {sound ? "ON" : "OFF"}</button>
        </section>
        <section className="panel wallet-panel">
          <div className="panel-heading"><div><span className="eyebrow">PAYOUT SETTINGS</span><h2><Wallet size={19} /> Wallet</h2></div></div>
          <p className="muted-note">Wallet address settings will be stored locally in the native application. This website preview does not save wallet data.</p>
          <div className="wallet-placeholder">No wallet configured</div>
        </section>
      </div>
    </div>
  );
}

function Stat({ icon, label, value, hint }: { icon: React.ReactNode; label: string; value: string; hint: string }) {
  return <article className="stat-card"><div className="stat-icon">{icon}</div><span>{label}</span><strong>{value}</strong><small>{hint}</small></article>;
}

function InfoRow({ icon, label, value }: { icon: React.ReactNode; label: string; value: string }) {
  return <div className="info-row"><span className="info-label">{icon}{label}</span><b>{value}</b></div>;
}
